package cn.zhiqi.common;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;

import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Vector;

/**
 * 让过滤器能补写请求头。业务控制器继续用 @RequestHeader 读取身份，不必改签名。
 */
public class HeaderRequestWrapper extends HttpServletRequestWrapper {
    private final Map<String, String> extra = new LinkedHashMap<>();

    public HeaderRequestWrapper(HttpServletRequest request) {
        super(request);
    }

    public void putHeader(String name, String value) {
        extra.put(name, value);
    }

    @Override
    public String getHeader(String name) {
        String value = extra.get(name);
        if (value != null) {
            return value;
        }
        // 请求头名大小写不敏感
        for (Map.Entry<String, String> entry : extra.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(name)) {
                return entry.getValue();
            }
        }
        return super.getHeader(name);
    }

    @Override
    public Enumeration<String> getHeaders(String name) {
        String value = getHeader(name);
        if (value == null) {
            return Collections.emptyEnumeration();
        }
        return new Vector<>(Collections.singletonList(value)).elements();
    }
}
