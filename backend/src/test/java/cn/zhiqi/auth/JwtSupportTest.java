package cn.zhiqi.auth;

import cn.zhiqi.common.JwtSupport;
import io.jsonwebtoken.Claims;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class JwtSupportTest {
    @Test
    void issueAndParseKeepTenant() {
        String secret = "zhiqi-kb-pro-demo-secret-key-32b";
        String token = JwtSupport.issue(secret, "u1", "tenant-a", "admin", "ADMIN", 600);
        Claims claims = JwtSupport.parse(secret, token);
        assertEquals("u1", claims.getSubject());
        assertEquals("tenant-a", claims.get("tenantId"));
    }
}
