package cn.zhiqi.admission;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 问到分数线或计划人数时，先查结构化表，把准确数字交给 RAG 组织回答。
 */
@Service
public class StructuredFactService {
    private static final Pattern YEAR = Pattern.compile("(20\\d{2})");
    private static final List<String> PROVINCES = List.of(
            "北京", "天津", "河北", "山西", "内蒙古", "辽宁", "吉林", "黑龙江", "上海", "江苏",
            "浙江", "安徽", "福建", "江西", "山东", "河南", "湖北", "湖南", "广东", "广西",
            "海南", "重庆", "四川", "贵州", "云南", "西藏", "陕西", "甘肃", "青海", "宁夏",
            "新疆", "香港", "澳门", "台湾");
    private final JdbcTemplate jdbc;

    public StructuredFactService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public String lookup(String tenantId, String query) {
        if (query == null || query.isBlank()) {
            return "";
        }
        boolean askScore = containsAny(query, "分数线", "最低分", "录取分", "位次", "投档分")
                || (query.contains("分数") && containsAny(query, "多少", "查询", "是"));
        boolean askPlan = containsAny(query, "计划人数", "招生人数", "招多少")
                || (query.contains("计划") && containsAny(query, "多少", "人数"));
        if (!askScore && !askPlan) {
            return "";
        }
        Integer year = extractYear(query);
        // 省份未入库也要保留筛选条件，避免拿其他省份的数据作答。
        String province = matchKnown(query, PROVINCES);
        String subject = matchKnown(query, List.of("物理类", "历史类", "艺术类", "专升本", "综合改革"));
        String major = matchKnown(query, jdbc.query(
                "SELECT name FROM admission_major WHERE tenant_id=? AND deleted=0 "
                        + "UNION SELECT major_name FROM admission_plan WHERE tenant_id=? AND deleted=0 "
                        + "UNION SELECT major_name FROM admission_score WHERE tenant_id=? AND deleted=0",
                (rs, i) -> rs.getString(1), tenantId, tenantId, tenantId));

        StringBuilder facts = new StringBuilder();
        if (askPlan) {
            facts.append(formatPlans(tenantId, year, province, subject, major));
        }
        if (askScore) {
            facts.append(formatScores(tenantId, year, province, subject, major));
        }
        return facts.toString().trim();
    }

    private String formatPlans(String tenantId, Integer year, String province, String subject, String major) {
        StringBuilder sql = new StringBuilder(
                "SELECT year, province, subject_type, batch_name, major_name, plan_count, tuition, subject_requirement FROM admission_plan WHERE tenant_id=? AND deleted=0");
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        if (year != null) {
            sql.append(" AND year=?");
            args.add(year);
        }
        if (province != null) {
            sql.append(" AND province=?");
            args.add(province);
        }
        if (subject != null) {
            sql.append(" AND subject_type=?");
            args.add(subject);
        }
        if (major != null) {
            sql.append(" AND major_name=?");
            args.add(major);
        }
        sql.append(" ORDER BY year DESC, province, subject_type, major_name LIMIT 30");
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());
        if (rows.isEmpty()) {
            return "结构化招生计划：当前条件下没有收录对应计划人数。\n";
        }
        StringBuilder out = new StringBuilder("结构化招生计划（来自业务库准确数字）：\n");
        for (Map<String, Object> row : rows) {
            out.append("- ")
                    .append(row.get("year")).append("年 ")
                    .append(row.get("province")).append(" ")
                    .append(row.get("subject_type")).append(" ")
                    .append(row.get("major_name"))
                    .append("：计划 ").append(row.get("plan_count")).append(" 人");
            if (row.get("tuition") != null) {
                out.append("，学费 ").append(row.get("tuition")).append(" 元/年");
            }
            if (row.get("subject_requirement") != null) {
                out.append("，选考要求 ").append(row.get("subject_requirement"));
            }
            out.append('\n');
        }
        return out.toString();
    }

    private String formatScores(String tenantId, Integer year, String province, String subject, String major) {
        StringBuilder sql = new StringBuilder(
                "SELECT year, province, subject_type, batch_name, major_name, control_line, max_score, min_score, min_rank, avg_score FROM admission_score WHERE tenant_id=? AND deleted=0");
        List<Object> args = new ArrayList<>();
        args.add(tenantId);
        if (year != null) {
            sql.append(" AND year=?");
            args.add(year);
        }
        if (province != null) {
            sql.append(" AND province=?");
            args.add(province);
        }
        if (subject != null) {
            sql.append(" AND subject_type=?");
            args.add(subject);
        }
        if (major != null) {
            sql.append(" AND major_name=?");
            args.add(major);
        }
        sql.append(" ORDER BY year DESC, province, subject_type, min_score DESC LIMIT 30");
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());
        if (rows.isEmpty()) {
            return "结构化历年分数：当前条件下没有收录对应分数线。\n";
        }
        StringBuilder out = new StringBuilder("结构化历年分数（来自业务库准确数字）：\n");
        for (Map<String, Object> row : rows) {
            out.append("- ")
                    .append(row.get("year")).append("年 ")
                    .append(row.get("province")).append(" ")
                    .append(row.get("subject_type")).append(" ")
                    .append(row.get("major_name"))
                    .append("：最低分 ").append(row.get("min_score"));
            if (row.get("min_rank") != null) {
                out.append("，最低位次 ").append(row.get("min_rank"));
            }
            if (row.get("max_score") != null) {
                out.append("，最高分 ").append(row.get("max_score"));
            }
            if (row.get("avg_score") != null) {
                out.append("，平均分 ").append(row.get("avg_score"));
            }
            out.append('\n');
        }
        return out.toString();
    }

    // 只处理明确的换年追问，不将上一个问题的其他条件带入新问题。
    String resolveYearFollowup(String query, List<Map<String, Object>> history) {
        if (!query.strip().matches("(那|那么|换成)? *20[0-9]{2} *年? *(呢|怎么样)?[？?。]?")) return query;
        for (int i = history.size() - 1; i >= 0; i--) {
            Map<String, Object> item = history.get(i);
            if (!"user".equals(item.get("role"))) continue;
            String previous = String.valueOf(item.get("text"));
            if (previous.equals(query)) continue;
            if (!containsAny(previous, "计划", "人数", "招多少", "分数", "最低分", "位次", "录取分")) break;
            Matcher year = YEAR.matcher(previous);
            if (year.find() && !year.find()) return YEAR.matcher(previous).replaceFirst(extractYear(query).toString());
            break;
        }
        return query;
    }

    private Integer extractYear(String query) {
        Matcher matcher = YEAR.matcher(query);
        return matcher.find() ? Integer.parseInt(matcher.group(1)) : null;
    }

    private String matchKnown(String query, List<String> values) {
        String hit = null;
        for (String value : values) {
            if (value != null && !value.isBlank() && query.contains(value)) {
                if (hit == null || value.length() > hit.length()) {
                    hit = value;
                }
            }
        }
        return hit;
    }

    private boolean containsAny(String query, String... words) {
        for (String word : words) {
            if (query.contains(word)) {
                return true;
            }
        }
        return false;
    }
}
