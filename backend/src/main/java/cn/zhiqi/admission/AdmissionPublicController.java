package cn.zhiqi.admission;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/public")
public class AdmissionPublicController {
    private final JdbcTemplate jdbc;
    private final AdmissionSupport support;

    public AdmissionPublicController(JdbcTemplate jdbc, AdmissionSupport support) {
        this.jdbc = jdbc;
        this.support = support;
    }

    public record MessageRequest(String title, String content, String contactName, String contactPhone) {
    }

    @GetMapping("/home")
    public Map<String, Object> home() {
        String tenant = AdmissionSupport.TENANT_ID;
        Map<String, Object> profile = support.first(jdbc.queryForList(
                "SELECT platform_name, overview, highlights, contact_hint FROM admission_profile WHERE tenant_id=?",
                tenant));
        List<Map<String, Object>> notices = jdbc.queryForList(
                "SELECT id, title, category, summary, published_at FROM admission_notice WHERE tenant_id=? AND deleted=0 ORDER BY published_at DESC, created_at DESC LIMIT 6",
                tenant);
        List<Map<String, Object>> majors = jdbc.queryForList(
                "SELECT id, name, category, duration, tuition, intro FROM admission_major WHERE tenant_id=? AND deleted=0 AND hot=1 ORDER BY name LIMIT 8",
                tenant);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("profile", profile);
        result.put("notices", notices);
        result.put("hotMajors", majors);
        return result;
    }

    @GetMapping("/majors")
    public List<Map<String, Object>> majors(@RequestParam(required = false) String keyword,
                                            @RequestParam(required = false) String category) {
        StringBuilder sql = new StringBuilder(
                "SELECT id, name, college, duration, category, intro, subject_requirement, tuition, hot FROM admission_major WHERE tenant_id=? AND deleted=0");
        List<Object> args = support.args(AdmissionSupport.TENANT_ID);
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND name LIKE ?");
            args.add("%" + keyword.trim() + "%");
        }
        support.appendEquals(sql, args, "category", category);
        sql.append(" ORDER BY hot DESC, name");
        return support.query(sql.toString(), args);
    }

    @GetMapping("/majors/{id}")
    public Map<String, Object> majorDetail(@PathVariable String id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, name, college, duration, category, intro, subject_requirement, tuition, hot FROM admission_major WHERE id=? AND tenant_id=? AND deleted=0",
                id, AdmissionSupport.TENANT_ID);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "专业不存在");
        }
        Map<String, Object> major = new LinkedHashMap<>(rows.get(0));
        major.put("plans", jdbc.queryForList(
                "SELECT year, province, subject_type, plan_count, tuition FROM admission_plan WHERE tenant_id=? AND deleted=0 AND major_name=? ORDER BY year DESC, province LIMIT 20",
                AdmissionSupport.TENANT_ID, major.get("name")));
        major.put("scores", jdbc.queryForList(
                "SELECT year, province, subject_type, min_score, min_rank, max_score, avg_score FROM admission_score WHERE tenant_id=? AND deleted=0 AND major_name=? ORDER BY year DESC, province LIMIT 20",
                AdmissionSupport.TENANT_ID, major.get("name")));
        return major;
    }

    @GetMapping("/plans")
    public Map<String, Object> plans(@RequestParam(required = false) Integer year,
                                     @RequestParam(required = false) String province,
                                     @RequestParam(required = false) String subjectType,
                                     @RequestParam(required = false) String majorName) {
        StringBuilder sql = new StringBuilder(
                "SELECT id, year, province, subject_type, batch_name, major_name, plan_count, duration, tuition, subject_requirement FROM admission_plan WHERE tenant_id=? AND deleted=0");
        List<Object> args = support.args(AdmissionSupport.TENANT_ID);
        support.appendEquals(sql, args, "year", year);
        support.appendEquals(sql, args, "province", province);
        support.appendEquals(sql, args, "subject_type", subjectType);
        support.appendEquals(sql, args, "major_name", majorName);
        sql.append(" ORDER BY year DESC, province, subject_type, major_name");
        return Map.of(
                "items", support.query(sql.toString(), args),
                "filters", planFilters()
        );
    }

    @GetMapping("/scores")
    public Map<String, Object> scores(@RequestParam(required = false) Integer year,
                                      @RequestParam(required = false) String province,
                                      @RequestParam(required = false) String subjectType,
                                      @RequestParam(required = false) String majorName) {
        StringBuilder sql = new StringBuilder(
                "SELECT id, year, province, subject_type, batch_name, major_name, control_line, max_score, min_score, min_rank, avg_score FROM admission_score WHERE tenant_id=? AND deleted=0");
        List<Object> args = support.args(AdmissionSupport.TENANT_ID);
        support.appendEquals(sql, args, "year", year);
        support.appendEquals(sql, args, "province", province);
        support.appendEquals(sql, args, "subject_type", subjectType);
        support.appendEquals(sql, args, "major_name", majorName);
        sql.append(" ORDER BY year DESC, province, subject_type, min_score DESC");
        return Map.of(
                "items", support.query(sql.toString(), args),
                "filters", scoreFilters()
        );
    }

    @GetMapping("/notices")
    public List<Map<String, Object>> notices(@RequestParam(required = false) String category) {
        StringBuilder sql = new StringBuilder(
                "SELECT id, title, category, summary, published_at FROM admission_notice WHERE tenant_id=? AND deleted=0");
        List<Object> args = support.args(AdmissionSupport.TENANT_ID);
        support.appendEquals(sql, args, "category", category);
        sql.append(" ORDER BY published_at DESC, created_at DESC");
        return support.query(sql.toString(), args);
    }

    @GetMapping("/notices/{id}")
    public Map<String, Object> noticeDetail(@PathVariable String id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, title, category, summary, content, published_at FROM admission_notice WHERE id=? AND tenant_id=? AND deleted=0",
                id, AdmissionSupport.TENANT_ID);
        if (rows.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "公告不存在");
        }
        return rows.get(0);
    }

    @GetMapping("/faqs")
    public List<Map<String, Object>> faqs() {
        return jdbc.queryForList(
                "SELECT id, category, question, answer FROM admission_faq WHERE tenant_id=? AND deleted=0 ORDER BY sort_no, question",
                AdmissionSupport.TENANT_ID);
    }

    @PostMapping("/messages")
    public Map<String, Object> submitMessage(
            @RequestBody MessageRequest req,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-Guest-Id", required = false) String guestId
    ) {
        if (req == null || req.title() == null || req.title().isBlank() || req.content() == null || req.content().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请填写留言标题和内容");
        }
        String id = UUID.randomUUID().toString();
        jdbc.update(
                "INSERT INTO admission_message(id, tenant_id, user_id, guest_id, contact_name, contact_phone, title, content, status) VALUES (?,?,?,?,?,?,?,?,?)",
                id, AdmissionSupport.TENANT_ID, blankToNull(userId), blankToNull(guestId),
                req.contactName(), req.contactPhone(), req.title().trim(), req.content().trim(), "PENDING");
        return Map.of("id", id, "status", "PENDING");
    }

    @GetMapping("/messages")
    public List<Map<String, Object>> myMessages(
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-Guest-Id", required = false) String guestId
    ) {
        if ((userId == null || userId.isBlank()) && (guestId == null || guestId.isBlank())) {
            return List.of();
        }
        if (userId != null && !userId.isBlank()) {
            return jdbc.queryForList(
                    "SELECT id, title, content, status, reply_content, replied_at, created_at, contact_name FROM admission_message WHERE tenant_id=? AND user_id=? ORDER BY created_at DESC",
                    AdmissionSupport.TENANT_ID, userId);
        }
        return jdbc.queryForList(
                "SELECT id, title, content, status, reply_content, replied_at, created_at, contact_name FROM admission_message WHERE tenant_id=? AND user_id IS NULL AND guest_id=? ORDER BY created_at DESC",
                AdmissionSupport.TENANT_ID, guestId);
    }

    private Map<String, Object> planFilters() {
        return Map.of(
                "years", support.distinct("SELECT DISTINCT year FROM admission_plan WHERE tenant_id=? AND deleted=0 ORDER BY year DESC", AdmissionSupport.TENANT_ID),
                "provinces", support.distinct("SELECT DISTINCT province FROM admission_plan WHERE tenant_id=? AND deleted=0 ORDER BY province", AdmissionSupport.TENANT_ID),
                "subjectTypes", support.distinct("SELECT DISTINCT subject_type FROM admission_plan WHERE tenant_id=? AND deleted=0 ORDER BY subject_type", AdmissionSupport.TENANT_ID),
                "majors", support.distinct("SELECT DISTINCT major_name FROM admission_plan WHERE tenant_id=? AND deleted=0 ORDER BY major_name", AdmissionSupport.TENANT_ID)
        );
    }

    private Map<String, Object> scoreFilters() {
        return Map.of(
                "years", support.distinct("SELECT DISTINCT year FROM admission_score WHERE tenant_id=? AND deleted=0 ORDER BY year DESC", AdmissionSupport.TENANT_ID),
                "provinces", support.distinct("SELECT DISTINCT province FROM admission_score WHERE tenant_id=? AND deleted=0 ORDER BY province", AdmissionSupport.TENANT_ID),
                "subjectTypes", support.distinct("SELECT DISTINCT subject_type FROM admission_score WHERE tenant_id=? AND deleted=0 ORDER BY subject_type", AdmissionSupport.TENANT_ID),
                "majors", support.distinct("SELECT DISTINCT major_name FROM admission_score WHERE tenant_id=? AND deleted=0 ORDER BY major_name", AdmissionSupport.TENANT_ID)
        );
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }
}
