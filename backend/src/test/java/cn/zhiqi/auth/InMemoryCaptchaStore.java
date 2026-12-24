package cn.zhiqi.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

class InMemoryCaptchaStore implements CaptchaStore {
    private final Clock clock;
    private final Map<String, Entry> entries = new ConcurrentHashMap<>();

    InMemoryCaptchaStore(Clock clock) {
        this.clock = clock;
    }

    @Override
    public void put(String captchaId, String code, Duration ttl) {
        entries.put(captchaId, new Entry(code, clock.instant().plus(ttl)));
    }

    @Override
    public String take(String captchaId) {
        Entry entry = entries.remove(captchaId);
        if (entry == null || !clock.instant().isBefore(entry.expiresAt())) {
            return null;
        }
        return entry.code();
    }

    String peek(String captchaId) {
        Entry entry = entries.get(captchaId);
        return entry == null ? null : entry.code();
    }

    private record Entry(String code, Instant expiresAt) {
    }
}
