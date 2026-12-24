package cn.zhiqi.auth;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;

/**
 * 后端生成并校验登录验证码。验证码写入存储后带短有效期，校验时立即作废。
 * 图片以 PNG 栅格返回，响应里不包含可直接读取的字符文本。
 */
@Service
public class CaptchaService {
    static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    static final int CODE_LENGTH = 4;
    private static final int IMAGE_WIDTH = 132;
    private static final int IMAGE_HEIGHT = 44;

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
        BufferedImage image = new BufferedImage(IMAGE_WIDTH, IMAGE_HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            graphics.setColor(new Color(0xf7, 0xf3, 0xea));
            graphics.fillRect(0, 0, IMAGE_WIDTH, IMAGE_HEIGHT);

            graphics.setColor(new Color(0xc4, 0xb8, 0xa4));
            for (int i = 0; i < 6; i++) {
                graphics.drawLine(
                        random.nextInt(IMAGE_WIDTH),
                        random.nextInt(IMAGE_HEIGHT),
                        random.nextInt(IMAGE_WIDTH),
                        random.nextInt(IMAGE_HEIGHT)
                );
            }
            for (int i = 0; i < 18; i++) {
                graphics.fillRect(random.nextInt(IMAGE_WIDTH), random.nextInt(IMAGE_HEIGHT), 1, 1);
            }

            graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 24));
            graphics.setColor(new Color(0x1f, 0x2a, 0x24));
            for (int i = 0; i < code.length(); i++) {
                int x = 16 + i * 28;
                int y = 30 + random.nextInt(5) - 2;
                double angle = Math.toRadians(random.nextInt(25) - 12);
                AffineTransform original = graphics.getTransform();
                graphics.rotate(angle, x, y);
                graphics.drawString(String.valueOf(code.charAt(i)), x, y);
                graphics.setTransform(original);
            }
        } finally {
            graphics.dispose();
        }

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (!ImageIO.write(image, "png", out)) {
                throw new IllegalStateException("无法生成验证码图片");
            }
            return "data:image/png;base64," + Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (IOException ex) {
            throw new IllegalStateException("无法生成验证码图片", ex);
        }
    }

    public record Challenge(String captchaId, String image, long expiresInSeconds) {
    }
}
