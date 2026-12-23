package cn.zhiqi.kb;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 删除采用最终一致：先在 MySQL 逻辑删除，对外立刻不可见，
 * 再删向量和对象存储；失败写入补偿表，由定时任务重试。
 */
@Service
public class DeleteService {
    private static final Logger log = LoggerFactory.getLogger(DeleteService.class);

    private final JdbcTemplate jdbc;
    private final RagClient ragClient;
    private final MinioStorage minioStorage;

    public DeleteService(JdbcTemplate jdbc, RagClient ragClient, MinioStorage minioStorage) {
        this.jdbc = jdbc;
        this.ragClient = ragClient;
        this.minioStorage = minioStorage;
    }

    public void deleteDocument(UserContext user, String kbId, String docId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, object_key FROM kb_document WHERE id=? AND kb_id=? AND tenant_id=? AND deleted=0",
                docId, kbId, user.tenantId()
        );
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "文档不存在");
        }
        String objectKey = String.valueOf(rows.get(0).get("object_key"));
        jdbc.update("UPDATE kb_document SET deleted=1, status='DELETED' WHERE id=?", docId);

        boolean vectorDone = false;
        boolean objectDone = false;
        String error = null;
        try {
            ragClient.deleteDoc(user.tenantId(), docId);
            vectorDone = true;
        } catch (Exception ex) {
            error = ex.getMessage();
            log.warn("删除向量失败 doc={}", docId, ex);
        }
        try {
            minioStorage.remove(objectKey);
            objectDone = true;
        } catch (Exception ex) {
            error = ex.getMessage();
            log.warn("删除对象失败 doc={}", docId, ex);
        }
        if (!vectorDone || !objectDone) {
            jdbc.update(
                    """
                    INSERT INTO delete_compensation(id, tenant_id, doc_id, object_key, vector_done, object_done, last_error)
                    VALUES (?,?,?,?,?,?,?)
                    """,
                    UUID.randomUUID().toString(), user.tenantId(), docId, objectKey,
                    vectorDone ? 1 : 0, objectDone ? 1 : 0, error
            );
        }
    }

    @Scheduled(fixedDelay = 30000)
    public void retry() {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM delete_compensation WHERE vector_done=0 OR object_done=0"
        );
        for (Map<String, Object> row : rows) {
            String id = String.valueOf(row.get("id"));
            String tenantId = String.valueOf(row.get("tenant_id"));
            String docId = String.valueOf(row.get("doc_id"));
            String objectKey = String.valueOf(row.get("object_key"));
            boolean vectorDone = toBool(row.get("vector_done"));
            boolean objectDone = toBool(row.get("object_done"));
            try {
                if (!vectorDone) {
                    ragClient.deleteDoc(tenantId, docId);
                    vectorDone = true;
                }
                if (!objectDone) {
                    minioStorage.remove(objectKey);
                    objectDone = true;
                }
                jdbc.update(
                        "UPDATE delete_compensation SET vector_done=?, object_done=?, attempts=attempts+1, last_error=NULL WHERE id=?",
                        vectorDone ? 1 : 0, objectDone ? 1 : 0, id
                );
            } catch (Exception ex) {
                jdbc.update(
                        "UPDATE delete_compensation SET attempts=attempts+1, last_error=? WHERE id=?",
                        ex.getMessage(), id
                );
            }
        }
    }

    private boolean toBool(Object value) {
        if (value instanceof Boolean b) {
            return b;
        }
        if (value instanceof Number n) {
            return n.intValue() != 0;
        }
        return false;
    }
}
