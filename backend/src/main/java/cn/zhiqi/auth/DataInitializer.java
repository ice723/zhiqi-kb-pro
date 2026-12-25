package cn.zhiqi.auth;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 写入平台账号。密码只从环境变量读取，不写入仓库。
 */
@Component
@Order(10)
public class DataInitializer implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(DataInitializer.class);
    private final JdbcTemplate jdbc;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final String adminPassword;
    private final String userPassword;

    public DataInitializer(
            JdbcTemplate jdbc,
            @Value("${zhiqi.admin-password:}") String adminPassword,
            @Value("${zhiqi.user-password:}") String userPassword
    ) {
        this.jdbc = jdbc;
        this.adminPassword = adminPassword;
        this.userPassword = userPassword;
    }

    @Override
    public void run(ApplicationArguments args) {
        upsertTenant("tenant-a", "高校招生咨询平台");
        upsertTenant("tenant-b", "备用租户");
        if (adminPassword == null || adminPassword.isBlank()) {
            log.warn("未配置管理员密码环境变量，跳过管理员账号初始化");
        } else {
            upsertUser("u-a-admin", "tenant-a", "admin", adminPassword, "招生办管理员", "ADMIN");
            upsertUser("u-b-admin", "tenant-b", "admin", adminPassword, "备用管理员", "ADMIN");
        }
        if (userPassword == null || userPassword.isBlank()) {
            log.warn("未配置考生账号密码环境变量，跳过考生账号初始化");
        } else {
            upsertUser("u-a-student", "tenant-a", "student", userPassword, "考生用户", "USER");
        }
    }

    private void upsertTenant(String id, String name) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM tenant WHERE id=?", Integer.class, id);
        if (count != null && count == 0) {
            jdbc.update("INSERT INTO tenant(id, name) VALUES (?, ?)", id, name);
        } else {
            jdbc.update("UPDATE tenant SET name=? WHERE id=?", name, id);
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
