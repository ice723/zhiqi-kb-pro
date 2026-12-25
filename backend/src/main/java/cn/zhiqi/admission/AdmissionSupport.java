package cn.zhiqi.admission;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component
public class AdmissionSupport {
    public static final String TENANT_ID = "tenant-a";
    public static final String KB_ID = "kb-admission";

    private final JdbcTemplate jdbc;

    public AdmissionSupport(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public String tenantOrDefault(String tenantId) {
        return tenantId == null || tenantId.isBlank() ? TENANT_ID : tenantId;
    }

    public List<Map<String, Object>> query(String sql, List<Object> args) {
        return jdbc.queryForList(sql, args.toArray());
    }

    public void appendEquals(StringBuilder sql, List<Object> args, String column, Object value) {
        if (value == null) {
            return;
        }
        if (value instanceof String s && s.isBlank()) {
            return;
        }
        sql.append(" AND ").append(column).append("=?");
        args.add(value);
    }

    public List<String> distinct(String sql, Object... args) {
        return jdbc.query(sql, (rs, i) -> rs.getString(1), args);
    }

    public Map<String, Object> first(List<Map<String, Object>> rows) {
        return rows.isEmpty() ? Map.of() : rows.get(0);
    }

    public List<Object> args(Object... values) {
        List<Object> list = new ArrayList<>();
        for (Object value : values) {
            list.add(value);
        }
        return list;
    }
}
