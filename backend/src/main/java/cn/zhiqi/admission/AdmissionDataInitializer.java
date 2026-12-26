package cn.zhiqi.admission;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
@Order(20)
public class AdmissionDataInitializer implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(AdmissionDataInitializer.class);
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper = new ObjectMapper();

    public AdmissionDataInitializer(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        ensureDocumentCategoryColumn();
        boolean initialMajors = count("admission_major") == 0;
        if (initialMajors) {
            seedMajors();
        }
        if (count("admission_plan") == 0) {
            seedPlans();
        }
        if (count("admission_score") == 0) {
            seedScores();
        }
        if (initialMajors) markHotMajors();
        seedProfile();
        seedNotices();
        seedFaqs();
        ensureAdmissionKb();
        log.info("招生业务数据已就绪");
    }

    private void seedMajors() throws Exception {
        List<Map<String, Object>> rows = readList("demo/majors.json");
        Map<String, Integer> planTotals = new HashMap<>();
        for (Map<String, Object> plan : readList("demo/plans.json")) {
            String name = String.valueOf(plan.get("majorName"));
            int count = plan.get("planCount") instanceof Number n ? n.intValue() : 0;
            planTotals.merge(name, count, Integer::sum);
        }
        for (Map<String, Object> row : rows) {
            String name = String.valueOf(row.get("name"));
            String intro = "该专业学制" + text(row.get("duration")) + "。公开招生记录中的学费为 "
                    + text(row.get("tuition")) + " 元/年，选考要求为" + text(row.get("subjectRequirement")) + "。";
            jdbc.update(
                    "INSERT INTO admission_major(id, tenant_id, name, duration, category, intro, subject_requirement, tuition, hot, source_note, source_url) VALUES (?,?,?,?,?,?,?,?,?,?,?)",
                    UUID.randomUUID().toString(), AdmissionSupport.TENANT_ID, name, row.get("duration"), row.get("category"),
                    intro, row.get("subjectRequirement"), row.get("tuition"), 0, row.get("sourceNote"), row.get("sourceUrl"));
        }
    }

    private void seedPlans() throws Exception {
        for (Map<String, Object> row : readList("demo/plans.json")) {
            jdbc.update(
                    "INSERT INTO admission_plan(id, tenant_id, year, province, subject_type, batch_name, major_name, plan_count, duration, tuition, subject_requirement, source_note, source_url) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    UUID.randomUUID().toString(), AdmissionSupport.TENANT_ID, row.get("year"), row.get("province"),
                    row.get("subjectType"), row.get("batch"), row.get("majorName"), row.get("planCount"), row.get("duration"),
                    row.get("tuition"), row.get("subjectRequirement"), row.get("sourceNote"), row.get("sourceUrl"));
        }
    }

    private void seedScores() throws Exception {
        for (Map<String, Object> row : readList("demo/scores.json")) {
            jdbc.update(
                    "INSERT INTO admission_score(id, tenant_id, year, province, subject_type, batch_name, major_name, control_line, max_score, min_score, min_rank, avg_score, source_note, source_url) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    UUID.randomUUID().toString(), AdmissionSupport.TENANT_ID, row.get("year"), row.get("province"),
                    row.get("subjectType"), row.get("batch"), row.get("majorName"), row.get("controlLine"), row.get("maxScore"),
                    row.get("minScore"), row.get("minRank"), row.get("avgScore"), row.get("sourceNote"), row.get("sourceUrl"));
        }
    }

    private void markHotMajors() {
        List<Map<String, Object>> tops = jdbc.queryForList(
                "SELECT major_name, SUM(plan_count) AS total FROM admission_plan WHERE tenant_id=? AND deleted=0 AND year=(SELECT MAX(year) FROM admission_plan WHERE tenant_id=? AND deleted=0) GROUP BY major_name ORDER BY total DESC LIMIT 8",
                AdmissionSupport.TENANT_ID, AdmissionSupport.TENANT_ID);
        jdbc.update("UPDATE admission_major SET hot=0 WHERE tenant_id=?", AdmissionSupport.TENANT_ID);
        for (Map<String, Object> row : tops) {
            jdbc.update("UPDATE admission_major SET hot=1 WHERE tenant_id=? AND name=?", AdmissionSupport.TENANT_ID, row.get("major_name"));
        }
    }

    private void seedProfile() {
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM admission_profile WHERE tenant_id=?", Integer.class, AdmissionSupport.TENANT_ID);
        if (exists != null && exists > 0) {
            return;
        }
        jdbc.update(
                "INSERT INTO admission_profile(id, tenant_id, platform_name, overview, highlights, contact_hint, source_note, source_url) VALUES (?,?,?,?,?,?,?,?)",
                "profile-main",
                AdmissionSupport.TENANT_ID,
                "高校招生咨询平台",
                "面向考生和家长的高校招生咨询平台。可浏览招生专业、按条件查询招生计划和历年分数，阅读招生公告与常见问题，并通过智能咨询或留言获得答复。计划人数和分数线以已入库的公开招生记录为准，填报志愿时请同时核对省级招生主管部门公布信息。",
                "专业介绍\n招生计划查询\n历年分数查询\n智能咨询与引用溯源\n留言咨询",
                "资料未覆盖的问题，请通过留言咨询提交，管理员回复后可在留言页查看。",
                "公开招生计划与历年分数查询结果",
                "https://www.cqytu.com/jihua.php"
        );
    }

    private void seedNotices() {
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM admission_notice WHERE tenant_id=?", Integer.class, AdmissionSupport.TENANT_ID);
        if (exists != null && exists > 0) {
            return;
        }
        insertNotice("招生计划查询已开放", "招生计划",
                "可按年份、省份、科类筛选分专业计划人数、学费和选考要求。",
                "平台已收录公开招生计划记录。请在招生计划页选择年份、省份和科类查看对应专业计划人数。最终计划以省级招生主管部门公布信息为准。",
                LocalDate.of(2026, 6, 10), "https://www.cqytu.com/jihua.php");
        insertNotice("历年分数查询说明", "分数线",
                "可按年份、省份、科类和专业查询最低分、位次、最高分和平均分。",
                "平台已收录公开历年分数记录。不同批次和科类的分数口径可能不同，查询后请结合当年招生政策理解。",
                LocalDate.of(2026, 6, 9), "https://www.cqytu.com/chaxun.php");
        insertNotice("智能咨询与留言安排", "咨询服务",
                "智能咨询依据已入库资料回答，资料不足时请留言。",
                "智能咨询会检索招生资料库，并在回答下方给出引用。问到计划人数或分数线时，系统会查询结构化数据表。若资料未收录，请通过留言咨询提交问题。",
                LocalDate.of(2026, 6, 8), null);
        insertNotice("报考信息核对提示", "报考须知",
                "学费、选考要求和录取规则请以当年公开文件为准。",
                "专业介绍页展示学制、学费和选考要求。不同省份、科类的要求可能不同，请同时查看招生计划页中的对应记录。",
                LocalDate.of(2026, 6, 7), "https://www.cqytu.com/jihua.php");
    }

    private void insertNotice(String title, String category, String summary, String content, LocalDate date, String url) {
        jdbc.update(
                "INSERT INTO admission_notice(id, tenant_id, title, category, summary, content, published_at, source_note, source_url) VALUES (?,?,?,?,?,?,?,?,?)",
                UUID.randomUUID().toString(), AdmissionSupport.TENANT_ID, title, category, summary, content, Date.valueOf(date),
                url == null ? "平台招生服务说明" : "公开招生信息", url);
    }

    private void seedFaqs() {
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM admission_faq WHERE tenant_id=?", Integer.class, AdmissionSupport.TENANT_ID);
        if (exists != null && exists > 0) {
            return;
        }
        insertFaq("计划查询", "如何查询招生计划？", "进入招生计划页，按年份、省份、科类筛选。列表展示专业、计划人数、学费和选考要求。", 1);
        insertFaq("分数查询", "如何查询历年分数线？", "进入历年分数页，按年份、省份、科类、专业筛选，可查看最低分、最低位次、最高分和平均分。", 2);
        insertFaq("智能咨询", "智能咨询的回答依据是什么？", "系统检索已入库招生资料，并在回答下方展示引用。问到计划人数或分数线时，会同时查询结构化数据表中的准确数字。", 3);
        insertFaq("智能咨询", "资料里没有答案怎么办？", "如果当前资料库未收录相关内容，系统会说明未收录，并引导前往留言咨询。管理员回复后可在留言页查看。", 4);
        insertFaq("报考须知", "学费和选考要求以哪里为准？", "以当年公开招生计划和省级招生主管部门公布信息为准。平台展示已入库的公开记录。", 5);
        insertFaq("留言咨询", "如何查看留言回复？", "提交留言后，可在留言咨询页查看处理状态。登录后提交的留言会关联到当前账号。", 6);
    }

    private void insertFaq(String category, String question, String answer, int sort) {
        jdbc.update("INSERT INTO admission_faq(id, tenant_id, category, question, answer, sort_no) VALUES (?,?,?,?,?,?)",
                UUID.randomUUID().toString(), AdmissionSupport.TENANT_ID, category, question, answer, sort);
    }

    private void ensureAdmissionKb() {
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM kb_info WHERE id=?", Integer.class, AdmissionSupport.KB_ID);
        if (exists != null && exists == 0) {
            jdbc.update("INSERT INTO kb_info(id, tenant_id, name, description, created_by) VALUES (?,?,?,?,?)",
                    AdmissionSupport.KB_ID, AdmissionSupport.TENANT_ID, "招生资料库", "招生章程、专业、计划、分数与常见问题", "system");
        }
        grantAcl("u-a-admin", "WRITE");
        grantAcl("u-a-student", "READ");
    }

    private void grantAcl(String userId, String perm) {
        Integer acl = jdbc.queryForObject("SELECT COUNT(*) FROM kb_acl WHERE kb_id=? AND user_id=?", Integer.class,
                AdmissionSupport.KB_ID, userId);
        if (acl != null && acl == 0) {
            jdbc.update("INSERT INTO kb_acl(kb_id, user_id, perm) VALUES (?,?,?)", AdmissionSupport.KB_ID, userId, perm);
        }
    }

    private void ensureDocumentCategoryColumn() {
        try {
            jdbc.execute("ALTER TABLE kb_document ADD COLUMN category VARCHAR(64) NULL");
        } catch (Exception ignored) {
            // 列已存在时忽略
        }
    }

    private int count(String table) {
        Integer value = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE tenant_id=?", Integer.class, AdmissionSupport.TENANT_ID);
        return value == null ? 0 : value;
    }

    private List<Map<String, Object>> readList(String path) throws Exception {
        try (InputStream in = new ClassPathResource(path).getInputStream()) {
            return mapper.readValue(in, new TypeReference<>() {
            });
        }
    }

    private String text(Object value) {
        return value == null ? "未收录" : String.valueOf(value);
    }
}
