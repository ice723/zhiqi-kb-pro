package cn.zhiqi.auth;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CaptchaServiceTest {
    private MutableClock clock;
    private InMemoryCaptchaStore store;
    private CaptchaService captchaService;

    @BeforeEach
    void setUp() {
        clock = new MutableClock(Instant.parse("2026-12-24T00:00:00Z"));
        store = new InMemoryCaptchaStore(clock);
        captchaService = new CaptchaService(store, Duration.ofSeconds(120));
    }

    @Test
    void issueStoresCodeAndReturnsImage() {
        CaptchaService.Challenge challenge = captchaService.issue();
        assertNotNull(challenge.captchaId());
        assertTrue(challenge.image().startsWith("data:image/png;base64,"));
        assertTrue(challenge.expiresInSeconds() <= 120);
        String code = store.peek(challenge.captchaId());
        assertNotNull(code);
        assertTrue(code.length() == CaptchaService.CODE_LENGTH);
        byte[] png = Base64.getDecoder().decode(challenge.image().substring("data:image/png;base64,".length()));
        assertArrayEquals(new byte[] {(byte) 0x89, 0x50, 0x4E, 0x47}, new byte[] {png[0], png[1], png[2], png[3]});
        String payloadText = new String(png, StandardCharsets.ISO_8859_1);
        assertFalse(payloadText.contains("<svg"));
        assertFalse(payloadText.contains("<text"));
        assertFalse(challenge.image().contains("<text"));
    }

    @Test
    void consumeAcceptsMatchingCodeOnce() {
        CaptchaService.Challenge challenge = captchaService.issue();
        String code = store.peek(challenge.captchaId());
        assertTrue(captchaService.consume(challenge.captchaId(), code.toLowerCase()));
        assertFalse(captchaService.consume(challenge.captchaId(), code));
    }

    @Test
    void wrongCodeConsumesCaptcha() {
        CaptchaService.Challenge challenge = captchaService.issue();
        String code = store.peek(challenge.captchaId());
        assertFalse(captchaService.consume(challenge.captchaId(), "ZZZZ"));
        assertFalse(captchaService.consume(challenge.captchaId(), code));
    }

    @Test
    void expiredCaptchaCannotBeUsed() {
        CaptchaService.Challenge challenge = captchaService.issue();
        String code = store.peek(challenge.captchaId());
        clock.plusSeconds(121);
        assertFalse(captchaService.consume(challenge.captchaId(), code));
    }

    @Test
    void refreshIssuesDifferentCaptcha() {
        CaptchaService.Challenge first = captchaService.issue();
        CaptchaService.Challenge second = captchaService.issue();
        assertNotEquals(first.captchaId(), second.captchaId());
        assertNotNull(store.peek(second.captchaId()));
    }

    private static final class MutableClock extends Clock {
        private final AtomicReference<Instant> instant;

        private MutableClock(Instant instant) {
            this.instant = new AtomicReference<>(instant);
        }

        void plusSeconds(long seconds) {
            instant.updateAndGet(current -> current.plusSeconds(seconds));
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant.get();
        }
    }
}
