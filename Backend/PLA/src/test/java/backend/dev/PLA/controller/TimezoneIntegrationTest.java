package backend.dev.PLA.controller;

import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import backend.dev.PLA.entities.user.User;
import backend.dev.PLA.security.CustomUserDetail;
import backend.dev.PLA.support.TestClocks;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/**
 * "Hôm nay" phải tính theo giờ Việt Nam, không theo múi giờ máy chủ. Clock cố định lúc 06:30 sáng 27/11 giờ VN (UTC
 * vẫn là 26/11): nếu code còn dùng ngày UTC thì thẻ / topic đến hạn 27/11 sẽ không hiện và last_review lưu thành 26/11.
 *
 * <p>Tách class riêng vì ghi đè Clock tạo một Spring context khác, không ảnh hưởng các integration test còn lại.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
// Import tường minh: test nằm trong @Nested nên Spring không tự quét @TestConfiguration lồng ở class ngoài
@Import(TimezoneIntegrationTest.FixedClockConfig.class)
class TimezoneIntegrationTest {

    static final LocalDate VN_TODAY = TestClocks.VN_TODAY;

    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock vnMorningClock() {
            return TestClocks.VN_MORNING;
        }
    }

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    final JsonMapper objectMapper = new JsonMapper();

    long userA;
    long readingId;

    @BeforeEach
    void resetData() {
        jdbc.execute("TRUNCATE users, topic_groups, flashcard RESTART IDENTITY CASCADE");
        userA = jdbc.queryForObject(
                "INSERT INTO users (username, password) VALUES ('userA', 'x') RETURNING id", Long.class);
        readingId = jdbc.queryForObject("SELECT id FROM skills WHERE code = 'READING'", Long.class);
    }

    @Nested
    class MuiGioVietNam {

        @Test
        void dueFlashCards_includeCardDueOnVietnamToday() throws Exception {
            long deck = insertDeck();
            long dueToday = insertCard("today");
            long tomorrow = insertCard("tomorrow");
            insertReviewedDetail(deck, dueToday, VN_TODAY);
            insertReviewedDetail(deck, tomorrow, VN_TODAY.plusDays(1));

            mockMvc.perform(get("/api/v1/flashcards/due").with(asUserA()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(1))
                    .andExpect(jsonPath("$.data.content[*].flashCardId").value(contains((int) dueToday)))
                    .andExpect(jsonPath("$.data.content[0].overdueDays").value(0));
        }

        @Test
        void reviewFlashCard_storesVietnamDateAsLastReview() throws Exception {
            long deck = insertDeck();
            long card = insertCard("apple");
            insertReviewedDetail(deck, card, VN_TODAY.minusDays(1));

            mockMvc.perform(json(
                                    post("/api/v1/flashcards/review"),
                                    Map.of("deckId", deck, "flashCardId", card, "rating", 3))
                            .with(asUserA()))
                    .andExpect(status().isOk());

            Map<String, Object> row = jdbc.queryForMap(
                    "SELECT last_review, next_review FROM flashcard_detail WHERE deck_id = ? AND flashcard_id = ?",
                    deck,
                    card);
            assertEquals(VN_TODAY, ((Date) row.get("last_review")).toLocalDate());
            // next_review tính từ ngày VN chứ không từ ngày UTC
            assertEquals(true, ((Date) row.get("next_review")).toLocalDate().isAfter(VN_TODAY));
        }

        @Test
        void deckStats_dueTodayCountsVietnamToday() throws Exception {
            long deck = insertDeck();
            insertReviewedDetail(deck, insertCard("today"), VN_TODAY);
            insertReviewedDetail(deck, insertCard("tomorrow"), VN_TODAY.plusDays(1));

            mockMvc.perform(get("/api/v1/decks/{id}", deck).with(asUserA()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.stats.totalCards").value(2))
                    .andExpect(jsonPath("$.data.stats.dueToday").value(1));
        }

        @Test
        void dueTopicProgress_includesTopicDueOnVietnamToday() throws Exception {
            long dueTopic = insertTopic("due-today");
            long tomorrowTopic = insertTopic("due-tomorrow");
            insertProgress(dueTopic, VN_TODAY);
            insertProgress(tomorrowTopic, VN_TODAY.plusDays(1));

            mockMvc.perform(get("/api/v1/progress/due").with(asUserA()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(1))
                    .andExpect(jsonPath("$.data.content[*].topic.id").value(contains((int) dueTopic)))
                    .andExpect(jsonPath("$.data.content[0].overdueDays").value(0));
        }

        @Test
        void submitTopicQuiz_storesVietnamDateAsLastReview() throws Exception {
            long topic = insertTopic("daily-routines");
            long quiz = jdbc.queryForObject(
                    "INSERT INTO quizzes (created_by, skill_id, topic_id, difficulty, title, status) "
                            + "VALUES (?, ?, ?, 2, 'Topic quiz', 'READY') RETURNING id",
                    Long.class,
                    userA,
                    readingId,
                    topic);
            long question = jdbc.queryForObject(
                    "INSERT INTO questions (quiz_id, position, type, content, correct_text) "
                            + "VALUES (?, 1, 'FILL_BLANK', 'He ___ to school.', 'goes') RETURNING id",
                    Long.class,
                    quiz);
            Map<String, Object> answer = new HashMap<>();
            answer.put("questionId", question);
            answer.put("answerText", "goes");
            Map<String, Object> body = new HashMap<>();
            body.put("answers", new ArrayList<>(List.of(answer)));

            String started = mockMvc.perform(
                            post("/api/v1/quizzes/{id}/attempts", quiz).with(asUserA()))
                    .andExpect(status().isCreated())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            long attemptId = objectMapper.readTree(started).at("/data/id").asLong();
            mockMvc.perform(json(post("/api/v1/quizzes/attempts/{attemptId}/submit", attemptId), body)
                            .with(asUserA()))
                    .andExpect(status().isOk());

            Date lastReview = jdbc.queryForObject(
                    "SELECT last_review FROM user_topic_progress WHERE user_id = ? AND skill_id = ? AND topic_id = ?",
                    Date.class,
                    userA,
                    readingId,
                    topic);
            assertEquals(VN_TODAY, lastReview.toLocalDate());
        }
    }

    // ===================== Helpers =====================

    MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, Object body) throws Exception {
        return builder.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
    }

    RequestPostProcessor asUserA() {
        return user(new CustomUserDetail(
                User.builder().id(userA).username("userA").password("x").build()));
    }

    long insertDeck() {
        return jdbc.queryForObject(
                "INSERT INTO flashcard_decks (user_id, name) VALUES (?, 'deck') RETURNING id", Long.class, userA);
    }

    long insertCard(String front) {
        return jdbc.queryForObject(
                "INSERT INTO flashcard (created_by, front_content, back_content) VALUES (?, ?, 'back') RETURNING id",
                Long.class,
                userA,
                front);
    }

    void insertReviewedDetail(long deckId, long cardId, LocalDate nextReview) {
        jdbc.update(
                "INSERT INTO flashcard_detail (deck_id, flashcard_id, stability, difficulty, fsrs_state, last_review, "
                        + "next_review) VALUES (?, ?, 5.0, 5.0, 'REVIEW', ?, ?)",
                deckId,
                cardId,
                Date.valueOf(nextReview.minusDays(5)),
                Date.valueOf(nextReview));
    }

    long insertTopic(String slug) {
        long group = jdbc.queryForObject(
                "INSERT INTO topic_groups (type, name) VALUES ('SITUATION', ?) RETURNING id", Long.class, slug);
        long topic = jdbc.queryForObject(
                "INSERT INTO topics (group_id, slug, name_vi) VALUES (?, ?, ?) RETURNING id",
                Long.class,
                group,
                slug,
                slug);
        jdbc.update("INSERT INTO skill_topics (skill_id, topic_id) VALUES (?, ?)", readingId, topic);
        return topic;
    }

    void insertProgress(long topicId, LocalDate nextReview) {
        jdbc.update(
                "INSERT INTO user_topic_progress (user_id, skill_id, topic_id, attempts_count, questions_answered, "
                        + "questions_correct, mastery, stability, difficulty, fsrs_state, last_review, next_review) "
                        + "VALUES (?, ?, ?, 1, 10, 5, 50.00, 5.0, 5.0, 'REVIEW', ?, ?)",
                userA,
                readingId,
                topicId,
                Date.valueOf(nextReview.minusDays(5)),
                Date.valueOf(nextReview));
    }
}
