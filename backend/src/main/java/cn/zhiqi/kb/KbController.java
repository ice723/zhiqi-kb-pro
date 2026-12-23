package cn.zhiqi.kb;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/kbs")
public class KbController {
    private final JdbcTemplate jdbc;
    private final PermissionService permissionService;

    public KbController(JdbcTemplate jdbc, PermissionService permissionService) {
        this.jdbc = jdbc;
        this.permissionService = permissionService;
    }

    public record CreateKbRequest(String name, String description) {
    }

    @GetMapping
    public List<Map<String, Object>> list(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader(value = "X-Username", required = false) String username,
            @RequestHeader(value = "X-Role", required = false) String role
    ) {
        UserContext user = permissionService.requireUser(userId, tenantId, username, role);
        List<String> ids = permissionService.accessibleKbIds(user);
        if (ids.isEmpty()) {
            return List.of();
        }
        String placeholders = String.join(",", ids.stream().map(id -> "?").toList());
        return jdbc.queryForList("SELECT id, name, description, created_at FROM kb_info WHERE id IN (" + placeholders + ") ORDER BY created_at DESC", ids.toArray());
    }

    @PostMapping
    @CacheEvict(cacheNames = "kbAccess", allEntries = true)
    public Map<String, Object> create(
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader(value = "X-Username", required = false) String username,
            @RequestHeader(value = "X-Role", required = false) String role,
            @RequestBody CreateKbRequest req
    ) {
        UserContext user = permissionService.requireUser(userId, tenantId, username, role);
        if (req == null || req.name() == null || req.name().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "知识库名称不能为空");
        }
        String id = UUID.randomUUID().toString();
        jdbc.update(
                "INSERT INTO kb_info(id, tenant_id, name, description, created_by) VALUES (?,?,?,?,?)",
                id, user.tenantId(), req.name().trim(), req.description(), user.userId()
        );
        jdbc.update("INSERT INTO kb_acl(kb_id, user_id, perm) VALUES (?,?,?)", id, user.userId(), "WRITE");
        return Map.of("id", id, "name", req.name().trim());
    }

    @GetMapping("/{kbId}")
    public Map<String, Object> detail(
            @PathVariable String kbId,
            @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader(value = "X-Username", required = false) String username,
            @RequestHeader(value = "X-Role", required = false) String role
    ) {
        UserContext user = permissionService.requireUser(userId, tenantId, username, role);
        permissionService.assertAccess(user, kbId);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, name, description, created_at FROM kb_info WHERE id=? AND tenant_id=? AND deleted=0",
                kbId, user.tenantId()
        );
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "知识库不存在");
        }
        return rows.get(0);
    }
}
