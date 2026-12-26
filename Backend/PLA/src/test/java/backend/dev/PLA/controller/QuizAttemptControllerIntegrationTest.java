package backend.dev.PLA.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import backend.dev.PLA.entities.user.User;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.security.CustomUserDetail;
import backend.dev.PLA.services.ai.grading.EssayGradingWorker;
import backend.dev.PLA.services.quiz.AbandonedAttemptCleanupJob;
import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/** Integration test cho các endpoint làm bài (bắt đầu, nộp) và lịch sử làm bài trên Postgres thật (schema do Flyway tạo). */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class QuizAttemptControllerIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    // Không chấm bài viết thật khi nộp bài; luồng chấm có test riêng (EssayGradingIntegrationTest)
    @MockitoBean
    EssayGradingWorker essayGradingWorker;

    @Autowired
    AbandonedAttemptCleanupJob cleanupJob;

    @Autowired
    Clock clock;

    final JsonMapper objectMapper = new JsonMapper();

    long userA;
    long userB;
    long readingId;

    // Quiz mẫu của userA: q1 SINGLE_CHOICE (o1 sai, o2 đúng), q2 FILL_BLANK (correct_text "goes"), q3 SINGLE_CHOICE
    long quizId;
    long q1;
    long q2;
    long q3;
    long o1;
    long o2;
    long o3Correct;

    @BeforeEach
    void resetData() {
        jdbc.execute("TRUNCATE users, topic_groups, flashcard RESTART IDENTITY CASCADE");
        userA = insertUser("userA");
        userB = insertUser("userB");
        readingId = jdbc.queryForObject("SELECT id FROM skills WHERE code = 'READING'", Long.class);

        quizId = insertQuiz(userA, "READY", "Quiz A");
        q1 = insertQuestion(quizId, 1, "SINGLE_CHOICE");
        q2 = insertQuestion(quizId, 2, "FILL_BLANK");
        q3 = insertQuestion(quizId, 3, "SINGLE_CHOICE");
        o1 = insertOption(q1, 1, false);
        o2 = insertOption(q1, 2, true);
        o3Correct = insertOption(q3, 1, true);
    }

    // ===================== Job dọn lượt bỏ dở (app.attempt.abandon-after-days = 7) =====================

    @Nested
    class AbandonedCleanup {
        @Test
        void deletesOnlyOldUnsubmittedAttempts_withTheirAnswers() throws Exception {
            long oldInProgress = insertAttempt(userA, "now() - interval '8 days'", null);
            jdbc.update(
                    "INSERT INTO attempt_objective_answers (attempt_id, question_id, selected_option_id, is_correct)"
                            + " VALUES (?, ?, ?, false)",
                    oldInProgress,
                    q1,
                    o1);
            long recentInProgress = insertAttempt(userB, "now() - interval '6 days'", null);
            long oldSubmitted = insertAttempt(userA, "now() - interval '30 days'", "now() - interval '30 days'");

            cleanupJob.deleteAbandonedAttempts();

            List<Long> left = jdbc.queryForList("SELECT id FROM quiz_attempts ORDER BY id", Long.class);
            assertEquals(List.of(recentInProgress, oldSubmitted), left);
            assertEquals(0, count("attempt_objective_answers"));
        }

        @Test
        void afterCleanup_startCreatesNewAttempt() throws Exception {
            long old = insertAttempt(userA, "now() - interval '8 days'", null);

            cleanupJob.deleteAbandonedAttempts();
            long fresh = start(quizId, userA);

            assertNotEquals(old, fresh);
            assertEquals(1, count("quiz_attempts"));
        }

        long insertAttempt(long userId, String startedAtSql, String submittedAtSql) {
            return jdbc.queryForObject(
                    "INSERT INTO quiz_attempts (quiz_id, user_id, started_at, submitted_at, total_questions)"
                            + " VALUES (?, ?, " + startedAtSql + ", " + submittedAtSql + ", 3) RETURNING id",
                    Long.class,
                    quizId,
                    userId);
        }
    }

    // ===================== Nộp bài: cập nhật user_topic_progress =====================

    @Nested
    class ProgressUpdate {
        long listeningId;
        long topicId;

        @BeforeEach
        void initTopic() {
            listeningId = jdbc.queryForObject("SELECT id FROM skills WHERE code = 'LISTENING'", Long.class);
            topicId = insertTopic("daily-routines");
            jdbc.update(
                    "INSERT INTO skill_topics (skill_id, topic_id) VALUES (?, ?), (?, ?)",
                    readingId,
                    topicId,
                    listeningId,
                    topicId);
        }

        @Test
        void firstAttempt_createsProgressOfQuizSkillTopic() throws Exception {
            long quiz = insertTopicQuiz(userA, readingId, topicId);
            List<Long> qs = insertFillBlanks(quiz, 4);

            // 3/4 = 7.5 → rating 4 (bằng ngưỡng thuộc khoảng trên)
            mockMvc.perform(submitReq(start(quiz, userA), answers(qs, 3)).with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.correctCount").value(3))
                    // Tiến độ chỉ lưu DB, không trả trong response
                    .andExpect(jsonPath("$.data.progressUpdate").doesNotExist());

            assertEquals(1, count("user_topic_progress"));
            Map<String, Object> row = progressRow(userA, readingId, topicId);
            assertEquals("REVIEW", row.get("fsrs_state"));
            assertEquals(1, row.get("attempts_count"));
            assertEquals(4, row.get("questions_answered"));
            assertEquals(3, row.get("questions_correct"));
            assertEquals(0, new BigDecimal("75.00").compareTo((BigDecimal) row.get("mastery")));
            assertEquals(13.8206, row.get("stability"));
            assertEquals(3.932, row.get("difficulty"));
            assertEquals(0, row.get("lapses"));
            assertEquals(
                    jdbc.queryForObject("SELECT submitted_at FROM quiz_attempts", Timestamp.class),
                    row.get("last_practiced_at"));
            assertEquals(
                    14,
                    jdbc.queryForObject("SELECT next_review - last_review FROM user_topic_progress", Integer.class));
            // Cặp Listening – cùng topic không bị tạo / giãn lịch
            assertEquals(0, progressCount(userA, listeningId, topicId));
        }

        @Test
        void secondAttempt_updatesSameRow_andFailCountsLapse() throws Exception {
            long quiz = insertTopicQuiz(userA, readingId, topicId);
            List<Long> qs = insertFillBlanks(quiz, 4);

            mockMvc.perform(submitReq(start(quiz, userA), answers(qs, 4)).with(as(userA)))
                    .andExpect(status().isOk());
            // 0/4 → rating 1: REVIEW → RELEARNING, lapses +1
            mockMvc.perform(submitReq(start(quiz, userA), answers(qs, 0)).with(as(userA)))
                    .andExpect(status().isOk());

            assertEquals(1, count("user_topic_progress"));
            Map<String, Object> row = progressRow(userA, readingId, topicId);
            assertEquals(2, row.get("attempts_count"));
            assertEquals(8, row.get("questions_answered"));
            assertEquals(4, row.get("questions_correct"));
            assertEquals(1, row.get("lapses"));
            assertEquals("RELEARNING", row.get("fsrs_state"));
            assertEquals(0, new BigDecimal("50.00").compareTo((BigDecimal) row.get("mastery")));
        }

        @Test
        void customTopicQuiz_noProgressUpdate() throws Exception {
            mockMvc.perform(submitReq(start(quizId, userA), body(answer(q1, o2, null)))
                            .with(as(userA)))
                    .andExpect(status().isOk());
            assertEquals(0, count("user_topic_progress"));
        }

        @Test
        void skillRemovedFromTopicAfterQuizCreated_attemptSavedWithoutProgress() throws Exception {
            long quiz = insertTopicQuiz(userA, readingId, topicId);
            List<Long> qs = insertFillBlanks(quiz, 4);
            // Admin gỡ Reading khỏi topic: quizzes không có FK tới skill_topics nên quiz vẫn còn
            jdbc.update("DELETE FROM skill_topics WHERE skill_id = ? AND topic_id = ?", readingId, topicId);

            mockMvc.perform(submitReq(start(quiz, userA), answers(qs, 4)).with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.correctCount").value(4));

            assertEquals(1, count("quiz_attempts"));
            assertEquals(0, count("user_topic_progress"));
        }

        @Test
        void otherUser_doesNotTouchMyProgress() throws Exception {
            long quizA = insertTopicQuiz(userA, readingId, topicId);
            List<Long> qsA = insertFillBlanks(quizA, 4);
            long quizB = insertTopicQuiz(userB, readingId, topicId);
            List<Long> qsB = insertFillBlanks(quizB, 4);

            mockMvc.perform(submitReq(start(quizA, userA), answers(qsA, 4)).with(as(userA)))
                    .andExpect(status().isOk());
            Map<String, Object> before = progressRow(userA, readingId, topicId);

            mockMvc.perform(submitReq(start(quizB, userB), answers(qsB, 0)).with(as(userB)))
                    .andExpect(status().isOk());

            assertEquals(2, count("user_topic_progress"));
            assertEquals(before, progressRow(userA, readingId, topicId));
            assertEquals(1, progressRow(userB, readingId, topicId).get("lapses"));
        }

        // Trả lời đúng `correct` câu đầu tiên, các câu còn lại trả lời sai
        @SuppressWarnings("unchecked")
        Map<String, Object> answers(List<Long> questions, int correct) {
            Map<String, Object>[] list = new Map[questions.size()];
            for (int i = 0; i < questions.size(); i++) {
                list[i] = answer(questions.get(i), null, i < correct ? "goes" : "go");
            }
            return body(list);
        }

        Map<String, Object> progressRow(long user, long skill, long topic) {
            return jdbc.queryForMap(
                    "SELECT * FROM user_topic_progress WHERE user_id = ? AND skill_id = ? AND topic_id = ?",
                    user,
                    skill,
                    topic);
        }

        long progressCount(long user, long skill, long topic) {
            return jdbc.queryForObject(
                    "SELECT COUNT(*) FROM user_topic_progress WHERE user_id = ? AND skill_id = ? AND topic_id = ?",
                    Long.class,
                    user,
                    skill,
                    topic);
        }

        long insertTopic(String slug) {
            long group = jdbc.queryForObject(
                    "INSERT INTO topic_groups (type, name) VALUES ('SITUATION', 'Daily life') RETURNING id",
                    Long.class);
            return jdbc.queryForObject(
                    "INSERT INTO topics (group_id, slug, name_vi) VALUES (?, ?, 'Thói quen') RETURNING id",
                    Long.class,
                    group,
                    slug);
        }

        long insertTopicQuiz(long createdBy, long skill, long topic) {
            return jdbc.queryForObject(
                    "INSERT INTO quizzes (created_by, skill_id, topic_id, difficulty, title, status) "
                            + "VALUES (?, ?, ?, 2, 'Topic quiz', 'READY') RETURNING id",
                    Long.class,
                    createdBy,
                    skill,
                    topic);
        }

        List<Long> insertFillBlanks(long quiz, int n) {
            List<Long> ids = new ArrayList<>();
            for (int i = 1; i <= n; i++) {
                ids.add(insertQuestion(quiz, i, "FILL_BLANK"));
            }
            return ids;
        }
    }

    // ===================== POST /quizzes/{id}/attempts (bắt đầu làm bài) =====================

    @Nested
    class Start {
        @Test
        void createsUnsubmittedAttempt() throws Exception {
            mockMvc.perform(post("/api/v1/quizzes/{id}/attempts", quizId).with(as(userA)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.id").isNumber())
                    .andExpect(jsonPath("$.data.quiz.id").value(quizId))
                    .andExpect(jsonPath("$.data.startedAt").isNotEmpty())
                    .andExpect(jsonPath("$.data.submittedAt").value(nullValue()))
                    .andExpect(jsonPath("$.data.correctCount").value(nullValue()))
                    .andExpect(jsonPath("$.data.totalQuestions").value(3))
                    .andExpect(jsonPath("$.data.score").value(nullValue()))
                    .andExpect(jsonPath("$.data.questions").doesNotExist());

            Map<String, Object> row = jdbc.queryForMap("SELECT user_id, started_at, submitted_at FROM quiz_attempts");
            assertEquals(userA, ((Number) row.get("user_id")).longValue());
            assertNotNull(row.get("started_at"));
            assertNull(row.get("submitted_at"));
        }

        @Test
        void unsubmittedAttempt_notInHistory_andDoesNotLockQuiz() throws Exception {
            start(quizId, userA);

            mockMvc.perform(get("/api/v1/quizzes/attempts").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(0));
            mockMvc.perform(get("/api/v1/quizzes/attempts/recent").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(0)));
            mockMvc.perform(get("/api/v1/quizzes/{id}/attempts", quizId).with(as(userA)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_NO_ATTEMPTS.getCode()));
            // Chưa nộp thì đáp án đúng chưa bị khoá: vẫn xoá được câu hỏi
            mockMvc.perform(delete("/api/v1/questions/{id}", q3).with(as(userA)))
                    .andExpect(status().is2xxSuccessful());
        }

        @Test
        void quizNotFound_returns404() throws Exception {
            mockMvc.perform(post("/api/v1/quizzes/{id}/attempts", 9999).with(as(userA)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_NOT_FOUND.getCode()));
        }

        @Test
        void notOwner_returns404() throws Exception {
            mockMvc.perform(post("/api/v1/quizzes/{id}/attempts", quizId).with(as(userB)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_NOT_FOUND.getCode()));
            assertEquals(0, count("quiz_attempts"));
        }

        @Test
        void generatingQuiz_returns409() throws Exception {
            long generating = insertQuiz(userA, "GENERATING", "Gen");
            insertQuestion(generating, 1, "FILL_BLANK");

            mockMvc.perform(post("/api/v1/quizzes/{id}/attempts", generating).with(as(userA)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_NOT_READY.getCode()));
        }

        @Test
        void failedQuiz_returns409() throws Exception {
            long failed = insertQuiz(userA, "FAILED", "Failed");
            insertQuestion(failed, 1, "FILL_BLANK");

            mockMvc.perform(post("/api/v1/quizzes/{id}/attempts", failed).with(as(userA)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_NOT_READY.getCode()));
            assertEquals(0, count("quiz_attempts"));
        }

        @Test
        void quizWithoutQuestions_returns409() throws Exception {
            long empty = insertQuiz(userA, "READY", "Empty");

            mockMvc.perform(post("/api/v1/quizzes/{id}/attempts", empty).with(as(userA)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_HAS_NO_QUESTIONS.getCode()));
            assertEquals(0, count("quiz_attempts"));
        }

        @Test
        void unauthenticated_returns401() throws Exception {
            mockMvc.perform(post("/api/v1/quizzes/{id}/attempts", quizId))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHENTICATED.getCode()));
            assertEquals(0, count("quiz_attempts"));
        }

        @Test
        void startTwice_returnsSameInProgressAttempt() throws Exception {
            long first = start(quizId, userA);
            long second = start(quizId, userA);

            assertEquals(first, second);
            assertEquals(1, count("quiz_attempts"));
        }

        @Test
        void afterSubmit_startCreatesNewAttempt() throws Exception {
            long first = start(quizId, userA);
            mockMvc.perform(submitReq(first, body(answer(q1, o2, null))).with(as(userA)))
                    .andExpect(status().isOk());

            long second = start(quizId, userA);

            assertNotEquals(first, second);
            assertEquals(2, count("quiz_attempts"));
            assertNull(jdbc.queryForObject(
                    "SELECT submitted_at FROM quiz_attempts WHERE id = ?", Timestamp.class, second));
        }

        @Test
        void uniqueIndex_rejectsSecondInProgressRow() throws Exception {
            start(quizId, userA);

            assertThrows(
                    DataIntegrityViolationException.class,
                    () -> jdbc.update("INSERT INTO quiz_attempts (quiz_id, user_id) VALUES (?, ?)", quizId, userA));
            assertEquals(1, count("quiz_attempts"));
        }

        @Test
        void concurrentStarts_createOnlyOneInProgressAttempt() throws Exception {
            int threads = 5;
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch ready = new CountDownLatch(threads);
            CountDownLatch go = new CountDownLatch(1);
            List<Future<Integer>> results = new ArrayList<>();
            try {
                for (int i = 0; i < threads; i++) {
                    results.add(pool.submit(() -> {
                        ready.countDown();
                        go.await();
                        return mockMvc.perform(post("/api/v1/quizzes/{id}/attempts", quizId)
                                        .with(as(userA)))
                                .andReturn()
                                .getResponse()
                                .getStatus();
                    }));
                }
                ready.await(10, TimeUnit.SECONDS);
                go.countDown();
                for (Future<Integer> result : results) {
                    int code = result.get(30, TimeUnit.SECONDS);
                    // Request thua ở DB nhận 409 ATTEMPT_IN_PROGRESS, còn lại nhận lượt đang làm
                    assertTrue(code == 201 || code == 409, "status không mong đợi: " + code);
                }
            } finally {
                pool.shutdownNow();
            }

            assertEquals(1, count("quiz_attempts"));
        }

        @Test
        void putIsNoLongerSupported() throws Exception {
            mockMvc.perform(json(put("/api/v1/quizzes/{id}/attempts", quizId), body(answer(q1, o2, null)))
                            .with(as(userA)))
                    .andExpect(status().isMethodNotAllowed());
        }
    }

    // ===================== POST /quizzes/attempts/{attemptId}/submit (nộp bài) =====================

    @Nested
    class Submit {
        @Test
        void gradesAndSavesAttempt() throws Exception {
            mockMvc.perform(submitReq(
                                    start(quizId, userA),
                                    body(answer(q2, null, "  GOES "), answer(q1, o2, null))) // q3 bỏ trống
                            .with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(1000))
                    .andExpect(jsonPath("$.data.quiz.id").value(quizId))
                    .andExpect(jsonPath("$.data.quiz.name").value("Quiz A"))
                    .andExpect(jsonPath("$.data.correctCount").value(2))
                    .andExpect(jsonPath("$.data.totalQuestions").value(3))
                    .andExpect(jsonPath("$.data.submittedAt").isNotEmpty())
                    .andExpect(jsonPath("$.data.answers").doesNotExist())
                    // passages[] (kèm transcript) bọc mọi câu theo position, kèm options + đáp án đúng;
                    // q3 không gửi lên → answer = null
                    .andExpect(jsonPath("$.data.questions").doesNotExist())
                    .andExpect(jsonPath("$.data.passages", hasSize(1)))
                    .andExpect(jsonPath("$.data.passages[0].content").value("Passage"))
                    .andExpect(jsonPath("$.data.passages[0].questionCount").value(3))
                    .andExpect(jsonPath(
                            "$.data.passages[0].questions[*].question.id", contains((int) q1, (int) q2, (int) q3)))
                    .andExpect(jsonPath(
                            "$.data.passages[0].questions[0].question.options[*].id", contains((int) o1, (int) o2)))
                    .andExpect(jsonPath("$.data.passages[0].questions[0].question.options[1].isCorrect")
                            .value(true))
                    .andExpect(jsonPath("$.data.passages[0].questions[1].question.correctText")
                            .value("goes"))
                    .andExpect(jsonPath("$.data.passages[0].questions[0].answer.selectedOptionId")
                            .value(o2))
                    .andExpect(jsonPath("$.data.passages[0].questions[0].answer.questionId")
                            .value(q1))
                    .andExpect(jsonPath("$.data.passages[0].questions[0].answer.attemptId")
                            .isNumber())
                    .andExpect(jsonPath("$.data.passages[0].questions[1].answer.answerText")
                            .value("GOES"))
                    .andExpect(jsonPath("$.data.passages[0].questions[0].answer.isCorrect")
                            .value(true))
                    .andExpect(jsonPath("$.data.passages[0].questions[1].answer.isCorrect")
                            .value(true))
                    .andExpect(
                            jsonPath("$.data.passages[0].questions[2].answer").value(nullValue()));

            assertEquals(1, count("quiz_attempts"));
            assertEquals(2, count("attempt_objective_answers"));
            assertEquals(userA, jdbc.queryForObject("SELECT user_id FROM quiz_attempts", Long.class));
        }

        @Test
        void updatesCurrentScore_studyDays_andAiSessions() throws Exception {
            // Bài cũ 0 điểm nằm ngoài 10 bài gần nhất nên không được tính
            jdbc.update(
                    "INSERT INTO quiz_attempts (quiz_id, user_id, submitted_at, correct_count, total_questions)"
                            + " VALUES (?, ?, now() - interval '3 days', 0, 3)",
                    quizId,
                    userA);
            for (int i = 0; i < 9; i++) {
                submit(quizId, body(answer(q1, o2, null), answer(q2, null, "goes"), answer(q3, o3Correct, null)));
            }
            submit(quizId, body(answer(q1, o1, null)));

            // 9 bài 10 điểm + 1 bài 0 điểm
            mockMvc.perform(get("/api/v1/users/me").with(as(userA)))
                    .andExpect(jsonPath("$.data.currentScore").value(9.0));
            // Các bài nộp qua API cùng ngày hôm nay: 1 ngày học; bài chèn thẳng vào DB vẫn là một buổi đã nộp
            mockMvc.perform(get("/api/v1/users/me/stats").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.studyDays").value(1))
                    .andExpect(jsonPath("$.data.aiSessions").value(11));
            mockMvc.perform(get("/api/v1/users/me/stats").with(as(userB)))
                    .andExpect(jsonPath("$.data.studyDays").value(0))
                    .andExpect(jsonPath("$.data.aiSessions").value(0));
        }

        @Test
        void startedAtKept_submittedAtIsSubmitTime() throws Exception {
            long attempt = start(quizId, userA);
            // Giả lập user làm bài 10 phút
            jdbc.update("UPDATE quiz_attempts SET started_at = now() - interval '10 minutes' WHERE id = ?", attempt);
            Timestamp startedAt =
                    jdbc.queryForObject("SELECT started_at FROM quiz_attempts WHERE id = ?", Timestamp.class, attempt);

            mockMvc.perform(submitReq(attempt, body(answer(q1, o2, null))).with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.startedAt")
                            .value(startedAt.toInstant().toString()));

            Map<String, Object> row =
                    jdbc.queryForMap("SELECT started_at, submitted_at FROM quiz_attempts WHERE id = ?", attempt);
            assertEquals(startedAt, row.get("started_at"));
            long seconds = ChronoUnit.SECONDS.between(
                    startedAt.toInstant(), ((Timestamp) row.get("submitted_at")).toInstant());
            assertTrue(seconds >= 600, "submitted_at phải sau started_at khoảng 10 phút, thực tế " + seconds + "s");
        }

        @Test
        void submitTwice_returns409() throws Exception {
            long attempt = start(quizId, userA);
            mockMvc.perform(submitReq(attempt, body(answer(q1, o2, null))).with(as(userA)))
                    .andExpect(status().isOk());

            mockMvc.perform(submitReq(attempt, body(answer(q1, o1, null))).with(as(userA)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCode.ATTEMPT_ALREADY_SUBMITTED.getCode()));
            // Lần nộp thứ 2 không ghi đè kết quả
            assertEquals(1, jdbc.queryForObject("SELECT correct_count FROM quiz_attempts", Integer.class));
            assertEquals(1, count("attempt_objective_answers"));
        }

        @Test
        void attemptOfOtherUser_returns404() throws Exception {
            long attempt = start(quizId, userA);

            mockMvc.perform(submitReq(attempt, body(answer(q1, o2, null))).with(as(userB)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.ATTEMPT_NOT_FOUND.getCode()));
            assertEquals(0, countSubmitted());
        }

        @Test
        void attemptNotFound_returns404() throws Exception {
            mockMvc.perform(submitReq(9999, body(answer(q1, o2, null))).with(as(userA)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.ATTEMPT_NOT_FOUND.getCode()));
        }

        @Test
        void quizBecameNotReadyAfterStart_returns409() throws Exception {
            long attempt = start(quizId, userA);
            jdbc.update("UPDATE quizzes SET status = 'FAILED' WHERE id = ?", quizId);

            mockMvc.perform(submitReq(attempt, body(answer(q1, o2, null))).with(as(userA)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_NOT_READY.getCode()));
            assertEquals(0, countSubmitted());
        }

        @Test
        void wrongAnswersAndSkippedQuestion_countedAsIncorrect() throws Exception {
            mockMvc.perform(submitReq(
                                    start(quizId, userA),
                                    body(answer(q1, o1, null), answer(q2, null, "go"), answer(q3, null, null)))
                            .with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.correctCount").value(0))
                    .andExpect(jsonPath("$.data.passages[0].questions", hasSize(3)))
                    .andExpect(jsonPath(
                            "$.data.passages[0].questions[*].answer.isCorrect", contains(false, false, false)));
        }

        @Test
        void userIdInBody_isIgnored() throws Exception {
            Map<String, Object> body = body(answer(q1, o2, null));
            body.put("userId", userB);
            body.put("quizId", 999);

            mockMvc.perform(submitReq(start(quizId, userA), body).with(as(userA)))
                    .andExpect(status().isOk());
            assertEquals(userA, jdbc.queryForObject("SELECT user_id FROM quiz_attempts", Long.class));
        }

        @Test
        void systemQuiz_anyUserCanSubmit() throws Exception {
            // Quiz hệ thống (created_by = null) là quiz dùng chung: user nào cũng làm bài được
            long system = jdbc.queryForObject(
                    "INSERT INTO quizzes (skill_id, custom_topic, difficulty, title, status) "
                            + "VALUES (?, 'custom', 2, 'System', 'READY') RETURNING id",
                    Long.class,
                    readingId);
            long q = insertQuestion(system, 1, "FILL_BLANK");

            mockMvc.perform(submitReq(start(system, userB), body(answer(q, null, "goes")))
                            .with(as(userB)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.correctCount").value(1));
            assertEquals(
                    userB,
                    jdbc.queryForObject("SELECT user_id FROM quiz_attempts WHERE quiz_id = ?", Long.class, system));
        }

        @Test
        void unauthenticated_returns401() throws Exception {
            long attempt = start(quizId, userA);

            mockMvc.perform(submitReq(attempt, body(answer(q1, o2, null))))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHENTICATED.getCode()));
            assertEquals(0, countSubmitted());
        }

        @Test
        void answersSortedByPosition_andFillBlankNormalizesInnerSpaces() throws Exception {
            jdbc.update("UPDATE questions SET correct_text = 'goes on' WHERE id = ?", q2);

            mockMvc.perform(submitReq(
                                    start(quizId, userA),
                                    body(
                                            answer(q3, o3Correct, null),
                                            answer(q2, null, " Goes    ON "),
                                            answer(q1, o1, null)))
                            .with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(
                            "$.data.passages[0].questions[*].answer.questionId",
                            contains((int) q1, (int) q2, (int) q3)))
                    .andExpect(
                            jsonPath("$.data.passages[0].questions[*].answer.isCorrect", contains(false, true, true)))
                    .andExpect(jsonPath("$.data.passages[0].questions[1].answer.answerText")
                            .value("Goes    ON"))
                    .andExpect(jsonPath("$.data.correctCount").value(2));

            assertEquals(
                    "Goes    ON",
                    jdbc.queryForObject(
                            "SELECT answer_text FROM attempt_objective_answers WHERE question_id = ?",
                            String.class,
                            q2));
        }

        @Test
        void savesAnswerColumns() throws Exception {
            mockMvc.perform(submitReq(start(quizId, userA), body(answer(q1, o2, null), answer(q3, null, null)))
                            .with(as(userA)))
                    .andExpect(status().isOk());

            Map<String, Object> single = jdbc.queryForMap(
                    "SELECT selected_option_id, answer_text, is_correct FROM attempt_objective_answers WHERE question_id = ?",
                    q1);
            assertEquals(o2, ((Number) single.get("selected_option_id")).longValue());
            assertEquals(null, single.get("answer_text"));
            assertEquals(true, single.get("is_correct"));

            Map<String, Object> skipped = jdbc.queryForMap(
                    "SELECT selected_option_id, answer_text, is_correct FROM attempt_objective_answers WHERE question_id = ?",
                    q3);
            assertEquals(null, skipped.get("selected_option_id"));
            assertEquals(null, skipped.get("answer_text"));
            assertEquals(false, skipped.get("is_correct"));

            Map<String, Object> attempt = jdbc.queryForMap(
                    "SELECT correct_count, total_questions, started_at, submitted_at FROM quiz_attempts");
            assertEquals(1, attempt.get("correct_count"));
            assertEquals(3, attempt.get("total_questions"));
            assertFalse(((Timestamp) attempt.get("submitted_at")).before((Timestamp) attempt.get("started_at")));
        }

        @Test
        void answerTextTooLong_returns400() throws Exception {
            mockMvc.perform(submitReq(start(quizId, userA), body(answer(q2, null, "a".repeat(10001))))
                            .with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_INPUT.getCode()))
                    .andExpect(jsonPath("$.errors['answers[0].answerText']").value("ATTEMPT_ANSWER_TEXT_SIZE"));
            assertEquals(0, countSubmitted());
        }

        @Test
        void missingAnswersField_returns400() throws Exception {
            mockMvc.perform(submitReq(start(quizId, userA), new HashMap<>()).with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.answers").value("ATTEMPT_ANSWERS_EMPTY"));
        }

        @Test
        void afterAttempt_correctAnswerCannotBeChanged() throws Exception {
            submit(quizId, body(answer(q1, o2, null)));

            // Đã có lượt nộp thì không xoá được câu hỏi (đáp án đúng bị khoá)
            mockMvc.perform(delete("/api/v1/questions/{id}", q3).with(as(userA)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_HAS_ATTEMPTS.getCode()));
        }

        @Test
        void emptyAnswers_returns400() throws Exception {
            mockMvc.perform(submitReq(start(quizId, userA), body()).with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_INPUT.getCode()))
                    .andExpect(jsonPath("$.errors.answers").value("ATTEMPT_ANSWERS_EMPTY"));
        }

        @Test
        void missingQuestionId_returns400() throws Exception {
            mockMvc.perform(submitReq(start(quizId, userA), body(answer(null, o2, null)))
                            .with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors['answers[0].questionId']").value("ATTEMPT_QUESTION_ID_BLANK"));
        }

        @Test
        void questionOfOtherQuiz_returns400() throws Exception {
            long otherQuestion = insertQuestion(insertQuiz(userA, "READY", "Other"), 1, "FILL_BLANK");

            expectBusinessError(body(answer(otherQuestion, null, "goes")), ErrorCode.ATTEMPT_QUESTION_NOT_IN_QUIZ);
        }

        @Test
        void duplicatedQuestion_returns400() throws Exception {
            expectBusinessError(
                    body(answer(q1, o2, null), answer(q1, o1, null)), ErrorCode.ATTEMPT_QUESTION_DUPLICATED);
        }

        @Test
        void optionOfOtherQuestion_returns400() throws Exception {
            expectBusinessError(body(answer(q1, o3Correct, null)), ErrorCode.ATTEMPT_OPTION_NOT_IN_QUESTION);
        }

        @Test
        void answerTypeMismatch_returns400() throws Exception {
            expectBusinessError(body(answer(q1, null, "goes")), ErrorCode.ATTEMPT_ANSWER_TYPE_MISMATCH);
            expectBusinessError(body(answer(q2, o2, null)), ErrorCode.ATTEMPT_ANSWER_TYPE_MISMATCH);
        }

        @Test
        void failedSubmit_canBeRetriedOnSameAttempt() throws Exception {
            long attempt = start(quizId, userA);
            mockMvc.perform(submitReq(attempt, body(answer(q1, null, "goes"))).with(as(userA)))
                    .andExpect(status().isBadRequest());

            // Lỗi nghiệp vụ rollback toàn bộ, lượt vẫn chưa nộp nên gửi lại được
            mockMvc.perform(submitReq(attempt, body(answer(q1, o2, null))).with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.correctCount").value(1));
        }

        void expectBusinessError(Map<String, Object> body, ErrorCode errorCode) throws Exception {
            mockMvc.perform(submitReq(start(quizId, userA), body).with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(errorCode.getCode()));
            assertEquals(0, countSubmitted());
            assertEquals(0, count("attempt_objective_answers"));
        }
    }

    // ===================== PUT /quizzes/attempts/{attemptId}/draft (lưu tạm đáp án) =====================

    @Nested
    class Draft {
        @Test
        void savesDraft_andStartReturnsItWhenResuming() throws Exception {
            long attempt = start(quizId, userA);

            mockMvc.perform(draftReq(
                                    attempt,
                                    body(answer(q1, o2, null), answer(q2, null, "  goes "), answer(q3, null, null)))
                            .with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(1000))
                    .andExpect(jsonPath("$.data.id").value(attempt))
                    .andExpect(jsonPath("$.data.submittedAt").value(nullValue()))
                    // q3 bỏ trống không được lưu; answerText được trim
                    .andExpect(jsonPath("$.data.draftAnswers", hasSize(2)))
                    .andExpect(jsonPath("$.data.draftAnswers[0].questionId").value(q1))
                    .andExpect(jsonPath("$.data.draftAnswers[0].optionId").value(o2))
                    .andExpect(jsonPath("$.data.draftAnswers[1].questionId").value(q2))
                    .andExpect(jsonPath("$.data.draftAnswers[1].answerText").value("goes"))
                    // Không lộ kết quả chấm / đáp án đúng
                    .andExpect(jsonPath("$.data.correctCount").value(nullValue()))
                    .andExpect(jsonPath("$.data.passages").doesNotExist());

            assertNotNull(draftColumn(attempt));
            assertEquals(0, count("attempt_objective_answers"));

            // Quay lại làm tiếp: POST start trả đúng lượt cũ kèm nháp
            mockMvc.perform(post("/api/v1/quizzes/{id}/attempts", quizId).with(as(userA)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.id").value(attempt))
                    .andExpect(jsonPath("$.data.draftAnswers[*].questionId", contains((int) q1, (int) q2)));
        }

        @Test
        void newAttempt_hasEmptyDraft() throws Exception {
            mockMvc.perform(post("/api/v1/quizzes/{id}/attempts", quizId).with(as(userA)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.draftAnswers", hasSize(0)));
        }

        @Test
        void secondSave_overwritesDraft() throws Exception {
            long attempt = start(quizId, userA);
            mockMvc.perform(draftReq(attempt, body(answer(q1, o2, null), answer(q2, null, "goes")))
                            .with(as(userA)))
                    .andExpect(status().isOk());

            mockMvc.perform(draftReq(attempt, body(answer(q1, o1, null))).with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.draftAnswers", hasSize(1)))
                    .andExpect(jsonPath("$.data.draftAnswers[0].optionId").value(o1));

            mockMvc.perform(post("/api/v1/quizzes/{id}/attempts", quizId).with(as(userA)))
                    .andExpect(jsonPath("$.data.draftAnswers", hasSize(1)))
                    .andExpect(jsonPath("$.data.draftAnswers[0].optionId").value(o1));
        }

        @Test
        void emptyAnswers_clearsDraft() throws Exception {
            long attempt = start(quizId, userA);
            mockMvc.perform(draftReq(attempt, body(answer(q1, o2, null))).with(as(userA)))
                    .andExpect(status().isOk());

            mockMvc.perform(draftReq(attempt, body()).with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.draftAnswers", hasSize(0)));

            assertNull(draftColumn(attempt));
        }

        @Test
        void submit_clearsDraft() throws Exception {
            long attempt = start(quizId, userA);
            mockMvc.perform(draftReq(attempt, body(answer(q1, o2, null))).with(as(userA)))
                    .andExpect(status().isOk());

            mockMvc.perform(submitReq(attempt, body(answer(q1, o2, null))).with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.draftAnswers").doesNotExist());

            assertNull(draftColumn(attempt));
        }

        @Test
        void submittedAttempt_returns409() throws Exception {
            long attempt = start(quizId, userA);
            mockMvc.perform(submitReq(attempt, body(answer(q1, o2, null))).with(as(userA)))
                    .andExpect(status().isOk());

            mockMvc.perform(draftReq(attempt, body(answer(q1, o1, null))).with(as(userA)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCode.ATTEMPT_ALREADY_SUBMITTED.getCode()));
            assertNull(draftColumn(attempt));
        }

        @Test
        void attemptOfOtherUser_returns404() throws Exception {
            long attempt = start(quizId, userA);

            mockMvc.perform(draftReq(attempt, body(answer(q1, o2, null))).with(as(userB)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.ATTEMPT_NOT_FOUND.getCode()));
            assertNull(draftColumn(attempt));
        }

        @Test
        void attemptNotFound_returns404() throws Exception {
            mockMvc.perform(draftReq(9999, body(answer(q1, o2, null))).with(as(userA)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.ATTEMPT_NOT_FOUND.getCode()));
        }

        @Test
        void quizBecameNotReady_returns409() throws Exception {
            long attempt = start(quizId, userA);
            jdbc.update("UPDATE quizzes SET status = 'FAILED' WHERE id = ?", quizId);

            mockMvc.perform(draftReq(attempt, body(answer(q1, o2, null))).with(as(userA)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_NOT_READY.getCode()));
        }

        @Test
        void unauthenticated_returns401() throws Exception {
            mockMvc.perform(draftReq(1, body(answer(q1, o2, null))))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHENTICATED.getCode()));
        }

        @Test
        void missingQuestionId_returns400() throws Exception {
            long attempt = start(quizId, userA);
            mockMvc.perform(draftReq(attempt, body(answer(null, o2, null))).with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_INPUT.getCode()))
                    .andExpect(jsonPath("$.errors['answers[0].questionId']").value("ATTEMPT_QUESTION_ID_BLANK"));
        }

        @Test
        void questionOfOtherQuiz_returns400() throws Exception {
            long other = insertQuiz(userA, "READY", "Other");
            long otherQuestion = insertQuestion(other, 1, "FILL_BLANK");
            expectDraftError(body(answer(otherQuestion, null, "x")), ErrorCode.ATTEMPT_QUESTION_NOT_IN_QUIZ);
        }

        @Test
        void duplicatedQuestion_returns400() throws Exception {
            expectDraftError(body(answer(q1, o2, null), answer(q1, o1, null)), ErrorCode.ATTEMPT_QUESTION_DUPLICATED);
        }

        @Test
        void optionOfOtherQuestion_returns400() throws Exception {
            expectDraftError(body(answer(q1, o3Correct, null)), ErrorCode.ATTEMPT_OPTION_NOT_IN_QUESTION);
        }

        @Test
        void answerTypeMismatch_returns400() throws Exception {
            expectDraftError(body(answer(q2, o1, null)), ErrorCode.ATTEMPT_ANSWER_TYPE_MISMATCH);
        }

        void expectDraftError(Map<String, Object> body, ErrorCode errorCode) throws Exception {
            long attempt = start(quizId, userA);
            mockMvc.perform(draftReq(attempt, body).with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(errorCode.getCode()));
            assertNull(draftColumn(attempt));
        }

        MockHttpServletRequestBuilder draftReq(long attemptId, Object body) throws Exception {
            return json(put("/api/v1/quizzes/attempts/{attemptId}/draft", attemptId), body);
        }

        String draftColumn(long attemptId) {
            return jdbc.queryForObject(
                    "SELECT draft_answers::text FROM quiz_attempts WHERE id = ?", String.class, attemptId);
        }
    }

    // ===================== GET /quizzes/attempts (phân trang) =====================

    // ===================== GET /quizzes/attempts/in-progress =====================

    @Nested
    class InProgress {
        @Test
        void listsMyUnsubmitted_newestFirst_withAndWithoutDraft() throws Exception {
            long withDraft = start(quizId, userA);
            mockMvc.perform(json(
                                    put("/api/v1/quizzes/attempts/{attemptId}/draft", withDraft),
                                    body(answer(q1, o2, null)))
                            .with(as(userA)))
                    .andExpect(status().isOk());

            long quizB = insertQuiz(userA, "READY", "Quiz B");
            insertQuestion(quizB, 1, "SINGLE_CHOICE");
            long noDraft = start(quizB, userA);

            Instant now = Instant.now(clock);
            setStartedAt(withDraft, now.minus(2, ChronoUnit.HOURS));
            setStartedAt(noDraft, now.minus(1, ChronoUnit.HOURS));

            mockMvc.perform(get("/api/v1/quizzes/attempts/in-progress").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(1000))
                    .andExpect(jsonPath("$.data", hasSize(2)))
                    .andExpect(jsonPath("$.data[0].id").value(noDraft))
                    .andExpect(jsonPath("$.data[0].quiz.id").value(quizB))
                    .andExpect(jsonPath("$.data[0].submittedAt").value(nullValue()))
                    .andExpect(jsonPath("$.data[0].draftAnswers", hasSize(0)))
                    .andExpect(jsonPath("$.data[1].id").value(withDraft))
                    .andExpect(jsonPath("$.data[1].quiz.id").value(quizId))
                    .andExpect(jsonPath("$.data[1].skill.code").value("READING"))
                    .andExpect(jsonPath("$.data[1].draftAnswers", hasSize(1)))
                    .andExpect(jsonPath("$.data[1].draftAnswers[0].questionId").value(q1))
                    .andExpect(jsonPath("$.data[1].draftAnswers[0].optionId").value(o2));
        }

        @Test
        void excludesSubmittedAttempts() throws Exception {
            insertAttemptOf(userA, quizId);
            long submitted = start(quizId, userA);
            mockMvc.perform(submitReq(submitted, body(answer(q1, o2, null))).with(as(userA)))
                    .andExpect(status().isOk());

            mockMvc.perform(get("/api/v1/quizzes/attempts/in-progress").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(0)));
        }

        @Test
        void excludesAttemptsOfOtherUsers() throws Exception {
            long quizOfB = insertQuiz(userB, "READY", "Quiz of B");
            insertQuestion(quizOfB, 1, "SINGLE_CHOICE");
            long attemptOfB = start(quizOfB, userB);
            long attemptOfA = start(quizId, userA);

            mockMvc.perform(get("/api/v1/quizzes/attempts/in-progress").with(as(userA)))
                    .andExpect(jsonPath("$.data", hasSize(1)))
                    .andExpect(jsonPath("$.data[0].id").value(attemptOfA));
            mockMvc.perform(get("/api/v1/quizzes/attempts/in-progress").with(as(userB)))
                    .andExpect(jsonPath("$.data", hasSize(1)))
                    .andExpect(jsonPath("$.data[0].id").value(attemptOfB));
        }

        @Test
        void unauthenticated_returns401() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes/attempts/in-progress")).andExpect(status().isUnauthorized());
        }

        void setStartedAt(long attemptId, Instant startedAt) {
            jdbc.update("UPDATE quiz_attempts SET started_at = ? WHERE id = ?", Timestamp.from(startedAt), attemptId);
        }
    }

    @Nested
    class ListAll {
        @Test
        void returnsOnlyMyAttempts_newestFirst_withoutAnswers() throws Exception {
            long quizB = insertQuiz(userA, "READY", "Quiz B");
            long qb = insertQuestion(quizB, 1, "FILL_BLANK");
            long first = submit(quizId, body(answer(q1, o2, null)));
            long second = submit(quizB, body(answer(qb, null, "goes")));
            insertAttemptOf(userB, quizId);

            mockMvc.perform(get("/api/v1/quizzes/attempts").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(2))
                    .andExpect(jsonPath("$.data.content[*].id", contains((int) second, (int) first)))
                    .andExpect(jsonPath("$.data.content[0].quiz.name").value("Quiz B"))
                    .andExpect(jsonPath("$.data.content[0].skill.id").value(readingId))
                    .andExpect(jsonPath("$.data.content[0].skill.code").value("READING"))
                    .andExpect(jsonPath("$.data.content[0].topic").value(nullValue()))
                    .andExpect(jsonPath("$.data.content[0].customTopic").value("custom"))
                    .andExpect(jsonPath("$.data.content[0].score").value(10.0))
                    .andExpect(jsonPath("$.data.content[0].answers").doesNotExist());
        }

        @Test
        void paging_includesOldAttempts() throws Exception {
            long old = submit(quizId, body(answer(q1, o2, null)));
            submit(quizId, body(answer(q1, o2, null)));
            submit(quizId, body(answer(q1, o2, null)));
            // Không giới hạn số ngày: lượt 200 ngày trước vẫn có, nằm cuối
            jdbc.update("UPDATE quiz_attempts SET submitted_at = now() - interval '200 days' WHERE id = ?", old);

            mockMvc.perform(get("/api/v1/quizzes/attempts?page=1&size=2").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.content[*].id", contains((int) old)))
                    .andExpect(jsonPath("$.data.page").value(1))
                    .andExpect(jsonPath("$.data.size").value(2))
                    .andExpect(jsonPath("$.data.totalElements").value(3))
                    .andExpect(jsonPath("$.data.totalPages").value(2));
        }

        @Test
        void unauthenticated_returns401() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes/attempts"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHENTICATED.getCode()));
        }

        @Test
        void noAttempts_returnsEmptyPage() throws Exception {
            insertAttemptOf(userB, quizId);

            mockMvc.perform(get("/api/v1/quizzes/attempts").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.content", hasSize(0)))
                    .andExpect(jsonPath("$.data.totalElements").value(0));
        }

        @Test
        void sizeAbove100_returns400() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes/attempts?size=101").with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.size").value("PAGE_SIZE_INVALID"));
        }

        @Test
        void invalidPaging_returns400() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes/attempts?page=-1&size=0").with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_INPUT.getCode()))
                    .andExpect(jsonPath("$.errors.page").value("PAGE_INVALID"))
                    .andExpect(jsonPath("$.errors.size").value("PAGE_SIZE_INVALID"));
        }
    }

    // ===================== GET /quizzes/attempts/recent (theo số ngày) =====================

    @Nested
    class ListRecent {
        @Test
        void returnsOnlyMyAttempts_newestFirst_withoutAnswers() throws Exception {
            long quizB = insertQuiz(userA, "READY", "Quiz B");
            long qb = insertQuestion(quizB, 1, "FILL_BLANK");
            long first = submit(quizId, body(answer(q1, o2, null)));
            long second = submit(quizB, body(answer(qb, null, "goes")));
            insertAttemptOf(userB, quizId);

            mockMvc.perform(get("/api/v1/quizzes/attempts/recent").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(2)))
                    .andExpect(jsonPath("$.data[*].id", contains((int) second, (int) first)))
                    .andExpect(jsonPath("$.data[0].quiz.name").value("Quiz B"))
                    .andExpect(jsonPath("$.data[0].skill.id").value(readingId))
                    .andExpect(jsonPath("$.data[0].skill.code").value("READING"))
                    .andExpect(jsonPath("$.data[0].topic").value(nullValue()))
                    .andExpect(jsonPath("$.data[0].customTopic").value("custom"))
                    // quiz B có 1 câu, trả lời đúng; quiz A có 3 câu, đúng 1
                    .andExpect(jsonPath("$.data[0].score").value(10.0))
                    .andExpect(jsonPath("$.data[1].correctCount").value(1))
                    .andExpect(jsonPath("$.data[1].totalQuestions").value(3))
                    .andExpect(jsonPath("$.data[1].score").value(3.3))
                    .andExpect(jsonPath("$.data[0].answers").doesNotExist());
        }

        @Test
        void filtersByDaysBack() throws Exception {
            long recent = submit(quizId, body(answer(q1, o2, null)));
            long tenDaysAgo = submit(quizId, body(answer(q1, o2, null)));
            long fortyDaysAgo = submit(quizId, body(answer(q1, o2, null)));
            jdbc.update("UPDATE quiz_attempts SET submitted_at = now() - interval '10 days' WHERE id = ?", tenDaysAgo);
            jdbc.update(
                    "UPDATE quiz_attempts SET submitted_at = now() - interval '40 days' WHERE id = ?", fortyDaysAgo);

            mockMvc.perform(get("/api/v1/quizzes/attempts/recent?days=7").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].id", contains((int) recent)));
            mockMvc.perform(get("/api/v1/quizzes/attempts/recent?days=30").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].id", contains((int) recent, (int) tenDaysAgo)));
            // Mặc định 90 ngày
            mockMvc.perform(get("/api/v1/quizzes/attempts/recent").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].id", contains((int) recent, (int) tenDaysAgo, (int) fortyDaysAgo)));
        }

        @Test
        void calendarDayBoundary_firstDayMidnightIncluded_previousDayExcluded() throws Exception {
            // days=30: lấy từ 0h ngày (hôm nay - 29) theo múi giờ app
            Instant firstDayStart = LocalDate.now(clock)
                    .minusDays(29)
                    .atStartOfDay(clock.getZone())
                    .toInstant();
            long atMidnight = submit(quizId, body(answer(q1, o2, null)));
            long dayBefore = submit(quizId, body(answer(q1, o2, null)));
            setSubmittedAt(atMidnight, firstDayStart);
            // 23:59 của ngày liền trước
            setSubmittedAt(dayBefore, firstDayStart.minus(1, ChronoUnit.MINUTES));

            mockMvc.perform(get("/api/v1/quizzes/attempts/recent?days=30").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].id", contains((int) atMidnight)));
        }

        @Test
        void unauthenticated_returns401() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes/attempts/recent"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHENTICATED.getCode()));
        }

        @Test
        void noAttempts_returnsEmptyList() throws Exception {
            insertAttemptOf(userB, quizId);

            mockMvc.perform(get("/api/v1/quizzes/attempts/recent").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(0)));
        }

        @Test
        void daysOutOfRange_returns400() throws Exception {
            for (String days : new String[] {"0", "91"}) {
                mockMvc.perform(get("/api/v1/quizzes/attempts/recent?days=" + days)
                                .with(as(userA)))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_INPUT.getCode()))
                        .andExpect(jsonPath("$.errors.days").value("ATTEMPT_DAYS_INVALID"));
            }
        }

        @Test
        void daysNotNumber_returns400() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes/attempts/recent?days=abc").with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_INPUT.getCode()));
        }
    }

    // ===================== GET /quizzes/{id}/attempts =====================

    @Nested
    class ByQuiz {
        @Test
        void returnsQuizDetailAndMyAttemptsWithAnswers() throws Exception {
            long first = submit(quizId, body(answer(q1, o1, null)));
            long second = submit(quizId, body(answer(q1, o2, null), answer(q2, null, "goes")));
            insertAttemptOf(userB, quizId);

            mockMvc.perform(get("/api/v1/quizzes/{id}/attempts", quizId).with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.quiz.id").value(quizId))
                    .andExpect(jsonPath("$.data.quiz.questions").doesNotExist())
                    .andExpect(jsonPath("$.data.quiz.passages", hasSize(1)))
                    .andExpect(jsonPath("$.data.quiz.passages[0].questions", hasSize(3)))
                    .andExpect(jsonPath("$.data.quiz.passages[0].questions[0].options", hasSize(2)))
                    // Lịch sử lượt làm có đáp án
                    .andExpect(jsonPath("$.data.quiz.passages[0].questions[0].options[1].isCorrect")
                            .value(true))
                    .andExpect(jsonPath("$.data.quiz.passages[0].questions[0].isComplete")
                            .value(true))
                    .andExpect(jsonPath("$.data.attempts[0].questions[1].question.correctText")
                            .value("goes"))
                    .andExpect(jsonPath("$.data.attempts[*].id", contains((int) second, (int) first)))
                    .andExpect(jsonPath("$.data.attempts[0].correctCount").value(2))
                    .andExpect(jsonPath("$.data.attempts[0].answers").doesNotExist())
                    // Mọi câu của quiz, sắp theo position, mỗi câu kèm options và câu trả lời (null = chưa trả lời)
                    .andExpect(jsonPath("$.data.attempts[0].questions", hasSize(3)))
                    .andExpect(jsonPath(
                            "$.data.attempts[0].questions[*].question.id", contains((int) q1, (int) q2, (int) q3)))
                    .andExpect(jsonPath("$.data.attempts[0].questions[0].question.options", hasSize(2)))
                    .andExpect(jsonPath("$.data.attempts[0].questions[0].answer.selectedOptionId")
                            .value(o2))
                    .andExpect(jsonPath("$.data.attempts[0].questions[1].answer.answerText")
                            .value("goes"))
                    .andExpect(
                            jsonPath("$.data.attempts[0].questions[2].answer").value(nullValue()))
                    .andExpect(jsonPath("$.data.attempts[1].questions[0].answer.selectedOptionId")
                            .value(o1))
                    .andExpect(jsonPath("$.data.attempts[1].questions[0].answer.isCorrect")
                            .value(false))
                    .andExpect(
                            jsonPath("$.data.attempts[1].questions[1].answer").value(nullValue()));
        }

        @Test
        void noAttempts_returns404() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes/{id}/attempts", quizId).with(as(userA)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_NO_ATTEMPTS.getCode()))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        void onlyOtherUsersAttempts_returns404() throws Exception {
            // Lượt làm của người khác không tính
            insertAttemptOf(userB, quizId);

            mockMvc.perform(get("/api/v1/quizzes/{id}/attempts", quizId).with(as(userA)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_NO_ATTEMPTS.getCode()));
        }

        @Test
        void quizNotFound_returns404() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes/{id}/attempts", 9999).with(as(userA)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_NOT_FOUND.getCode()));
        }

        @Test
        void unauthenticated_returns401() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes/{id}/attempts", quizId))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHENTICATED.getCode()));
        }

        @Test
        void notOwner_returns404() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes/{id}/attempts", quizId).with(as(userB)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_NOT_FOUND.getCode()));
        }
    }

    // ===================== GET /quizzes/attempts/{attemptId} =====================

    @Nested
    class ById {
        @Test
        void essay_savedToSubjectiveTable_andReturnedByDetailAndHistory() throws Exception {
            long essayQuiz = insertQuiz(userA, "READY", "Essay quiz");
            long essay = insertQuestion(essayQuiz, 1, "ESSAY");
            long attempt = submit(essayQuiz, body(answer(essay, null, "My essay")));

            assertEquals(0, count("attempt_objective_answers"));
            Map<String, Object> row = jdbc.queryForMap("SELECT * FROM attempt_subjective_answers");
            assertEquals("My essay", row.get("answer_text"));
            assertEquals("PENDING", row.get("grading_status"));
            assertEquals(null, row.get("score"));

            mockMvc.perform(get("/api/v1/quizzes/attempts/{id}", attempt).with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.score").value(nullValue()))
                    .andExpect(jsonPath("$.data.passages[0].questions[0].answer.answerText")
                            .value("My essay"))
                    .andExpect(jsonPath("$.data.passages[0].questions[0].answer.gradingStatus")
                            .value("PENDING"));
            mockMvc.perform(get("/api/v1/quizzes/{id}/attempts", essayQuiz).with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.attempts[0].questions[0].answer.answerText")
                            .value("My essay"));
        }

        @Test
        void submitted_returnsSummaryAndPassagesWithQuestionsAndAnswers() throws Exception {
            submit(quizId, body(answer(q1, o1, null)));
            long attempt = submit(quizId, body(answer(q1, o2, null), answer(q2, null, "goes")));

            mockMvc.perform(get("/api/v1/quizzes/attempts/{attemptId}", attempt).with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(1000))
                    .andExpect(jsonPath("$.data.id").value(attempt))
                    .andExpect(jsonPath("$.data.quiz.id").value(quizId))
                    .andExpect(jsonPath("$.data.quiz.name").value("Quiz A"))
                    .andExpect(jsonPath("$.data.skill.code").value("READING"))
                    .andExpect(jsonPath("$.data.customTopic").value("custom"))
                    .andExpect(jsonPath("$.data.submittedAt").isNotEmpty())
                    .andExpect(jsonPath("$.data.correctCount").value(2))
                    .andExpect(jsonPath("$.data.totalQuestions").value(3))
                    .andExpect(jsonPath("$.data.score").value(6.7))
                    // Không có danh sách câu phẳng; câu hỏi lồng trong passage
                    .andExpect(jsonPath("$.data.questions").doesNotExist())
                    .andExpect(jsonPath("$.data.passages", hasSize(1)))
                    .andExpect(jsonPath("$.data.passages[0].position").value(1))
                    .andExpect(jsonPath("$.data.passages[0].content").value("Passage"))
                    .andExpect(jsonPath("$.data.passages[0].questionCount").value(3))
                    // Mọi câu của passage theo position, kèm đáp án đúng; chỉ câu trả lời của lượt này
                    .andExpect(jsonPath(
                            "$.data.passages[0].questions[*].question.id", contains((int) q1, (int) q2, (int) q3)))
                    .andExpect(jsonPath("$.data.passages[0].questions[0].question.options[1].isCorrect")
                            .value(true))
                    .andExpect(jsonPath("$.data.passages[0].questions[1].question.correctText")
                            .value("goes"))
                    .andExpect(jsonPath("$.data.passages[0].questions[0].answer.attemptId")
                            .value(attempt))
                    .andExpect(jsonPath("$.data.passages[0].questions[0].answer.selectedOptionId")
                            .value(o2))
                    .andExpect(jsonPath("$.data.passages[0].questions[1].answer.answerText")
                            .value("goes"))
                    .andExpect(
                            jsonPath("$.data.passages[0].questions[2].answer").value(nullValue()));
        }

        @Test
        void listeningPassage_showsTranscriptAndGroupsQuestionsByPassage() throws Exception {
            // Passage 2 là Listening (có audio): xem lại lượt đã nộp vẫn trả transcript
            long passage2 = jdbc.queryForObject(
                    "INSERT INTO passages (quiz_id, position, content, audio_url) "
                            + "VALUES (?, 2, 'Transcript', 'https://example.com/a.mp3') RETURNING id",
                    Long.class,
                    quizId);
            jdbc.update("UPDATE questions SET passage_id = ? WHERE id = ?", passage2, q3);
            long attempt = submit(quizId, body(answer(q1, o2, null)));

            mockMvc.perform(get("/api/v1/quizzes/attempts/{attemptId}", attempt).with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.passages", hasSize(2)))
                    .andExpect(jsonPath("$.data.passages[0].questions[*].question.id", contains((int) q1, (int) q2)))
                    .andExpect(jsonPath("$.data.passages[0].questionCount").value(2))
                    .andExpect(jsonPath("$.data.passages[1].id").value(passage2))
                    .andExpect(jsonPath("$.data.passages[1].content").value("Transcript"))
                    .andExpect(jsonPath("$.data.passages[1].audioUrl").value("https://example.com/a.mp3"))
                    .andExpect(jsonPath("$.data.passages[1].questions[*].question.id", contains((int) q3)))
                    .andExpect(
                            jsonPath("$.data.passages[1].questions[0].answer").value(nullValue()));
        }

        @Test
        void inProgress_returns409() throws Exception {
            long attempt = start(quizId, userA);

            mockMvc.perform(get("/api/v1/quizzes/attempts/{attemptId}", attempt).with(as(userA)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCode.ATTEMPT_NOT_SUBMITTED.getCode()))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        void inProgressOfOtherUser_returns404() throws Exception {
            // Lượt của người khác luôn 404, kể cả chưa nộp (không lộ trạng thái)
            long attempt = start(quizId, userA);

            mockMvc.perform(get("/api/v1/quizzes/attempts/{attemptId}", attempt).with(as(userB)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.ATTEMPT_NOT_FOUND.getCode()));
        }

        @Test
        void recentPath_stillRoutesToRecent() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes/attempts/recent").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(0)));
        }

        @Test
        void attemptOfOtherUser_returns404() throws Exception {
            long attempt = submit(quizId, body(answer(q1, o2, null)));

            mockMvc.perform(get("/api/v1/quizzes/attempts/{attemptId}", attempt).with(as(userB)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.ATTEMPT_NOT_FOUND.getCode()))
                    .andExpect(jsonPath("$.data").doesNotExist());
        }

        @Test
        void attemptNotFound_returns404() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes/attempts/{attemptId}", 9999).with(as(userA)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.ATTEMPT_NOT_FOUND.getCode()));
        }

        @Test
        void attemptIdNotNumber_returns400() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes/attempts/{attemptId}", "abc").with(as(userA)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        void unauthenticated_returns401() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes/attempts/{attemptId}", 1))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHENTICATED.getCode()));
        }
    }

    // ===================== Helpers =====================

    // Bắt đầu + nộp bài bằng userA, trả id lượt làm
    long submit(long quiz, Map<String, Object> body) throws Exception {
        long attempt = start(quiz, userA);
        mockMvc.perform(submitReq(attempt, body).with(as(userA))).andExpect(status().isOk());
        return attempt;
    }

    // POST bắt đầu làm bài, trả id lượt làm
    long start(long quiz, long userId) throws Exception {
        String response = mockMvc.perform(
                        post("/api/v1/quizzes/{id}/attempts", quiz).with(as(userId)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return objectMapper.readTree(response).at("/data/id").asLong();
    }

    MockHttpServletRequestBuilder submitReq(long attemptId, Object body) throws Exception {
        return json(post("/api/v1/quizzes/attempts/{attemptId}/submit", attemptId), body);
    }

    long countSubmitted() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM quiz_attempts WHERE submitted_at IS NOT NULL", Long.class);
    }

    @SafeVarargs
    final Map<String, Object> body(Map<String, Object>... answers) {
        Map<String, Object> body = new HashMap<>();
        body.put("answers", new ArrayList<>(List.of(answers)));
        return body;
    }

    Map<String, Object> answer(Long questionId, Long optionId, String answerText) {
        Map<String, Object> answer = new HashMap<>();
        answer.put("questionId", questionId);
        answer.put("optionId", optionId);
        answer.put("answerText", answerText);
        return answer;
    }

    MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, Object body) throws Exception {
        return builder.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
    }

    RequestPostProcessor as(long userId) {
        return user(new CustomUserDetail(User.builder()
                .id(userId)
                .username("user" + userId)
                .password("x")
                .build()));
    }

    long insertUser(String username) {
        return jdbc.queryForObject(
                "INSERT INTO users (username, password) VALUES (?, 'x') RETURNING id", Long.class, username);
    }

    long insertQuiz(long createdBy, String status, String title) {
        return jdbc.queryForObject(
                "INSERT INTO quizzes (created_by, skill_id, custom_topic, difficulty, title, status) "
                        + "VALUES (?, ?, 'custom', 2, ?, ?) RETURNING id",
                Long.class,
                createdBy,
                readingId,
                title,
                status);
    }

    // Câu hỏi luôn thuộc passage position 1 của quiz (tạo nếu chưa có): chi tiết quiz chỉ trả câu hỏi trong passage
    long insertQuestion(long quiz, int position, String type) {
        String correctText = "FILL_BLANK".equals(type) ? "goes" : null;
        return jdbc.queryForObject(
                "INSERT INTO questions (quiz_id, passage_id, position, type, content, correct_text) "
                        + "VALUES (?, ?, ?, ?, 'Question?', ?) RETURNING id",
                Long.class,
                quiz,
                firstPassageOf(quiz),
                position,
                type,
                correctText);
    }

    long firstPassageOf(long quiz) {
        jdbc.update(
                "INSERT INTO passages (quiz_id, position, content) VALUES (?, 1, 'Passage') "
                        + "ON CONFLICT (quiz_id, position) DO NOTHING",
                quiz);
        return jdbc.queryForObject("SELECT id FROM passages WHERE quiz_id = ? AND position = 1", Long.class, quiz);
    }

    long insertOption(long questionId, int position, boolean isCorrect) {
        return jdbc.queryForObject(
                "INSERT INTO options (question_id, position, content, is_correct) VALUES (?, ?, ?, ?) RETURNING id",
                Long.class,
                questionId,
                position,
                "O" + position,
                isCorrect);
    }

    void setSubmittedAt(long attemptId, Instant submittedAt) {
        jdbc.update(
                "UPDATE quiz_attempts SET submitted_at = ?, started_at = ? WHERE id = ?",
                Timestamp.from(submittedAt),
                Timestamp.from(submittedAt.minus(5, ChronoUnit.MINUTES)),
                attemptId);
    }

    void insertAttemptOf(long userId, long quiz) {
        jdbc.update(
                "INSERT INTO quiz_attempts (quiz_id, user_id, submitted_at, correct_count, total_questions) "
                        + "VALUES (?, ?, now(), 0, 3)",
                quiz,
                userId);
    }

    long count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
    }
}
