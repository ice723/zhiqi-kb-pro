package cn.zhiqi.auth;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 写入演示租户。密码只用于本地演示，正式环境应立刻修改。
 */
@Component
public class DataInitializer implements ApplicationRunner {
    private final JdbcTemplate jdbc;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    public DataInitializer(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        upsertTenant("tenant-a", "甲公司");
        upsertTenant("tenant-b", "乙公司");
        upsertUser("u-a-admin", "tenant-a", "admin", "Admin@123", "甲公司管理员", "ADMIN");
        upsertUser("u-b-admin", "tenant-b", "admin", "Admin@123", "乙公司管理员", "ADMIN");
    }

    private void upsertTenant(String id, String name) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM tenant WHERE id=?", Integer.class, id);
        if (count != null && count == 0) {
            jdbc.update("INSERT INTO tenant(id, name) VALUES (?, ?)", id, name);
        }
    }

    private void upsertUser(String id, String tenantId, String username, String password, String display, String role) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM sys_user WHERE id=?", Integer.class, id);
        if (count != null && count == 0) {
            jdbc.update(
                    "INSERT INTO sys_user(id, tenant_id, username, password_hash, display_name, role_code) VALUES (?,?,?,?,?,?)",
                    id, tenantId, username, encoder.encode(password), display, role
            );
        }
    }
}
