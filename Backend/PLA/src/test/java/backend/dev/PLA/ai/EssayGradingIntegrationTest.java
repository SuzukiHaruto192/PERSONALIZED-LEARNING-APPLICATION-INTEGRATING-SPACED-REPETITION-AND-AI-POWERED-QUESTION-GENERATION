package backend.dev.PLA.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import backend.dev.PLA.entities.user.User;
import backend.dev.PLA.security.CustomUserDetail;
import backend.dev.PLA.services.ai.grading.StaleEssayGradingCleanupJob;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/** Nộp bài viết → chấm nền → đọc lại qua API, trên Postgres thật và luồng nền thật; chỉ giả Gemini. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class EssayGradingIntegrationTest {
    static final String ESSAY = "He don't like city life because it are noisy.";
    static final String GOOD = """
            {"taskResponse":{"band":6,"comment":"Trả lời đúng đề"},"coherenceCohesion":{"band":6,"comment":"Mạch lạc"},
             "lexicalResource":{"band":6,"comment":"Đủ dùng"},"grammaticalRange":{"band":7,"comment":"Khá"},
             "overallComment":"Bài ổn","strengths":["Rõ ý"],"improvements":["Thêm ví dụ"],
             "corrections":[{"original":"He don't like","corrected":"He doesn't like","explanation":"Ngôi ba số ít"},
                            {"original":"I has never","corrected":"I have never","explanation":"không có trong bài"}]}""";

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @MockitoBean
    ChatClient chatClient;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StaleEssayGradingCleanupJob staleJob;

    final JsonMapper json = new JsonMapper();
    ChatClient.ChatClientRequestSpec requestSpec;
    long userA;
    long userB;
    long quizId;
    long questionId;

    @BeforeEach
    void init() {
        jdbc.execute("TRUNCATE users, topic_groups RESTART IDENTITY CASCADE");
        requestSpec = mock(ChatClient.ChatClientRequestSpec.class, RETURNS_DEEP_STUBS);
        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.system(anyString())).thenReturn(requestSpec);
        when(requestSpec.messages(anyList())).thenReturn(requestSpec);

        userA = id("INSERT INTO users (username, password) VALUES ('a', 'x') RETURNING id");
        userB = id("INSERT INTO users (username, password) VALUES ('b', 'x') RETURNING id");
        long skill = id("SELECT id FROM skills WHERE code = 'WRITING'");
        long group = id("INSERT INTO topic_groups (type, name) VALUES ('SITUATION', 'Life') RETURNING id");
        long topic =
                id("INSERT INTO topics (group_id, slug, name_vi) VALUES (?, 'city', 'Thành phố') RETURNING id", group);
        jdbc.update("INSERT INTO skill_topics (skill_id, topic_id) VALUES (?, ?)", skill, topic);
        quizId = id(
                "INSERT INTO quizzes (created_by, skill_id, topic_id, difficulty, title, status)"
                        + " VALUES (?, ?, ?, 2, 'Essay', 'READY') RETURNING id",
                userA,
                skill,
                topic);
        long passage = id(
                "INSERT INTO passages (quiz_id, position, content) VALUES (?, 1, 'Write at least 250 words.') RETURNING id",
                quizId);
        questionId = id(
                "INSERT INTO questions (quiz_id, passage_id, position, type, content)"
                        + " VALUES (?, ?, 1, 'ESSAY', 'City or countryside?') RETURNING id",
                quizId,
                passage);
    }

    @Test
    void submit_gradesInBackground_andUpdatesProgress() throws Exception {
        when(requestSpec.call().content()).thenReturn(GOOD);

        long attempt = submit();
        awaitStatus("GRADED");

        String answer = "$.data.passages[0].questions[0].answer";
        mockMvc.perform(get("/api/v1/quizzes/attempts/{id}", attempt).with(as(userA)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.score").value(nullValue()))
                .andExpect(jsonPath("$.data.bandScore").value(6.5))
                .andExpect(jsonPath("$.data.gradingStatus").value("GRADED"))
                .andExpect(jsonPath(answer + ".score").value(6.5))
                .andExpect(jsonPath(answer + ".feedback.grammaticalRange.band").value(7))
                .andExpect(jsonPath(answer + ".feedback.corrections.length()").value(1));
        mockMvc.perform(get("/api/v1/quizzes/attempts/recent").with(as(userA)))
                .andExpect(jsonPath("$.data[0].bandScore").value(6.5));
        mockMvc.perform(get("/api/v1/quizzes/attempts").with(as(userA)))
                .andExpect(jsonPath("$.data.content[0].gradingStatus").value("GRADED"));

        Map<String, Object> progress = jdbc.queryForMap("SELECT * FROM user_topic_progress");
        assertThat((BigDecimal) progress.get("mastery")).isEqualByComparingTo("72");
        assertThat(progress.get("questions_answered")).isEqualTo(1);
        assertThat(progress.get("next_review")).isNotNull();

        // Đã có band thì không chấm lại
        regrade(attempt, userA)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value(1165));
        verify(requestSpec, times(1)).messages(anyList());
    }

    @Test
    void invalidOutput_marksFailed_thenRegradeSucceeds() throws Exception {
        when(requestSpec.call().content()).thenReturn("not json", "{}", "null", GOOD);

        long attempt = submit();
        awaitStatus("FAILED");
        verify(requestSpec, times(3)).messages(anyList());
        assertThat(count("user_topic_progress")).isZero();
        mockMvc.perform(get("/api/v1/quizzes/attempts/{id}", attempt).with(as(userA)))
                .andExpect(jsonPath("$.data.gradingStatus").value("FAILED"))
                .andExpect(jsonPath("$.data.bandScore").doesNotExist());

        // Không phải chủ lượt làm thì coi như không tồn tại
        regrade(attempt, userB)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(1133));

        regrade(attempt, userA)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.gradingStatus").value("PENDING"));
        awaitStatus("GRADED");
        assertThat(count("user_topic_progress")).isEqualTo(1);
    }

    @Test
    void staleJob_failsOnlyOverduePending() throws Exception {
        when(requestSpec.call().content()).thenReturn(GOOD);
        submit();
        awaitStatus("GRADED");

        jdbc.update("UPDATE attempt_subjective_answers SET grading_requested_at = now() - interval '1 hour'");
        staleJob.failStaleGradings();
        assertThat(gradingStatus()).isEqualTo("GRADED");

        jdbc.update("UPDATE attempt_subjective_answers SET grading_status = 'PENDING', grading_requested_at = now()");
        staleJob.failStaleGradings();
        assertThat(gradingStatus()).isEqualTo("PENDING");

        jdbc.update("UPDATE attempt_subjective_answers SET grading_requested_at = now() - interval '1 hour'");
        staleJob.failStaleGradings();
        assertThat(gradingStatus()).isEqualTo("FAILED");
    }

    long submit() throws Exception {
        String started = mockMvc.perform(
                        post("/api/v1/quizzes/{id}/attempts", quizId).with(as(userA)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();
        long attempt = json.readTree(started).at("/data/id").asLong();
        mockMvc.perform(post("/api/v1/quizzes/attempts/{id}/submit", attempt)
                        .with(as(userA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(
                                Map.of("answers", List.of(Map.of("questionId", questionId, "answerText", ESSAY))))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.gradingStatus").value("PENDING"));
        return attempt;
    }

    org.springframework.test.web.servlet.ResultActions regrade(long attempt, long userId) throws Exception {
        return mockMvc.perform(
                post("/api/v1/quizzes/attempts/{id}/regrade", attempt).with(as(userId)));
    }

    void awaitStatus(String expected) throws InterruptedException {
        long deadline = System.nanoTime() + 10_000_000_000L;
        while (!expected.equals(gradingStatus()) && System.nanoTime() < deadline) {
            Thread.sleep(50);
        }
        assertThat(gradingStatus()).isEqualTo(expected);
    }

    String gradingStatus() {
        return jdbc.queryForObject("SELECT grading_status FROM attempt_subjective_answers", String.class);
    }

    int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    long id(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    RequestPostProcessor as(long userId) {
        return user(new CustomUserDetail(User.builder()
                .id(userId)
                .username("user" + userId)
                .password("x")
                .build()));
    }
}
