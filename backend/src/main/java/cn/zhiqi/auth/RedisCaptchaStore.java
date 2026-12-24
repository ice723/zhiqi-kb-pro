package cn.zhiqi.auth;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Component
public class RedisCaptchaStore implements CaptchaStore {
    private static final String KEY_PREFIX = "zhiqi:captcha:";

    private final StringRedisTemplate redis;

    public RedisCaptchaStore(StringRedisTemplate redis) {
        this.redis = redis;
    }

    @Override
    public void put(String captchaId, String code, Duration ttl) {
        redis.opsForValue().set(key(captchaId), code, ttl);
    }

    @Override
    public String take(String captchaId) {
        return redis.opsForValue().getAndDelete(key(captchaId));
    }

    private static String key(String captchaId) {
        return KEY_PREFIX + captchaId;
    }
}
