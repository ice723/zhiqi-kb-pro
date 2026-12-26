package cn.zhiqi.admission;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.assertTrue;

class StructuredFactServiceTest {
    private StructuredFactService service;

    @BeforeEach
    void setUp() {
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("org.h2.Driver");
        ds.setUrl("jdbc:h2:mem:facts;MODE=MySQL;NON_KEYWORDS=YEAR;DB_CLOSE_DELAY=-1");
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        jdbc.execute("DROP TABLE IF EXISTS admission_score");
        jdbc.execute("DROP TABLE IF EXISTS admission_plan");
        jdbc.execute("DROP TABLE IF EXISTS admission_major");
        jdbc.execute("CREATE TABLE admission_major (id VARCHAR(64), tenant_id VARCHAR(64), name VARCHAR(128), deleted TINYINT)");
        jdbc.execute("CREATE TABLE admission_plan (id VARCHAR(64), tenant_id VARCHAR(64), year INT, province VARCHAR(32), subject_type VARCHAR(32), batch_name VARCHAR(64), major_name VARCHAR(128), plan_count INT, tuition INT, subject_requirement VARCHAR(255), deleted TINYINT)");
        jdbc.execute("CREATE TABLE admission_score (id VARCHAR(64), tenant_id VARCHAR(64), year INT, province VARCHAR(32), subject_type VARCHAR(32), batch_name VARCHAR(64), major_name VARCHAR(128), control_line DECIMAL(8,2), max_score DECIMAL(8,2), min_score DECIMAL(8,2), min_rank INT, avg_score DECIMAL(8,2), deleted TINYINT)");
        jdbc.update("INSERT INTO admission_major(id, tenant_id, name, deleted) VALUES ('m1','tenant-a','计算机科学与技术',0)");
        jdbc.update("INSERT INTO admission_plan(id, tenant_id, year, province, subject_type, batch_name, major_name, plan_count, tuition, subject_requirement, deleted) VALUES ('p1','tenant-a',2026,'重庆','物理类','本科批','计算机科学与技术',425,16000,'物理,化学',0)");
        jdbc.update("INSERT INTO admission_score(id, tenant_id, year, province, subject_type, batch_name, major_name, control_line, max_score, min_score, min_rank, avg_score, deleted) VALUES ('s1','tenant-a',2025,'重庆','物理类','本科(物理)','计算机科学与技术',425,492,454,89161,464,0)");
        service = new StructuredFactService(jdbc);
    }

    @Test
    void looksUpPlanCountFromStructuredTable() {
        String facts = service.lookup("tenant-a", "2026年重庆物理类计算机科学与技术计划人数是多少");
        assertTrue(facts.contains("425"));
        assertTrue(facts.contains("计算机科学与技术"));
    }

    @Test
    void looksUpScoreFromStructuredTable() {
        String facts = service.lookup("tenant-a", "2025年重庆物理类计算机科学与技术最低分");
        assertTrue(facts.contains("454"));
    }

    @Test
    void unavailableProvinceMustNotReturnOtherProvince() {
        assertTrue(service.lookup("tenant-a","2026年北京物理类计算机科学与技术计划人数是多少").contains("没有收录"));
    }

    @Test
    void followupOnlyChangesTheYear() {
        var history = java.util.List.of(java.util.Map.<String,Object>of("role","user",
                "text","2025年重庆物理类计算机科学与技术计划人数是多少"));
        var query = service.resolveYearFollowup("那2026年呢？",history);
        assertTrue(service.lookup("tenant-a",query).contains("425"));
        assertTrue(service.resolveYearFollowup("2026年学费呢？",history).equals("2026年学费呢？"));
    }
}
