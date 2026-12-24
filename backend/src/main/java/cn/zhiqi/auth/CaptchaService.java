package cn.zhiqi.auth;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;

/**
 * 后端生成并校验登录验证码。验证码写入存储后带短有效期，校验时立即作废。
 */
@Service
public class CaptchaService {
    static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    static final int CODE_LENGTH = 4;

    private final CaptchaStore store;
    private final Duration ttl;
    private final SecureRandom random = new SecureRandom();

    @Autowired
    public CaptchaService(
            CaptchaStore store,
            @Value("${zhiqi.captcha-ttl-seconds:120}") long ttlSeconds
    ) {
        this(store, Duration.ofSeconds(Math.max(ttlSeconds, 1)));
    }

    CaptchaService(CaptchaStore store, Duration ttl) {
        this.store = store;
        this.ttl = ttl;
    }

    public Challenge issue() {
        String captchaId = UUID.randomUUID().toString().replace("-", "");
        String code = randomCode();
        store.put(captchaId, code, ttl);
        return new Challenge(captchaId, renderImage(code), ttl.toSeconds());
    }

    /**
     * 校验验证码。无论对错都会消耗该 captchaId，避免重复使用。
     */
    public boolean consume(String captchaId, String captchaCode) {
        if (captchaId == null || captchaId.isBlank() || captchaCode == null || captchaCode.isBlank()) {
            return false;
        }
        String expected = store.take(captchaId.trim());
        if (expected == null || expected.isBlank()) {
            return false;
        }
        return expected.equalsIgnoreCase(captchaCode.trim());
    }

    private String randomCode() {
        StringBuilder builder = new StringBuilder(CODE_LENGTH);
        for (int i = 0; i < CODE_LENGTH; i++) {
            builder.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
        }
        return builder.toString();
    }

    private String renderImage(String code) {
        StringBuilder svg = new StringBuilder();
        svg.append("<svg xmlns='http://www.w3.org/2000/svg' width='132' height='44' viewBox='0 0 132 44'>");
        svg.append("<rect width='132' height='44' fill='#f7f3ea'/>");
        for (int i = 0; i < 6; i++) {
            svg.append("<line x1='").append(random.nextInt(132))
                    .append("' y1='").append(random.nextInt(44))
                    .append("' x2='").append(random.nextInt(132))
                    .append("' y2='").append(random.nextInt(44))
                    .append("' stroke='#c4b8a4' stroke-width='1'/>");
        }
        for (int i = 0; i < code.length(); i++) {
            int x = 16 + i * 28;
            int y = 30 + random.nextInt(5) - 2;
            int rotate = random.nextInt(25) - 12;
            svg.append("<text x='").append(x).append("' y='").append(y)
                    .append("' fill='#1f2a24' font-size='24' font-family='monospace' font-weight='700'")
                    .append(" transform='rotate(").append(rotate).append(' ').append(x).append(' ').append(y).append(")'>")
                    .append(code.charAt(i))
                    .append("</text>");
        }
        svg.append("</svg>");
        String encoded = Base64.getEncoder().encodeToString(svg.toString().getBytes(StandardCharsets.UTF_8));
        return "data:image/svg+xml;base64," + encoded;
    }

    public record Challenge(String captchaId, String image, long expiresInSeconds) {
    }
}
