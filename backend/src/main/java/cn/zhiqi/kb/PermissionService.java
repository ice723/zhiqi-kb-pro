package cn.zhiqi.kb;

import org.springframework.cache.annotation.Cacheable;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * 知识库权限：管理员可访问本租户全部知识库，普通用户只能访问 ACL 中的库。
 * 任何查询在下发给 RAG 引擎之前都必须先经过这里。
 */
@Service
public class PermissionService {
    private final JdbcTemplate jdbc;
    public PermissionService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public UserContext requireUser(String userId, String tenantId, String username, String role) {
        if (userId == null || tenantId == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "缺少登录身份");
        }
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user WHERE id=? AND tenant_id=?",
                Integer.class, userId, tenantId
        );
        if (count == null || count == 0) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "登录状态无效");
        }
        return new UserContext(userId, tenantId, username, role);
    }

    @Cacheable(cacheNames = "kbAccess", key = "#user.tenantId + ':' + #user.userId + ':' + #kbId")
    public boolean canAccess(UserContext user, String kbId) {
        Integer exists = jdbc.queryForObject(
                "SELECT COUNT(*) FROM kb_info WHERE id=? AND tenant_id=? AND deleted=0",
                Integer.class, kbId, user.tenantId()
        );
        if (exists == null || exists == 0) {
            return false;
        }
        if (user.admin()) {
            return true;
        }
        Integer acl = jdbc.queryForObject(
                "SELECT COUNT(*) FROM kb_acl WHERE kb_id=? AND user_id=?",
                Integer.class, kbId, user.userId()
        );
        return acl != null && acl > 0;
    }

    public void assertAccess(UserContext user, String kbId) {
        if (!canAccess(user, kbId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "无权访问该知识库");
        }
    }

    public List<String> accessibleKbIds(UserContext user) {
        if (user.admin()) {
            return jdbc.query(
                    "SELECT id FROM kb_info WHERE tenant_id=? AND deleted=0",
                    (rs, i) -> rs.getString(1),
                    user.tenantId()
            );
        }
        return jdbc.query(
                """
                SELECT k.id FROM kb_info k
                JOIN kb_acl a ON a.kb_id = k.id
                WHERE k.tenant_id=? AND k.deleted=0 AND a.user_id=?
                """,
                (rs, i) -> rs.getString(1),
                user.tenantId(), user.userId()
        );
    }
}
