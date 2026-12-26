package backend.dev.PLA.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Kiểm tra dữ liệu topic tình huống do migration V13 (READING, LISTENING) và V18 (WRITING) seed (DB mới, chỉ có dữ liệu Flyway). */
@SpringBootTest
@Testcontainers
class SituationTopicSeedIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    JdbcTemplate jdbc;

    private List<String> slugsOfSkill(String skillCode) {
        return jdbc.queryForList("""
                SELECT tp.slug FROM skill_topics st
                JOIN skills s ON s.id = st.skill_id
                JOIN topics tp ON tp.id = st.topic_id
                WHERE s.code = ?""", String.class, skillCode);
    }

    @Test
    void readingAndListening_haveSituationTopics() {
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM topic_groups WHERE type = 'SITUATION'", Integer.class))
                .isEqualTo(8);
        assertThat(jdbc.queryForObject("""
                        SELECT COUNT(*) FROM topics tp JOIN topic_groups tg ON tg.id = tp.group_id
                        WHERE tg.type = 'SITUATION'""", Integer.class)).isEqualTo(46);

        List<String> reading = slugsOfSkill("READING");
        List<String> listening = slugsOfSkill("LISTENING");
        assertThat(reading).hasSize(36).contains("daily-routine", "business-emails", "news-current-events");
        assertThat(listening).hasSize(35).contains("daily-routine", "asking-directions", "travel-announcements");
        // Chủ đề chỉ hợp với văn viết / chỉ hợp với nghe được gắn đúng một skill
        assertThat(reading).doesNotContain("asking-directions", "travel-announcements");
        assertThat(listening).doesNotContain("business-emails", "science-innovation", "news-current-events");
    }

    @Test
    void writing_hasEssayTopicsAndFormats() {
        // 46 chủ đề tình huống trừ 5 chủ đề chỉ hợp với nghe / nói
        assertThat(slugsOfSkill("WRITING"))
                .hasSize(41)
                .contains("education-system", "ageing-population", "business-emails")
                .doesNotContain("asking-directions", "travel-announcements", "restaurant-ordering");
        // Nhóm nghị luận mới chỉ gắn với WRITING
        assertThat(slugsOfSkill("READING")).doesNotContain("education-system");
        assertThat(jdbc.queryForObject("""
                        SELECT COUNT(*) FROM quiz_formats f JOIN skills s ON s.id = f.skill_id
                        WHERE s.code = 'WRITING'""", Integer.class)).isEqualTo(6);
    }

    @Test
    void situationTopics_areNotLinkedToGrammar_andGrammarTopicsStayOnGrammar() {
        Integer crossLinked = jdbc.queryForObject("""
                SELECT COUNT(*) FROM skill_topics st
                JOIN skills s ON s.id = st.skill_id
                JOIN topics tp ON tp.id = st.topic_id
                JOIN topic_groups tg ON tg.id = tp.group_id
                WHERE (tg.type = 'SITUATION' AND s.code = 'GRAMMAR')
                   OR (tg.type = 'GRAMMAR' AND s.code <> 'GRAMMAR')""", Integer.class);
        assertThat(crossLinked).isZero();
    }

    @Test
    void seededTopics_haveEnglishNameAndCefrLevel() {
        Integer incomplete = jdbc.queryForObject("""
                SELECT COUNT(*) FROM topics tp JOIN topic_groups tg ON tg.id = tp.group_id
                WHERE tg.type = 'SITUATION' AND (tp.name_en IS NULL OR tp.cefr_level IS NULL OR NOT tp.is_active)""", Integer.class);
        assertThat(incomplete).isZero();
    }
}
