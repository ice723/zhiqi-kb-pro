package cn.zhiqi.auth;

import java.time.Duration;

/**
 * 验证码存储。读取必须同时删除，保证同一验证码只能用一次。
 */
public interface CaptchaStore {
    void put(String captchaId, String code, Duration ttl);

    /**
     * 取出并删除验证码。不存在或已过期时返回 null。
     */
    String take(String captchaId);
}
