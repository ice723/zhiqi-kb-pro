package cn.zhiqi.kb;

import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import cn.zhiqi.common.TraceContext;

import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/kbs/{kbId}/documents")
public class DocumentController {
    private final JdbcTemplate jdbc;
    private final PermissionService permissionService;
    private final MinioStorage minioStorage;
    private final RabbitTemplate rabbitTemplate;
    private final DeleteService deleteService;

    public DocumentController(
            JdbcTemplate jdbc,
            PermissionService permissionService,
            MinioStorage minioStorage,
            RabbitTemplate rabbitTemplate,
            DeleteService deleteService
    ) {
        this.jdbc = jdbc;
        this.permissionService = permissionService;
        this.minioStorage = minioStorage;
        this.rabbitTemplate = rabbitTemplate;
        this.deleteService = deleteService;
    }

    @GetMapping
    public List<Map<String, Object>> list(
            @PathVariable String kbId,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader(value = "X-Username", required = false) String username,
            @RequestHeader(value = "X-Role", required = false) String role
    ) {
        UserContext user = permissionService.requireUser(userId, tenantId, username, role);
        permissionService.assertAccess(user, kbId);
        return jdbc.queryForList(
                """
                SELECT id, filename, status, error_message, chunk_count, created_at, category
                FROM kb_document
                WHERE kb_id=? AND tenant_id=? AND deleted=0
                ORDER BY created_at DESC
                """,
                kbId, user.tenantId()
        );
    }

    @PostMapping
    public Map<String, Object> upload(
            @PathVariable String kbId,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader(value = "X-Username", required = false) String username,
            @RequestHeader(value = "X-Role", required = false) String role,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "category", required = false) String category
    ) throws Exception {
        UserContext user = permissionService.requireUser(userId, tenantId, username, role);
        permissionService.assertAccess(user, kbId);
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择文件");
        }
        String filename = file.getOriginalFilename() == null ? "upload.md" : file.getOriginalFilename();
        String lower = filename.toLowerCase();
        if (!(lower.endsWith(".md") || lower.endsWith(".pdf") || lower.endsWith(".txt"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "目前支持 Markdown / PDF / TXT");
        }

        byte[] bytes = file.getBytes();
        String md5 = HexFormat.of().formatHex(MessageDigest.getInstance("MD5").digest(bytes));
        List<Map<String, Object>> existed = jdbc.queryForList(
                "SELECT id, status FROM kb_document WHERE kb_id=? AND content_md5=? AND deleted=0",
                kbId, md5
        );
        if (!existed.isEmpty()) {
            return Map.of(
                    "id", existed.get(0).get("id"),
                    "status", existed.get(0).get("status"),
                    "duplicated", true
            );
        }

        String docId = UUID.randomUUID().toString();
        String taskId = UUID.randomUUID().toString();
        String objectKey = user.tenantId() + "/" + kbId + "/" + docId + "/" + filename;
        minioStorage.put(objectKey, file.getInputStream(), bytes.length, file.getContentType());

        jdbc.update(
                """
                INSERT INTO kb_document(id, tenant_id, kb_id, filename, content_md5, object_key, status, created_by, category)
                VALUES (?,?,?,?,?,?,?,?,?)
                """,
                docId, user.tenantId(), kbId, filename, md5, objectKey, "PENDING", user.userId(),
                category == null || category.isBlank() ? "招生资料" : category
        );
        jdbc.update(
                "INSERT INTO ingest_task(id, doc_id, tenant_id, status) VALUES (?,?,?,?)",
                taskId, docId, user.tenantId(), "PENDING"
        );
        rabbitTemplate.convertAndSend(RabbitConfig.EXCHANGE, RabbitConfig.ROUTING,
                new IngestMessage(taskId, user.tenantId(), kbId, docId, filename, objectKey, TraceContext.get()));
        return Map.of("id", docId, "taskId", taskId, "status", "PENDING", "duplicated", false);
    }

    @DeleteMapping("/{docId}")
    public Map<String, Object> delete(
            @PathVariable String kbId,
            @PathVariable String docId,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader(value = "X-Username", required = false) String username,
            @RequestHeader(value = "X-Role", required = false) String role
    ) {
        UserContext user = permissionService.requireUser(userId, tenantId, username, role);
        permissionService.assertAccess(user, kbId);
        deleteService.deleteDocument(user, kbId, docId);
        return Map.of("deleted", true, "docId", docId);
    }
}
