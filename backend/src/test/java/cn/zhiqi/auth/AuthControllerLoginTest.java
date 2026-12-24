package cn.zhiqi.auth;

import cn.zhiqi.common.JwtSupport;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AuthControllerLoginTest {
    private static final String SECRET = "zhiqi-kb-pro-demo-secret-key-32b";
    private static final String PASSWORD = "login-test-password";

    private InMemoryCaptchaStore store;
    private CaptchaService captchaService;
    private AuthController controller;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("org.h2.Driver");
        ds.setUrl("jdbc:h2:mem:auth;MODE=MySQL;DB_CLOSE_DELAY=-1");
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        jdbc.execute("DROP TABLE IF EXISTS sys_user");
        jdbc.execute("CREATE TABLE sys_user (id VARCHAR(64) PRIMARY KEY, tenant_id VARCHAR(64) NOT NULL, username VARCHAR(64) NOT NULL, password_hash VARCHAR(128) NOT NULL, display_name VARCHAR(64) NOT NULL, role_code VARCHAR(32) NOT NULL)");
        String hash = new BCryptPasswordEncoder().encode(PASSWORD);
        jdbc.update(
                "INSERT INTO sys_user(id, tenant_id, username, password_hash, display_name, role_code) VALUES (?,?,?,?,?,?)",
                "u-a-admin", "tenant-a", "admin", hash, "甲公司管理员", "ADMIN"
        );

        store = new InMemoryCaptchaStore(Clock.systemUTC());
        captchaService = new CaptchaService(store, Duration.ofSeconds(120));
        controller = new AuthController(jdbc, captchaService, SECRET, 600);
    }

    @Test
    void loginSucceedsWhenTenantCredentialsAndCaptchaMatch() {
        CaptchaService.Challenge challenge = captchaService.issue();
        Map<String, Object> result = controller.login(new AuthController.LoginRequest(
                "tenant-a", "admin", PASSWORD, challenge.captchaId(), store.peek(challenge.captchaId())
        ));
        String token = String.valueOf(result.get("token"));
        assertNotNull(token);
        Claims claims = JwtSupport.parse(SECRET, token);
        assertEquals("u-a-admin", claims.getSubject());
        assertEquals("tenant-a", claims.get("tenantId"));
        assertEquals("admin", result.get("username"));
        assertEquals("甲公司管理员", result.get("displayName"));
    }

    @Test
    void loginRejectsWrongCaptcha() {
        CaptchaService.Challenge challenge = captchaService.issue();
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> controller.login(
                new AuthController.LoginRequest("tenant-a", "admin", PASSWORD, challenge.captchaId(), "ZZZZ")
        ));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    void loginRejectsReusedCaptcha() {
        CaptchaService.Challenge challenge = captchaService.issue();
        String code = store.peek(challenge.captchaId());
        controller.login(new AuthController.LoginRequest("tenant-a", "admin", PASSWORD, challenge.captchaId(), code));
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> controller.login(
                new AuthController.LoginRequest("tenant-a", "admin", PASSWORD, challenge.captchaId(), code)
        ));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }

    @Test
    void loginRejectsWrongPasswordEvenWithValidCaptcha() {
        CaptchaService.Challenge challenge = captchaService.issue();
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> controller.login(
                new AuthController.LoginRequest(
                        "tenant-a", "admin", "wrong-password", challenge.captchaId(), store.peek(challenge.captchaId())
                )
        ));
        assertEquals(HttpStatus.UNAUTHORIZED, ex.getStatusCode());
    }

    @Test
    void loginRejectsMissingCaptcha() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> controller.login(
                new AuthController.LoginRequest("tenant-a", "admin", PASSWORD, null, null)
        ));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
    }
}
