package cn.zhiqi.admission;

import cn.zhiqi.common.TraceContext;
import cn.zhiqi.kb.IngestMessage;
import cn.zhiqi.kb.MinioStorage;
import cn.zhiqi.kb.RabbitConfig;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
@Order(30)
public class AdmissionKbSeeder implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(AdmissionKbSeeder.class);
    private final JdbcTemplate jdbc;
    private final MinioStorage minioStorage;
    private final RabbitTemplate rabbitTemplate;

    public AdmissionKbSeeder(JdbcTemplate jdbc, MinioStorage minioStorage, RabbitTemplate rabbitTemplate) {
        this.jdbc = jdbc;
        this.minioStorage = minioStorage;
        this.rabbitTemplate = rabbitTemplate;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            Resource[] resources = new PathMatchingResourcePatternResolver().getResources("classpath:kb/*.md");
            for (Resource resource : resources) {
                seedOne(resource);
            }
        } catch (Exception ex) {
            log.warn("招生资料入库准备失败: {}", ex.getMessage());
        }
    }

    private void seedOne(Resource resource) throws Exception {
        String filename = resource.getFilename();
        if (filename == null) {
            return;
        }
        byte[] bytes = resource.getInputStream().readAllBytes();
        String md5 = HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(bytes));
        List<Map<String, Object>> existed = jdbc.queryForList(
                "SELECT id, status FROM kb_document WHERE kb_id=? AND content_md5=? AND deleted=0",
                AdmissionSupport.KB_ID, md5);
        if (!existed.isEmpty()) {
            return;
        }
        String docId = UUID.randomUUID().toString();
        String taskId = UUID.randomUUID().toString();
        String objectKey = AdmissionSupport.TENANT_ID + "/" + AdmissionSupport.KB_ID + "/" + docId + "/" + filename;
        minioStorage.put(objectKey, new ByteArrayInputStream(bytes), bytes.length, "text/markdown");
        jdbc.update(
                "INSERT INTO kb_document(id, tenant_id, kb_id, filename, content_md5, object_key, status, created_by, category) VALUES (?,?,?,?,?,?,?,?,?)",
                docId, AdmissionSupport.TENANT_ID, AdmissionSupport.KB_ID, filename, md5, objectKey, "PENDING", "system", categoryOf(filename));
        jdbc.update("INSERT INTO ingest_task(id, doc_id, tenant_id, status) VALUES (?,?,?,?)",
                taskId, docId, AdmissionSupport.TENANT_ID, "PENDING");
        rabbitTemplate.convertAndSend(RabbitConfig.EXCHANGE, RabbitConfig.ROUTING,
                new IngestMessage(taskId, AdmissionSupport.TENANT_ID, AdmissionSupport.KB_ID, docId, filename, objectKey, TraceContext.get()));
        log.info("已提交招生资料入库: {}", filename);
    }

    private String categoryOf(String filename) {
        if (filename.contains("计划")) return "招生计划";
        if (filename.contains("分数")) return "分数线";
        if (filename.contains("专业")) return "专业介绍";
        if (filename.contains("常见问题")) return "常见问题";
        return "招生政策";
    }
}
