package cn.zhiqi.kb;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 租户隔离：甲公司管理员不能访问乙公司的知识库。
 */
class PermissionIsolationTest {
    private PermissionService permissionService;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("org.h2.Driver");
        ds.setUrl("jdbc:h2:mem:kb;MODE=MySQL;DB_CLOSE_DELAY=-1");
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        jdbc.execute("CREATE TABLE kb_info (id VARCHAR(64) PRIMARY KEY, tenant_id VARCHAR(64), name VARCHAR(128), description VARCHAR(512), created_by VARCHAR(64), deleted TINYINT, created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
        jdbc.execute("CREATE TABLE kb_acl (kb_id VARCHAR(64), user_id VARCHAR(64), perm VARCHAR(16), PRIMARY KEY (kb_id, user_id))");
        jdbc.execute("CREATE TABLE sys_user (id VARCHAR(64) PRIMARY KEY, tenant_id VARCHAR(64) NOT NULL, username VARCHAR(64) NOT NULL, password_hash VARCHAR(128) NOT NULL, display_name VARCHAR(64) NOT NULL, role_code VARCHAR(32) NOT NULL)");
        jdbc.update("INSERT INTO sys_user(id, tenant_id, username, password_hash, display_name, role_code) VALUES ('u-a-admin','tenant-a','admin','x','甲','ADMIN')");
        jdbc.update("INSERT INTO sys_user(id, tenant_id, username, password_hash, display_name, role_code) VALUES ('u-b-admin','tenant-b','admin','x','乙','ADMIN')");
        jdbc.update("INSERT INTO kb_info(id, tenant_id, name, created_by, deleted) VALUES ('kb-a','tenant-a','甲库','u-a-admin',0)");
        jdbc.update("INSERT INTO kb_info(id, tenant_id, name, created_by, deleted) VALUES ('kb-b','tenant-b','乙库','u-b-admin',0)");
        jdbc.update("INSERT INTO kb_acl(kb_id, user_id, perm) VALUES ('kb-a','u-a-admin','WRITE')");
        jdbc.update("INSERT INTO kb_acl(kb_id, user_id, perm) VALUES ('kb-b','u-b-admin','WRITE')");

        permissionService = new PermissionService(jdbc);
    }

    @Test
    void tenantAdminCannotAccessOtherTenantKb() {
        UserContext tenantA = new UserContext("u-a-admin", "tenant-a", "admin", "ADMIN");
        UserContext tenantB = new UserContext("u-b-admin", "tenant-b", "admin", "ADMIN");
        assertTrue(permissionService.canAccess(tenantA, "kb-a"));
        assertFalse(permissionService.canAccess(tenantA, "kb-b"));
        assertTrue(permissionService.canAccess(tenantB, "kb-b"));
        assertFalse(permissionService.canAccess(tenantB, "kb-a"));
    }
}
