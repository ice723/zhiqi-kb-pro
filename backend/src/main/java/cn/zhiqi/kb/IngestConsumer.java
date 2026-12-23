package cn.zhiqi.kb;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import cn.zhiqi.common.TraceContext;

import java.time.Duration;
import java.util.Map;

/**
 * 消费入库消息。用 Redis SETNX 做幂等，同一文档同时只允许一个消费者处理。
 */
@Component
public class IngestConsumer {
    private static final Logger log = LoggerFactory.getLogger(IngestConsumer.class);

    private final JdbcTemplate jdbc;
    private final RagClient ragClient;
    private final StringRedisTemplate redis;

    public IngestConsumer(JdbcTemplate jdbc, RagClient ragClient, StringRedisTemplate redis) {
        this.jdbc = jdbc;
        this.ragClient = ragClient;
        this.redis = redis;
    }

    @RabbitListener(queues = RabbitConfig.QUEUE)
    public void onMessage(IngestMessage msg) {
        if (msg.traceId() != null && !msg.traceId().isBlank()) {
            TraceContext.set(msg.traceId());
        }
        String lockKey = "zhiqi:ingest:lock:" + msg.docId();
        Boolean locked = redis.opsForValue().setIfAbsent(lockKey, msg.taskId(), Duration.ofMinutes(10));
        if (Boolean.FALSE.equals(locked)) {
            log.info("文档 {} 正在入库，跳过重复消息", msg.docId());
            return;
        }
        try {
            String status = jdbc.query(
                    "SELECT status FROM kb_document WHERE id=? AND deleted=0",
                    rs -> rs.next() ? rs.getString(1) : null,
                    msg.docId()
            );
            if ("READY".equals(status)) {
                log.info("文档 {} 已入库，忽略重复消息", msg.docId());
                return;
            }
            jdbc.update("UPDATE kb_document SET status='PROCESSING' WHERE id=?", msg.docId());
            jdbc.update("UPDATE ingest_task SET status='PROCESSING', attempts=attempts+1, updated_at=CURRENT_TIMESTAMP WHERE id=?", msg.taskId());

            Map<String, Object> result = ragClient.ingest(msg);
            int chunks = result == null || result.get("chunk_count") == null ? 0 : ((Number) result.get("chunk_count")).intValue();
            jdbc.update("UPDATE kb_document SET status='READY', chunk_count=?, error_message=NULL WHERE id=?", chunks, msg.docId());
            jdbc.update("UPDATE ingest_task SET status='COMPLETED', last_error=NULL, updated_at=CURRENT_TIMESTAMP WHERE id=?", msg.taskId());
        } catch (Exception ex) {
            log.error("入库失败 doc={}", msg.docId(), ex);
            jdbc.update("UPDATE kb_document SET status='FAILED', error_message=? WHERE id=?", trim(ex.getMessage()), msg.docId());
            jdbc.update("UPDATE ingest_task SET status='FAILED', last_error=?, updated_at=CURRENT_TIMESTAMP WHERE id=?", trim(ex.getMessage()), msg.taskId());
            Integer attempts = jdbc.queryForObject("SELECT attempts FROM ingest_task WHERE id=?", Integer.class, msg.taskId());
            if (attempts != null && attempts >= 3) {
                throw new AmqpRejectAndDontRequeueException("超过重试次数，进入死信队列", ex);
            }
            throw new RuntimeException(ex);
        } finally {
            redis.delete(lockKey);
            TraceContext.clear();
        }
    }

    private String trim(String message) {
        if (message == null) {
            return "";
        }
        return message.length() > 1000 ? message.substring(0, 1000) : message;
    }
}
