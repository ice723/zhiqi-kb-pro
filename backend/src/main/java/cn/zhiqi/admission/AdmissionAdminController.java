package cn.zhiqi.admission;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin")
public class AdmissionAdminController {
    private final JdbcTemplate jdbc;

    public AdmissionAdminController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record MajorBody(String name, String college, String duration, String category, String intro,
                            String subjectRequirement, Integer tuition, Boolean hot, String sourceNote, String sourceUrl) {
    }

    public record PlanBody(Integer year, String province, String subjectType, String batchName, String majorName,
                           Integer planCount, String duration, Integer tuition, String subjectRequirement,
                           String sourceNote, String sourceUrl) {
    }

    public record ScoreBody(Integer year, String province, String subjectType, String batchName, String majorName,
                            Double controlLine, Double maxScore, Double minScore, Integer minRank, Double avgScore,
                            String sourceNote, String sourceUrl) {
    }

    public record NoticeBody(String title, String category, String summary, String content, String publishedAt,
                             String sourceNote, String sourceUrl) {
    }

    public record FaqBody(String category, String question, String answer, Integer sortNo) {
    }

    public record ReplyBody(String replyContent, String status) {
    }

    @GetMapping("/overview")
    public Map<String, Object> overview(@RequestHeader("X-Role") String role, @RequestHeader("X-Tenant-Id") String tenantId) {
        requireAdmin(role);
        return Map.of(
                "majors", count("admission_major", tenantId),
                "plans", count("admission_plan", tenantId),
                "scores", count("admission_score", tenantId),
                "notices", count("admission_notice", tenantId),
                "faqs", count("admission_faq", tenantId),
                "pendingMessages", jdbc.queryForObject(
                        "SELECT COUNT(*) FROM admission_message WHERE tenant_id=? AND status='PENDING'", Integer.class, tenantId)
        );
    }

    @GetMapping("/majors")
    public List<Map<String, Object>> majors(@RequestHeader("X-Role") String role, @RequestHeader("X-Tenant-Id") String tenantId) {
        requireAdmin(role);
        return jdbc.queryForList("SELECT * FROM admission_major WHERE tenant_id=? AND deleted=0 ORDER BY name", tenantId);
    }

    @PostMapping("/majors")
    public Map<String, Object> createMajor(@RequestHeader("X-Role") String role, @RequestHeader("X-Tenant-Id") String tenantId,
                                          @RequestBody MajorBody body) {
        requireAdmin(role);
        String id = UUID.randomUUID().toString();
        jdbc.update(
                "INSERT INTO admission_major(id, tenant_id, name, college, duration, category, intro, subject_requirement, tuition, hot, source_note, source_url) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                id, tenantId, required(body.name(), "专业名称"), body.college(), body.duration(), body.category(), body.intro(),
                body.subjectRequirement(), body.tuition(), Boolean.TRUE.equals(body.hot()) ? 1 : 0, body.sourceNote(), body.sourceUrl());
        return Map.of("id", id);
    }

    @PutMapping("/majors/{id}")
    public Map<String, Object> updateMajor(@PathVariable String id, @RequestHeader("X-Role") String role,
                                          @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody MajorBody body) {
        requireAdmin(role);
        jdbc.update(
                "UPDATE admission_major SET name=?, college=?, duration=?, category=?, intro=?, subject_requirement=?, tuition=?, hot=?, source_note=?, source_url=? WHERE id=? AND tenant_id=? AND deleted=0",
                required(body.name(), "专业名称"), body.college(), body.duration(), body.category(), body.intro(),
                body.subjectRequirement(), body.tuition(), Boolean.TRUE.equals(body.hot()) ? 1 : 0, body.sourceNote(), body.sourceUrl(),
                id, tenantId);
        return Map.of("updated", true);
    }

    @DeleteMapping("/majors/{id}")
    public Map<String, Object> deleteMajor(@PathVariable String id, @RequestHeader("X-Role") String role,
                                          @RequestHeader("X-Tenant-Id") String tenantId) {
        requireAdmin(role);
        jdbc.update("UPDATE admission_major SET deleted=1 WHERE id=? AND tenant_id=?", id, tenantId);
        return Map.of("deleted", true);
    }

    @GetMapping("/plans")
    public List<Map<String, Object>> plans(@RequestHeader("X-Role") String role, @RequestHeader("X-Tenant-Id") String tenantId) {
        requireAdmin(role);
        return jdbc.queryForList("SELECT * FROM admission_plan WHERE tenant_id=? AND deleted=0 ORDER BY year DESC, province, major_name", tenantId);
    }

    @PostMapping("/plans")
    public Map<String, Object> createPlan(@RequestHeader("X-Role") String role, @RequestHeader("X-Tenant-Id") String tenantId,
                                         @RequestBody PlanBody body) {
        requireAdmin(role);
        validate(body);
        String id = UUID.randomUUID().toString();
        jdbc.update(
                "INSERT INTO admission_plan(id, tenant_id, year, province, subject_type, batch_name, major_name, plan_count, duration, tuition, subject_requirement, source_note, source_url) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                id, tenantId, body.year(), required(body.province(), "省份"), required(body.subjectType(), "科类"), body.batchName(),
                required(body.majorName(), "专业"), body.planCount(), body.duration(), body.tuition(), body.subjectRequirement(),
                body.sourceNote(), body.sourceUrl());
        return Map.of("id", id);
    }

    @PutMapping("/plans/{id}")
    public Map<String, Object> updatePlan(@PathVariable String id, @RequestHeader("X-Role") String role,
                                         @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody PlanBody body) {
        requireAdmin(role);
        validate(body);
        jdbc.update(
                "UPDATE admission_plan SET year=?, province=?, subject_type=?, batch_name=?, major_name=?, plan_count=?, duration=?, tuition=?, subject_requirement=?, source_note=?, source_url=? WHERE id=? AND tenant_id=? AND deleted=0",
                body.year(), body.province(), body.subjectType(), body.batchName(), body.majorName(), body.planCount(),
                body.duration(), body.tuition(), body.subjectRequirement(), body.sourceNote(), body.sourceUrl(), id, tenantId);
        return Map.of("updated", true);
    }

    @DeleteMapping("/plans/{id}")
    public Map<String, Object> deletePlan(@PathVariable String id, @RequestHeader("X-Role") String role,
                                         @RequestHeader("X-Tenant-Id") String tenantId) {
        requireAdmin(role);
        jdbc.update("UPDATE admission_plan SET deleted=1 WHERE id=? AND tenant_id=?", id, tenantId);
        return Map.of("deleted", true);
    }

    @GetMapping("/scores")
    public List<Map<String, Object>> scores(@RequestHeader("X-Role") String role, @RequestHeader("X-Tenant-Id") String tenantId) {
        requireAdmin(role);
        return jdbc.queryForList("SELECT * FROM admission_score WHERE tenant_id=? AND deleted=0 ORDER BY year DESC, province, major_name", tenantId);
    }

    @PostMapping("/scores")
    public Map<String, Object> createScore(@RequestHeader("X-Role") String role, @RequestHeader("X-Tenant-Id") String tenantId,
                                          @RequestBody ScoreBody body) {
        requireAdmin(role);
        validate(body);
        String id = UUID.randomUUID().toString();
        jdbc.update(
                "INSERT INTO admission_score(id, tenant_id, year, province, subject_type, batch_name, major_name, control_line, max_score, min_score, min_rank, avg_score, source_note, source_url) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                id, tenantId, body.year(), required(body.province(), "省份"), required(body.subjectType(), "科类"), body.batchName(),
                required(body.majorName(), "专业"), body.controlLine(), body.maxScore(), body.minScore(), body.minRank(), body.avgScore(),
                body.sourceNote(), body.sourceUrl());
        return Map.of("id", id);
    }

    @PutMapping("/scores/{id}")
    public Map<String, Object> updateScore(@PathVariable String id, @RequestHeader("X-Role") String role,
                                          @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody ScoreBody body) {
        requireAdmin(role);
        validate(body);
        jdbc.update(
                "UPDATE admission_score SET year=?, province=?, subject_type=?, batch_name=?, major_name=?, control_line=?, max_score=?, min_score=?, min_rank=?, avg_score=?, source_note=?, source_url=? WHERE id=? AND tenant_id=? AND deleted=0",
                body.year(), body.province(), body.subjectType(), body.batchName(), body.majorName(), body.controlLine(),
                body.maxScore(), body.minScore(), body.minRank(), body.avgScore(), body.sourceNote(), body.sourceUrl(), id, tenantId);
        return Map.of("updated", true);
    }

    @DeleteMapping("/scores/{id}")
    public Map<String, Object> deleteScore(@PathVariable String id, @RequestHeader("X-Role") String role,
                                          @RequestHeader("X-Tenant-Id") String tenantId) {
        requireAdmin(role);
        jdbc.update("UPDATE admission_score SET deleted=1 WHERE id=? AND tenant_id=?", id, tenantId);
        return Map.of("deleted", true);
    }

    @GetMapping("/notices")
    public List<Map<String, Object>> notices(@RequestHeader("X-Role") String role, @RequestHeader("X-Tenant-Id") String tenantId) {
        requireAdmin(role);
        return jdbc.queryForList("SELECT * FROM admission_notice WHERE tenant_id=? AND deleted=0 ORDER BY published_at DESC", tenantId);
    }

    @PostMapping("/notices")
    public Map<String, Object> createNotice(@RequestHeader("X-Role") String role, @RequestHeader("X-Tenant-Id") String tenantId,
                                           @RequestBody NoticeBody body) {
        requireAdmin(role);
        String id = UUID.randomUUID().toString();
        jdbc.update(
                "INSERT INTO admission_notice(id, tenant_id, title, category, summary, content, published_at, source_note, source_url) VALUES (?,?,?,?,?,?,?,?,?)",
                id, tenantId, required(body.title(), "标题"), body.category(), body.summary(), body.content(), parseDate(body.publishedAt()),
                body.sourceNote(), body.sourceUrl());
        return Map.of("id", id);
    }

    @PutMapping("/notices/{id}")
    public Map<String, Object> updateNotice(@PathVariable String id, @RequestHeader("X-Role") String role,
                                           @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody NoticeBody body) {
        requireAdmin(role);
        jdbc.update(
                "UPDATE admission_notice SET title=?, category=?, summary=?, content=?, published_at=?, source_note=?, source_url=? WHERE id=? AND tenant_id=? AND deleted=0",
                required(body.title(), "标题"), body.category(), body.summary(), body.content(), parseDate(body.publishedAt()),
                body.sourceNote(), body.sourceUrl(), id, tenantId);
        return Map.of("updated", true);
    }

    @DeleteMapping("/notices/{id}")
    public Map<String, Object> deleteNotice(@PathVariable String id, @RequestHeader("X-Role") String role,
                                           @RequestHeader("X-Tenant-Id") String tenantId) {
        requireAdmin(role);
        jdbc.update("UPDATE admission_notice SET deleted=1 WHERE id=? AND tenant_id=?", id, tenantId);
        return Map.of("deleted", true);
    }

    @GetMapping("/faqs")
    public List<Map<String, Object>> faqs(@RequestHeader("X-Role") String role, @RequestHeader("X-Tenant-Id") String tenantId) {
        requireAdmin(role);
        return jdbc.queryForList("SELECT * FROM admission_faq WHERE tenant_id=? AND deleted=0 ORDER BY sort_no", tenantId);
    }

    @PostMapping("/faqs")
    public Map<String, Object> createFaq(@RequestHeader("X-Role") String role, @RequestHeader("X-Tenant-Id") String tenantId,
                                        @RequestBody FaqBody body) {
        requireAdmin(role);
        String id = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO admission_faq(id, tenant_id, category, question, answer, sort_no) VALUES (?,?,?,?,?,?)",
                id, tenantId, body.category(), required(body.question(), "问题"), required(body.answer(), "回答"),
                body.sortNo() == null ? 0 : body.sortNo());
        return Map.of("id", id);
    }

    @PutMapping("/faqs/{id}")
    public Map<String, Object> updateFaq(@PathVariable String id, @RequestHeader("X-Role") String role,
                                        @RequestHeader("X-Tenant-Id") String tenantId, @RequestBody FaqBody body) {
        requireAdmin(role);
        jdbc.update("UPDATE admission_faq SET category=?, question=?, answer=?, sort_no=? WHERE id=? AND tenant_id=? AND deleted=0",
                body.category(), required(body.question(), "问题"), required(body.answer(), "回答"), body.sortNo() == null ? 0 : body.sortNo(), id, tenantId);
        return Map.of("updated", true);
    }

    @DeleteMapping("/faqs/{id}")
    public Map<String, Object> deleteFaq(@PathVariable String id, @RequestHeader("X-Role") String role,
                                        @RequestHeader("X-Tenant-Id") String tenantId) {
        requireAdmin(role);
        jdbc.update("UPDATE admission_faq SET deleted=1 WHERE id=? AND tenant_id=?", id, tenantId);
        return Map.of("deleted", true);
    }

    @GetMapping("/messages")
    public List<Map<String, Object>> messages(@RequestHeader("X-Role") String role, @RequestHeader("X-Tenant-Id") String tenantId) {
        requireAdmin(role);
        return jdbc.queryForList("SELECT * FROM admission_message WHERE tenant_id=? ORDER BY created_at DESC", tenantId);
    }

    @PostMapping("/messages/{id}/reply")
    public Map<String, Object> reply(@PathVariable String id, @RequestHeader("X-Role") String role,
                                     @RequestHeader("X-Tenant-Id") String tenantId, @RequestHeader("X-User-Id") String userId,
                                     @RequestBody ReplyBody body) {
        requireAdmin(role);
        jdbc.update(
                "UPDATE admission_message SET reply_content=?, status=?, replied_by=?, replied_at=CURRENT_TIMESTAMP WHERE id=? AND tenant_id=?",
                required(body.replyContent(), "回复内容"),
                body.status() == null || body.status().isBlank() ? "REPLIED" : body.status(),
                userId, id, tenantId);
        return Map.of("replied", true);
    }

    @GetMapping("/sessions")
    public List<Map<String, Object>> sessions(@RequestHeader("X-Role") String role, @RequestHeader("X-Tenant-Id") String tenantId) {
        requireAdmin(role);
        return jdbc.queryForList(
                "SELECT id, user_id, kb_id, title, created_at FROM chat_session WHERE tenant_id=? ORDER BY created_at DESC LIMIT 100",
                tenantId);
    }

    private int count(String table, String tenantId) {
        Integer value = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE tenant_id=? AND deleted=0", Integer.class, tenantId);
        return value == null ? 0 : value;
    }

    private void requireAdmin(String role) {
        if (!"ADMIN".equalsIgnoreCase(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "需要管理员权限");
        }
    }

    private void validate(PlanBody body) {
        required(body.province(), "省份");
        required(body.subjectType(), "科类");
        required(body.majorName(), "专业");
        if (body.year() == null || body.year() < 1900 || body.year() > 2100)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "年份无效");
        if (body.planCount() == null || body.planCount() < 0)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "计划人数不能留空或小于零");
    }

    private void validate(ScoreBody body) {
        required(body.province(), "省份");
        required(body.subjectType(), "科类");
        required(body.majorName(), "专业");
        if (body.year() == null || body.year() < 1900 || body.year() > 2100)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "年份无效");
        if ((body.minRank() != null && body.minRank() < 1)
                || (body.minScore() != null && body.minScore() < 0)
                || (body.minScore() != null && body.maxScore() != null && body.minScore() > body.maxScore()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请核对分数和位次");
    }

    private String required(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, label + "不能为空");
        }
        return value.trim();
    }

    private Date parseDate(String value) {
        if (value == null || value.isBlank()) {
            return Date.valueOf(LocalDate.now());
        }
        try {
            return Date.valueOf(LocalDate.parse(value.trim()));
        } catch (java.time.format.DateTimeParseException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "发布日期应为有效的年-月-日");
        }
    }
}
