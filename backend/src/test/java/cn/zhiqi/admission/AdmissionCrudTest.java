package cn.zhiqi.admission;

import cn.zhiqi.admission.AdmissionAdminController.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.web.server.ResponseStatusException;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class AdmissionCrudTest {
    private static final String ROLE = "ADMIN", TENANT = "tenant-a";
    private AdmissionAdminController admin;

    @BeforeEach
    void init() throws Exception {
        var ds = new DriverManagerDataSource("jdbc:h2:mem:" + UUID.randomUUID()
                + ";MODE=MySQL;NON_KEYWORDS=YEAR;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        var jdbc = new JdbcTemplate(ds);
        var schema = new ClassPathResource("schema.sql").getContentAsString(StandardCharsets.UTF_8);
        for (String sql : schema.split(";")) {
            if (sql.contains("CREATE TABLE IF NOT EXISTS admission_")) jdbc.execute(sql);
        }
        admin = new AdmissionAdminController(jdbc);
    }

    @Test
    void majorEditKeepsCollegeAndRecommendation() {
        var m = new MajorBody("计算机", "工程学院", "四年", "工学", "", "", 5000, false, "", "");
        var id = admin.createMajor(ROLE, TENANT, m).get("id").toString();
        admin.updateMajor(id, ROLE, TENANT, new MajorBody("计算机科学", m.college(), m.duration(),
                m.category(), "", "", 5000, true, "", ""));
        var row = admin.majors(ROLE,TENANT).get(0);
        assertEquals("工程学院",row.get("college"));
        assertEquals(1, ((Number)row.get("hot")).intValue());
        assertTrue(admin.majors(ROLE,"tenant-b").isEmpty());
        admin.deleteMajor(id,ROLE,TENANT);
        assertTrue(admin.majors(ROLE,TENANT).isEmpty());
    }

    private PlanBody plan(int count) {
        return new PlanBody(2026,"重庆","物理类","本科","计算机",count,"四年",5000,"","","");
    }

    @Test
    void planValidationAndEdit() {
        var id = admin.createPlan(ROLE,TENANT,plan(20)).get("id").toString();
        assertThrows(ResponseStatusException.class, () -> admin.updatePlan(id,ROLE,TENANT,plan(-1)));
        admin.updatePlan(id,ROLE,TENANT,plan(21));
        var row = admin.plans(ROLE,TENANT).get(0);
        assertEquals("四年",row.get("duration"));
        assertEquals(21,row.get("plan_count"));
        admin.deletePlan(id,ROLE,TENANT);
        assertTrue(admin.plans(ROLE,TENANT).isEmpty());
    }

    private ScoreBody score(double min) {
        return new ScoreBody(2025,"重庆","物理类","本科","计算机",410d,490d,min,90000,460d,"","");
    }

    @Test
    void scoreValidationAndEdit() {
        var id = admin.createScore(ROLE,TENANT,score(440)).get("id").toString();
        assertThrows(ResponseStatusException.class, () -> admin.updateScore(id,ROLE,TENANT,score(510)));
        admin.updateScore(id,ROLE,TENANT,score(445));
        var row = admin.scores(ROLE,TENANT).get(0);
        assertEquals(410,((Number)row.get("control_line")).intValue());
        assertEquals(445,((Number)row.get("min_score")).intValue());
        admin.deleteScore(id,ROLE,TENANT);
        assertTrue(admin.scores(ROLE,TENANT).isEmpty());
    }

    @Test
    void noticesAndDates() {
        var n = new NoticeBody("公告","分类","","正文","2026-01-01","","");
        var id = admin.createNotice(ROLE,TENANT,n).get("id").toString();
        assertThrows(ResponseStatusException.class, () -> admin.updateNotice(id,ROLE,TENANT,
                new NoticeBody("公告","分类","","正文","2026-02-30","","")));
        admin.updateNotice(id,ROLE,TENANT,new NoticeBody("更新公告","分类","","正文","2026-01-02","",""));
        assertEquals("更新公告",admin.notices(ROLE,TENANT).get(0).get("title"));
        admin.deleteNotice(id,ROLE,TENANT);
        assertTrue(admin.notices(ROLE,TENANT).isEmpty());
    }

    @Test
    void faqAndRoles() {
        var faq = new FaqBody("报考","如何查询？","查看计划",0);
        assertThrows(ResponseStatusException.class, () -> admin.createFaq("GUEST",TENANT,faq));
        var id = admin.createFaq(ROLE,TENANT,faq).get("id").toString();
        admin.updateFaq(id,ROLE,TENANT,new FaqBody("报考","如何查询？","按省份查询",1));
        assertEquals("按省份查询",admin.faqs(ROLE,TENANT).get(0).get("answer"));
        admin.deleteFaq(id,ROLE,TENANT);
        assertTrue(admin.faqs(ROLE,TENANT).isEmpty());
    }
}
