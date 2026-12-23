package backend.dev.PLA.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import backend.dev.PLA.entities.user.User;
import backend.dev.PLA.enums.Role;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.security.CustomUserDetail;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/**
 * Quiz hệ thống (created_by = null) là quiz dùng chung: user nào cũng xem và làm bài được, chỉ ADMIN được sửa / xoá.
 * Quiz của user vẫn chỉ người tạo truy cập được.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class SystemQuizIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    final JsonMapper objectMapper = new JsonMapper();

    long userA;
    long userB;
    long admin;
    long readingId;
    long systemQuiz;
    long systemQuestion;
    long quizOfA;

    @BeforeEach
    void resetData() {
        jdbc.execute("TRUNCATE users, topic_groups, flashcard RESTART IDENTITY CASCADE");
        userA = insertUser("userA", "USER");
        userB = insertUser("userB", "USER");
        admin = insertUser("admin", "ADMIN");
        readingId = jdbc.queryForObject("SELECT id FROM skills WHERE code = 'READING'", Long.class);

        systemQuiz = insertQuiz(null, "System quiz");
        systemQuestion = insertFillBlank(systemQuiz);
        quizOfA = insertQuiz(userA, "Quiz of A");
        insertFillBlank(quizOfA);
    }

    @Nested
    class AnyUser {
        @Test
        void listSystemQuizzes_onlySystem_andMyListExcludesSystem() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes/system").with(as(userB, Role.USER)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(1))
                    .andExpect(jsonPath("$.data.content[*].id").value(contains((int) systemQuiz)))
                    .andExpect(jsonPath("$.data.content[0].createdBy").doesNotExist())
                    .andExpect(jsonPath("$.data.content[0].questionCount").value(1));

            mockMvc.perform(get("/api/v1/quizzes").with(as(userA, Role.USER)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.content[*].id").value(contains((int) quizOfA)));
        }

        @Test
        void listSystemQuizzes_filtersStillApply() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes/system")
                            .param("keyword", "khong-co")
                            .with(as(userB, Role.USER)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.content", hasSize(0)));
        }

        @Test
        void viewSystemQuiz_detailAndQuestions_answersHidden() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes/{id}", systemQuiz).with(as(userB, Role.USER)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(systemQuiz))
                    .andExpect(jsonPath("$.data.passages[0].questions", hasSize(1)))
                    .andExpect(jsonPath("$.data.passages[0].questions[0].correctText")
                            .doesNotExist());

            mockMvc.perform(get("/api/v1/quizzes/{id}/questions", systemQuiz).with(as(userB, Role.USER)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(1)));
        }

        @Test
        void submitAndHistory_systemQuiz_eachUserSeesOnlyOwnAttempts() throws Exception {
            submit(userA, "goes");
            submit(userB, "go");

            mockMvc.perform(get("/api/v1/quizzes/{id}/attempts", systemQuiz).with(as(userB, Role.USER)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.attempts", hasSize(1)))
                    .andExpect(jsonPath("$.data.attempts[0].correctCount").value(0));
            assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM quiz_attempts", Integer.class));
        }

        @Test
        void quizOfAnotherUser_stillNotFound() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes/{id}", quizOfA).with(as(userB, Role.USER)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_NOT_FOUND.getCode()));
        }
    }

    @Nested
    class Write {
        @Test
        void deleteSystemQuiz_normalUser_forbidden() throws Exception {
            mockMvc.perform(delete("/api/v1/quizzes/{id}", systemQuiz).with(as(userB, Role.USER)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(ErrorCode.ACCESS_DENIED.getCode()));
            assertEquals(1, countQuiz(systemQuiz));
        }

        @Test
        void deleteSystemQuiz_admin_ok() throws Exception {
            mockMvc.perform(delete("/api/v1/quizzes/{id}", systemQuiz).with(as(admin, Role.ADMIN)))
                    .andExpect(status().isNoContent());
            assertEquals(0, countQuiz(systemQuiz));
        }

        @Test
        void deleteQuizOfAnotherUser_admin_notFound() throws Exception {
            // Admin chỉ được ghi vào quiz hệ thống, không đụng quiz riêng của user
            mockMvc.perform(delete("/api/v1/quizzes/{id}", quizOfA).with(as(admin, Role.ADMIN)))
                    .andExpect(status().isNotFound());
            assertEquals(1, countQuiz(quizOfA));
        }
    }

    // ===================== Helpers =====================

    void submit(long userId, String answerText) throws Exception {
        Map<String, Object> answer = new HashMap<>();
        answer.put("questionId", systemQuestion);
        answer.put("answerText", answerText);
        Map<String, Object> body = new HashMap<>();
        body.put("answers", new ArrayList<>(List.of(answer)));
        String started = mockMvc.perform(
                        post("/api/v1/quizzes/{id}/attempts", systemQuiz).with(as(userId, Role.USER)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long attemptId = objectMapper.readTree(started).at("/data/id").asLong();
        mockMvc.perform(post("/api/v1/quizzes/attempts/{attemptId}/submit", attemptId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body))
                        .with(as(userId, Role.USER)))
                .andExpect(status().isOk());
    }

    RequestPostProcessor as(long userId, Role role) {
        return user(new CustomUserDetail(User.builder()
                .id(userId)
                .username("user" + userId)
                .password("x")
                .role(role)
                .build()));
    }

    long insertUser(String username, String role) {
        return jdbc.queryForObject(
                "INSERT INTO users (username, password, role) VALUES (?, 'x', ?) RETURNING id",
                Long.class,
                username,
                role);
    }

    long insertQuiz(Long createdBy, String title) {
        return jdbc.queryForObject(
                "INSERT INTO quizzes (created_by, skill_id, custom_topic, difficulty, title, status) "
                        + "VALUES (?, ?, 'custom', 2, ?, 'READY') RETURNING id",
                Long.class,
                createdBy,
                readingId,
                title);
    }

    /** Câu hỏi nằm trong một passage như quiz do AI sinh: GET /quizzes/{id} chỉ trả câu hỏi qua passages[]. */
    long insertFillBlank(long quizId) {
        long passageId = jdbc.queryForObject(
                "INSERT INTO passages (quiz_id, position, content) VALUES (?, 1, 'Tom is a student.') RETURNING id",
                Long.class,
                quizId);
        return jdbc.queryForObject(
                "INSERT INTO questions (quiz_id, passage_id, position, type, content, correct_text) "
                        + "VALUES (?, ?, 1, 'FILL_BLANK', 'He ___ to school.', 'goes') RETURNING id",
                Long.class,
                quizId,
                passageId);
    }

    long countQuiz(long id) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM quizzes WHERE id = ?", Long.class, id);
    }
}
