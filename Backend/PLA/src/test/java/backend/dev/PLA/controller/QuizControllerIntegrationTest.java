package backend.dev.PLA.controller;

import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import backend.dev.PLA.entities.user.User;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.security.CustomUserDetail;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.Answers;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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

/** Integration test cho các endpoint quiz trên Postgres thật (schema do Flyway tạo). */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class QuizControllerIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    // POST /quizzes gọi Gemini: thay ChatClient bằng mock để test không gọi AI thật
    @MockitoBean(answers = Answers.RETURNS_DEEP_STUBS)
    ChatClient chatClient;

    final JsonMapper objectMapper = new JsonMapper();

    long userA;
    long userB;
    long readingId;
    long listeningId;
    long readingFormatId;
    long listeningFormatId;
    long readingTopicId; // gắn với READING trong skill_topics
    long listeningOnlyTopicId; // chỉ gắn với LISTENING

    @BeforeEach
    void resetData() {
        // Giữ skills / quiz_formats do V2 seed; xoá dữ liệu còn lại (CASCADE kéo theo quizzes, questions, ...)
        jdbc.execute("TRUNCATE users, topic_groups RESTART IDENTITY CASCADE");

        userA = insertUser("userA");
        userB = insertUser("userB");
        readingId = jdbc.queryForObject("SELECT id FROM skills WHERE code = 'READING'", Long.class);
        listeningId = jdbc.queryForObject("SELECT id FROM skills WHERE code = 'LISTENING'", Long.class);
        readingFormatId = jdbc.queryForObject(
                "SELECT id FROM quiz_formats WHERE skill_id = ? AND code = 'EMAIL'", Long.class, readingId);
        listeningFormatId = jdbc.queryForObject(
                "SELECT id FROM quiz_formats WHERE skill_id = ? AND code = 'PODCAST'", Long.class, listeningId);

        long groupId = jdbc.queryForObject(
                "INSERT INTO topic_groups (type, name) VALUES ('SITUATION', 'Đời sống') RETURNING id", Long.class);
        readingTopicId = insertTopic(groupId, "daily-routine", "Sinh hoạt hằng ngày", readingId);
        listeningOnlyTopicId = insertTopic(groupId, "airport", "Sân bay", listeningId);
    }

    // ===================== POST =====================

    @Nested
    class Create {
        @Test
        void validQuiz_returns202Generating_thenPollingSeesReadyQuizOwnedByCurrentUser() throws Exception {
            when(chatClient.prompt().messages(anyList()).call().content()).thenReturn(aiQuizJson());
            Map<String, Object> body = validBody();
            // field không có trong QuizRequest: client gửi thì bị bỏ qua
            body.put("status", "READY");
            body.put("createdBy", userB);

            String response = mockMvc.perform(
                            json(post("/api/v1/quizzes"), body).with(as(userA)))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.data.id", notNullValue()))
                    // Trả ngay quiz rỗng đang sinh, chưa có nội dung
                    .andExpect(jsonPath("$.data.status").value("GENERATING"))
                    .andExpect(jsonPath("$.data.createdBy").value(userA))
                    .andExpect(jsonPath("$.data.title").value("Present Simple - Daily routines"))
                    // user chưa có current_score và chưa luyện topic → giữ đúng mức chọn 3
                    .andExpect(jsonPath("$.data.difficulty").value(3))
                    .andExpect(jsonPath("$.data.questionCount").value(0))
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            long quizId =
                    objectMapper.readTree(response).path("data").path("id").asLong();

            awaitStatus(quizId, "READY");

            mockMvc.perform(get("/api/v1/quizzes/{id}", quizId).with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.status").value("READY"))
                    .andExpect(jsonPath("$.data.createdBy").value(userA))
                    // title do người dùng nhập, description do AI sinh
                    .andExpect(jsonPath("$.data.title").value("Present Simple - Daily routines"))
                    .andExpect(jsonPath("$.data.description").value("Đọc hiểu về thói quen buổi sáng"))
                    .andExpect(jsonPath("$.data.difficulty").value(3))
                    .andExpect(jsonPath("$.data.skill.id").value(readingId))
                    .andExpect(jsonPath("$.data.topic.id").value(readingTopicId))
                    .andExpect(jsonPath("$.data.format.id").value(readingFormatId))
                    .andExpect(jsonPath("$.data.questionCount").value(20))
                    .andExpect(jsonPath("$.data.passages", hasSize(1)))
                    .andExpect(jsonPath("$.data.passages[0].questions", hasSize(20)))
                    .andExpect(jsonPath("$.data.passages[0].questions[0].options", hasSize(3)))
                    // Người tạo sắp làm bài: chi tiết quiz ẩn đáp án
                    .andExpect(jsonPath("$.data.passages[0].questions[*].options[*].isCorrect")
                            .isEmpty())
                    .andExpect(jsonPath("$.data.passages[0].questions[*].correctText")
                            .isEmpty())
                    .andExpect(jsonPath("$.data.passages[0].questions[*].explanation")
                            .isEmpty());

            assertEquals(20, jdbc.queryForObject("SELECT COUNT(*) FROM questions", Integer.class));
            assertEquals(60, jdbc.queryForObject("SELECT COUNT(*) FROM options", Integer.class));
        }

        @Test
        void aiAlwaysReturnsInvalidJson_returns202_thenQuizBecomesFailedWithoutContent() throws Exception {
            when(chatClient.prompt().messages(anyList()).call().content()).thenReturn("not json");

            mockMvc.perform(json(post("/api/v1/quizzes"), validBody()).with(as(userA)))
                    .andExpect(status().isAccepted())
                    .andExpect(jsonPath("$.data.status").value("GENERATING"));
            long quizId = jdbc.queryForObject("SELECT id FROM quizzes", Long.class);

            awaitStatus(quizId, "FAILED");
            assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM questions", Integer.class));
            // Quiz FAILED xoá được để tạo lại
            mockMvc.perform(delete("/api/v1/quizzes/{id}", quizId).with(as(userA)))
                    .andExpect(status().isNoContent());
            assertQuizCount(0);
        }

        @Test
        void userAlreadyHasGeneratingQuiz_returns429_withoutCallingAi() throws Exception {
            long generating = insertQuiz(userA, readingId, "Đang sinh", "GENERATING");

            mockMvc.perform(json(post("/api/v1/quizzes"), validBody()).with(as(userA)))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_GENERATION_IN_PROGRESS.getCode()));
            assertQuizCount(1);
            verify(chatClient, never()).prompt();

            // Chỉ giới hạn theo từng user: user khác vẫn tạo được
            when(chatClient.prompt().messages(anyList()).call().content()).thenReturn(aiQuizJson());
            mockMvc.perform(json(post("/api/v1/quizzes"), validBody()).with(as(userB)))
                    .andExpect(status().isAccepted());
            // Đợi worker của userB xong (tránh worker còn chạy khi test sau TRUNCATE)
            awaitStatus(jdbc.queryForObject("SELECT id FROM quizzes WHERE created_by = ?", Long.class, userB), "READY");
            // Quiz trước của userA xong thì userA tạo tiếp được
            jdbc.update("UPDATE quizzes SET status = 'FAILED' WHERE id = ?", generating);
            mockMvc.perform(json(post("/api/v1/quizzes"), validBody()).with(as(userA)))
                    .andExpect(status().isAccepted());
            awaitStatus(
                    jdbc.queryForObject("SELECT MAX(id) FROM quizzes WHERE created_by = ?", Long.class, userA),
                    "READY");
        }

        @Test
        void geminiUnavailable_quizBecomesFailed() throws Exception {
            when(chatClient.prompt().messages(anyList()).call()).thenThrow(new RuntimeException("503"));

            mockMvc.perform(json(post("/api/v1/quizzes"), validBody()).with(as(userA)))
                    .andExpect(status().isAccepted());

            awaitStatus(jdbc.queryForObject("SELECT id FROM quizzes", Long.class), "FAILED");
        }

        @Test
        void bothTopicIdAndCustomTopic_returns400() throws Exception {
            Map<String, Object> body = validBody();
            body.put("customTopic", "Bóng đá");

            mockMvc.perform(json(post("/api/v1/quizzes"), body).with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_INPUT.getCode()))
                    .andExpect(jsonPath("$.errors.exactlyOneTopic").value("QUIZ_TOPIC_EXACTLY_ONE"));
            assertQuizCount(0);
        }

        @Test
        void neitherTopicIdNorCustomTopic_returns400() throws Exception {
            Map<String, Object> body = validBody();
            body.put("topicId", null);
            body.put("customTopic", "  ");

            mockMvc.perform(json(post("/api/v1/quizzes"), body).with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.exactlyOneTopic").value("QUIZ_TOPIC_EXACTLY_ONE"));
            assertQuizCount(0);
        }

        @Test
        void inactiveTopic_returns400TopicInactive_andSavesNothing() throws Exception {
            jdbc.update("UPDATE topics SET is_active = false WHERE id = ?", readingTopicId);

            mockMvc.perform(json(post("/api/v1/quizzes"), validBody()).with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.TOPIC_INACTIVE.getCode()));
            assertQuizCount(0);
        }

        @Test
        void skillTopicPairNotInSkillTopics_returns400() throws Exception {
            Map<String, Object> body = validBody();
            body.put("topicId", listeningOnlyTopicId); // topic không gắn với READING

            mockMvc.perform(json(post("/api/v1/quizzes"), body).with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_SKILL_TOPIC_MISMATCH.getCode()));
            assertQuizCount(0);
            verify(chatClient, never()).prompt(); // lỗi nghiệp vụ được chặn trước khi gọi AI
        }

        @Test
        void formatOfAnotherSkill_returns400() throws Exception {
            Map<String, Object> body = validBody();
            body.put("formatId", listeningFormatId);

            mockMvc.perform(json(post("/api/v1/quizzes"), body).with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_FORMAT_INVALID.getCode()));
        }

        @Test
        void invalidFields_returns400() throws Exception {
            Map<String, Object> body = validBody();
            body.put("title", "   ");
            body.put("questionCount", 19);
            body.put("skillId", null);

            mockMvc.perform(json(post("/api/v1/quizzes"), body).with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.title").value("QUIZ_TITLE_BLANK"))
                    .andExpect(jsonPath("$.errors.questionCount").value("QUIZ_QUESTION_COUNT_OUT_OF_RANGE"))
                    .andExpect(jsonPath("$.errors.skillId").value("SKILL_BLANK"));
        }

        @Test
        void questionCountOutOfRange_returns400_withoutCallingAi() throws Exception {
            Map<String, Object> body = validBody();
            body.put("questionCount", 41);

            mockMvc.perform(json(post("/api/v1/quizzes"), body).with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.questionCount").value("QUIZ_QUESTION_COUNT_OUT_OF_RANGE"));
            verify(chatClient, never()).prompt();
        }

        @Test
        void missingDifficulty_returns400_withoutCallingAi() throws Exception {
            Map<String, Object> body = validBody();
            body.remove("difficulty");

            mockMvc.perform(json(post("/api/v1/quizzes"), body).with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_INPUT.getCode()))
                    .andExpect(jsonPath("$.errors.difficulty").value("QUIZ_DIFFICULTY_BLANK"));
            verify(chatClient, never()).prompt();
            assertQuizCount(0);
        }

        @Test
        void difficultyOutOfRange_returns400_withoutCallingAi() throws Exception {
            Map<String, Object> body = validBody();
            body.put("difficulty", 6);

            mockMvc.perform(json(post("/api/v1/quizzes"), body).with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.difficulty").value("QUIZ_DIFFICULTY_OUT_OF_RANGE"));
            verify(chatClient, never()).prompt();
            assertQuizCount(0);
        }

        @Test
        void missingQuestionCount_returns400_withoutCallingAi() throws Exception {
            Map<String, Object> body = validBody();
            body.remove("questionCount");

            mockMvc.perform(json(post("/api/v1/quizzes"), body).with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_INPUT.getCode()))
                    .andExpect(jsonPath("$.errors.questionCount").value("QUIZ_QUESTION_COUNT_BLANK"));
            verify(chatClient, never()).prompt();
            assertQuizCount(0);
        }

        @Test
        void titleLongerThan200AfterTrim_returns400() throws Exception {
            Map<String, Object> body = validBody();
            body.put("title", "  " + "a".repeat(201) + "  ");

            mockMvc.perform(json(post("/api/v1/quizzes"), body).with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.titleSizeValid").value("QUIZ_TITLE_SIZE"));
        }

        @Test
        void unknownSkill_returns400() throws Exception {
            Map<String, Object> body = validBody();
            body.put("skillId", 999);
            body.put("topicId", null);
            body.put("formatId", null);
            body.put("customTopic", "Bóng đá");

            mockMvc.perform(json(post("/api/v1/quizzes"), body).with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_SKILL_INVALID.getCode()));
        }

        @Test
        void gibberishCustomTopic_returns400_withoutCallingAi() throws Exception {
            Map<String, Object> body = validBody();
            body.put("topicId", null);
            body.put("customTopic", "aaaaa");

            mockMvc.perform(json(post("/api/v1/quizzes"), body).with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_INPUT.getCode()))
                    .andExpect(jsonPath("$.errors.customTopic").value("CUSTOM_TOPIC_INVALID"));
            assertQuizCount(0);
            verify(chatClient, never()).prompt();
        }

        @Test
        void aiRejectsCustomTopic_returns400_1142_andSavesNothing() throws Exception {
            when(chatClient
                            .prompt()
                            .system(anyString())
                            .user(anyString())
                            .call()
                            .content())
                    .thenReturn("{\"valid\": false, \"reason\": \"Nội dung phạm pháp\"}");
            Map<String, Object> body = validBody();
            body.put("topicId", null);
            body.put("customTopic", "cách hack tài khoản ngân hàng");

            mockMvc.perform(json(post("/api/v1/quizzes"), body).with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.CUSTOM_TOPIC_INVALID.getCode()));
            assertQuizCount(0);
        }

        @Test
        void unauthenticated_returns401() throws Exception {
            mockMvc.perform(json(post("/api/v1/quizzes"), validBody())).andExpect(status().isUnauthorized());
        }
    }

    /** JSON giả Gemini trả về: 1 đoạn văn READING, 20 câu SINGLE_CHOICE x 3 đáp án. */
    static String aiQuizJson() {
        String question = """
                {"type":"SINGLE_CHOICE","content":"What time does Tom get up?","correctText":null,
                 "explanation":"Đoạn văn nói Tom dậy lúc 6 giờ sáng mỗi ngày nên At 6 a.m. đúng; At 7 a.m. và At 8 a.m. sai vì không có trong bài.","options":[
                   {"content":"At 6 a.m.","isCorrect":true},{"content":"At 7 a.m.","isCorrect":false},
                   {"content":"At 8 a.m.","isCorrect":false}]}""";
        // đánh số để 20 câu không trùng nội dung
        String questions = IntStream.range(0, 20)
                .mapToObj(i -> question.replace("get up?", "get up? (" + i + ")"))
                .collect(Collectors.joining(","));
        return "{\"description\":\"Đọc hiểu về thói quen buổi sáng\","
                + "\"passages\":[{\"content\":\"Tom gets up at 6 a.m. every day.\",\"questions\":[" + questions
                + "]}]}";
    }

    // ===================== GET list =====================

    @Nested
    class GetList {
        @Test
        void filterBySkillAndKeyword_returnsCorrectItemsAndPaging() throws Exception {
            long q1 = insertQuiz(userA, readingId, "Present Simple 1", "READY");
            long q2 = insertQuiz(userA, readingId, "present simple 2", "READY");
            long q3 = insertQuiz(userA, readingId, "PRESENT continuous", "READY");
            insertQuiz(userA, readingId, "Past Simple", "READY"); // sai keyword
            insertQuiz(userA, listeningId, "Present listening", "READY"); // sai skill
            insertQuiz(userB, readingId, "Present of user B", "READY"); // của người khác
            insertQuestion(q1, 1);
            insertQuestion(q1, 2);

            mockMvc.perform(get("/api/v1/quizzes")
                            .param("skillId", String.valueOf(readingId))
                            .param("keyword", "present")
                            .param("size", "2")
                            .param("page", "0")
                            .param("sort", "createdAt,asc")
                            .with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(3))
                    .andExpect(jsonPath("$.data.totalPages").value(2))
                    .andExpect(jsonPath("$.data.page").value(0))
                    .andExpect(jsonPath("$.data.size").value(2))
                    .andExpect(jsonPath("$.data.content[*].id").value(contains((int) q1, (int) q2)))
                    .andExpect(jsonPath("$.data.content[0].questionCount").value(2))
                    .andExpect(jsonPath("$.data.content[1].questionCount").value(0));

            mockMvc.perform(get("/api/v1/quizzes")
                            .param("skillId", String.valueOf(readingId))
                            .param("keyword", "present")
                            .param("size", "2")
                            .param("page", "1")
                            .param("sort", "createdAt,asc")
                            .with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.content", hasSize(1)))
                    .andExpect(jsonPath("$.data.content[0].id").value(q3));
        }

        @Test
        void defaultSort_isCreatedAtDesc_andOnlyOwnQuizzes() throws Exception {
            long older = insertQuiz(userA, readingId, "Older", "READY");
            jdbc.update("UPDATE quizzes SET created_at = now() - interval '1 day' WHERE id = ?", older);
            long newer = insertQuiz(userA, readingId, "Newer", "READY");
            insertQuiz(userB, readingId, "Of B", "READY");

            mockMvc.perform(get("/api/v1/quizzes").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.size").value(20))
                    .andExpect(jsonPath("$.data.content[*].id").value(contains((int) newer, (int) older)));
        }

        @Test
        void filterByStatus() throws Exception {
            insertQuiz(userA, readingId, "Ready", "READY");
            long failed = insertQuiz(userA, readingId, "Failed", "FAILED");

            mockMvc.perform(get("/api/v1/quizzes").param("status", "FAILED").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.content[*].id").value(contains((int) failed)));
        }

        @Test
        void sizeOver100_returns400() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes")
                            .param("size", "101")
                            .param("page", "-1")
                            .with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.size").value("PAGE_SIZE_INVALID"))
                    .andExpect(jsonPath("$.errors.page").value("PAGE_INVALID"));
        }

        @Test
        void invalidStatus_returns400() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes").param("status", "UNKNOWN").with(as(userA)))
                    .andExpect(status().isBadRequest());
        }

        @Test
        void invalidSort_returns400() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes").param("sort", "password,asc").with(as(userA)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_SORT_INVALID.getCode()));
        }
    }

    // ===================== GET detail =====================

    @Nested
    class Detail {
        @Test
        void ownQuiz_returns200WithQuestionCount() throws Exception {
            long quizId = insertQuiz(userA, readingId, "Mine", "READY");
            insertQuestion(quizId, 1);

            mockMvc.perform(get("/api/v1/quizzes/{id}", quizId).with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(quizId))
                    .andExpect(jsonPath("$.data.skill.name").value("Reading"))
                    .andExpect(jsonPath("$.data.questionCount").value(1));
        }

        @Test
        void quizOfAnotherUser_returns404() throws Exception {
            long quizId = insertQuiz(userA, readingId, "Of A", "READY");

            mockMvc.perform(get("/api/v1/quizzes/{id}", quizId).with(as(userB)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_NOT_FOUND.getCode()));
        }

        @Test
        void notExisting_returns404() throws Exception {
            mockMvc.perform(get("/api/v1/quizzes/{id}", 999_999).with(as(userA)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_NOT_FOUND.getCode()));
        }
    }

    // ===================== DELETE =====================

    @Nested
    class Delete {
        @Test
        void owner_returns204_deletesChildren_andKeepsFlashcard() throws Exception {
            long quizId = insertQuiz(userA, readingId, "To delete", "READY");
            long passageId = jdbc.queryForObject(
                    "INSERT INTO passages (quiz_id, position, content) VALUES (?, 1, 'Tom gets up') RETURNING id",
                    Long.class,
                    quizId);
            long questionId = insertQuestion(quizId, 1);
            jdbc.update("UPDATE questions SET passage_id = ? WHERE id = ?", passageId, questionId);
            jdbc.update(
                    "INSERT INTO options (question_id, position, content, is_correct) VALUES (?, 1, 'A', true)",
                    questionId);
            long flashcardId = jdbc.queryForObject(
                    "INSERT INTO flashcard (front_content, back_content, source_passage_id) "
                            + "VALUES ('get up', 'thức dậy', ?) RETURNING id",
                    Long.class,
                    passageId);

            mockMvc.perform(delete("/api/v1/quizzes/{id}", quizId).with(as(userA)))
                    .andExpect(status().isNoContent());

            assertQuizCount(0);
            assertEquals(0, count("questions"));
            assertEquals(0, count("options"));
            assertEquals(0, count("passages"));
            Map<String, Object> flashcard = jdbc.queryForMap("SELECT * FROM flashcard WHERE id = ?", flashcardId);
            assertNull(flashcard.get("source_passage_id"));
        }

        @Test
        void otherUser_returns404() throws Exception {
            long quizId = insertQuiz(userA, readingId, "Of A", "READY");

            mockMvc.perform(delete("/api/v1/quizzes/{id}", quizId).with(as(userB)))
                    .andExpect(status().isNotFound());
            assertQuizCount(1);
        }

        @Test
        void quizWithAttempts_returns409_andKeepsData() throws Exception {
            long quizId = insertQuiz(userA, readingId, "Attempted", "READY");
            long questionId = insertQuestion(quizId, 1);
            jdbc.update(
                    "INSERT INTO options (question_id, position, content, is_correct) VALUES (?, 1, 'A', true)",
                    questionId);
            jdbc.update(
                    "INSERT INTO quiz_attempts (quiz_id, user_id, submitted_at) VALUES (?, ?, now())", quizId, userB);

            mockMvc.perform(delete("/api/v1/quizzes/{id}", quizId).with(as(userA)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_HAS_ATTEMPTS.getCode()));

            assertQuizCount(1);
            assertEquals(1, count("questions"));
            assertEquals(1, count("options"));
            assertEquals(1, count("quiz_attempts"));
        }

        @Test
        void quizWithOnlyUnsubmittedAttempt_canBeDeleted() throws Exception {
            long quizId = insertQuiz(userA, readingId, "Started", "READY");
            insertQuestion(quizId, 1);
            // Lượt mới bắt đầu, chưa nộp (submitted_at NULL) thì không chặn xoá; bị xoá theo quiz
            jdbc.update("INSERT INTO quiz_attempts (quiz_id, user_id) VALUES (?, ?)", quizId, userB);

            mockMvc.perform(delete("/api/v1/quizzes/{id}", quizId).with(as(userA)))
                    .andExpect(status().is2xxSuccessful());

            assertQuizCount(0);
            assertEquals(0, count("quiz_attempts"));
        }

        @Test
        void generatingQuiz_returns409() throws Exception {
            long quizId = insertQuiz(userA, readingId, "Generating", "GENERATING");

            mockMvc.perform(delete("/api/v1/quizzes/{id}", quizId).with(as(userA)))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_GENERATING.getCode()));
            assertQuizCount(1);
        }

        @Test
        void notExisting_returns404() throws Exception {
            mockMvc.perform(delete("/api/v1/quizzes/{id}", 999_999).with(as(userA)))
                    .andExpect(status().isNotFound());
        }
    }

    // ===================== Swagger =====================

    @Test
    void swagger_documentsAllFourEndpointsWith400Examples() throws Exception {
        String base = "$.paths['/api/v1/quizzes']";
        String byId = "$.paths['/api/v1/quizzes/{id}']";
        mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath(base + ".post", notNullValue()))
                .andExpect(jsonPath(base + ".get", notNullValue()))
                .andExpect(jsonPath(byId + ".get", notNullValue()))
                .andExpect(jsonPath(byId + ".put").doesNotExist())
                .andExpect(jsonPath(byId + ".delete", notNullValue()))
                .andExpect(jsonPath(
                        base + ".post.responses['400'].content['*/*'].examples['Sai validation']", notNullValue()))
                .andExpect(jsonPath(
                        base + ".post.responses['400'].content['*/*'].examples['Lỗi nghiệp vụ']", notNullValue()))
                .andExpect(
                        jsonPath(base + ".get.responses['400'].content['*/*'].examples['Sai sort']", notNullValue()));
    }

    // ===================== Helpers =====================

    Map<String, Object> validBody() {
        Map<String, Object> body = new HashMap<>();
        body.put("title", "Present Simple - Daily routines");
        body.put("description", "Luyện thì hiện tại đơn qua chủ đề sinh hoạt hằng ngày");
        body.put("skillId", readingId);
        body.put("topicId", readingTopicId);
        body.put("customTopic", null);
        body.put("formatId", readingFormatId);
        body.put("questionCount", 20);
        body.put("difficulty", 3);
        return body;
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

    long insertTopic(long groupId, String slug, String nameVi, long skillId) {
        long topicId = jdbc.queryForObject(
                "INSERT INTO topics (group_id, slug, name_vi) VALUES (?, ?, ?) RETURNING id",
                Long.class,
                groupId,
                slug,
                nameVi);
        jdbc.update("INSERT INTO skill_topics (skill_id, topic_id) VALUES (?, ?)", skillId, topicId);
        return topicId;
    }

    long insertQuiz(long createdBy, long skillId, String title, String status) {
        return jdbc.queryForObject(
                "INSERT INTO quizzes (created_by, skill_id, custom_topic, difficulty, title, status) "
                        + "VALUES (?, ?, 'custom', 2, ?, ?) RETURNING id",
                Long.class,
                createdBy,
                skillId,
                title,
                status);
    }

    long insertQuestion(long quizId, int position) {
        return jdbc.queryForObject(
                "INSERT INTO questions (quiz_id, position, type, content) "
                        + "VALUES (?, ?, 'SINGLE_CHOICE', 'Question?') RETURNING id",
                Long.class,
                quizId,
                position);
    }

    long count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Long.class);
    }

    // Worker chạy trên pool aiExecutor: đợi tới khi quiz rời GENERATING (polling như client thật)
    void awaitStatus(long quizId, String expected) {
        await().atMost(Duration.ofSeconds(10))
                .pollInterval(Duration.ofMillis(100))
                .untilAsserted(() -> assertEquals(
                        expected,
                        jdbc.queryForObject("SELECT status FROM quizzes WHERE id = ?", String.class, quizId)));
    }

    void assertQuizCount(long expected) {
        assertEquals(expected, count("quizzes"));
    }
}
