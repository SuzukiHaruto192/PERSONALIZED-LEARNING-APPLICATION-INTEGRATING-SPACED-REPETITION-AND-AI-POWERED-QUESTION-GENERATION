package backend.dev.PLA.controller;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import backend.dev.PLA.exceptions.ErrorCode;
import com.jayway.jsonpath.JsonPath;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * $.timestamp của response lỗi phải cùng định dạng (chuỗi ISO-8601) dù lỗi do tầng Security tự ghi (401
 * CustomAuthenticationEntryPoint, 403 CustomAccessDeniedHandler) hay do GlobalExceptionHandler (404). Gọi qua JWT thật
 * để request đi đúng filter chain của Security.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ErrorResponseTimestampIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    static final String PASSWORD = "Secret123@";
    static final String SKILL_BODY = "{\"name\":\"Từ vựng\",\"code\":\"VOCAB\",\"icon\":\"book\"}";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    String token;

    @BeforeEach
    void resetData() throws Exception {
        jdbc.execute("TRUNCATE users, token_expired RESTART IDENTITY CASCADE");
        jdbc.update("INSERT INTO users (username, password) VALUES ('normal', ?)", passwordEncoder.encode(PASSWORD));
        token = login();
    }

    @Test
    void unauthenticated401_timestampIsIsoString() throws Exception {
        ResultActions result = mockMvc.perform(get("/api/v1/quizzes"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHENTICATED.getCode()))
                .andExpect(jsonPath("$.path").value("/api/v1/quizzes"));
        assertIsoTimestamp("401", result);
    }

    @Test
    void accessDenied403_timestampIsIsoString() throws Exception {
        ResultActions result = mockMvc.perform(post("/api/v1/skills")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SKILL_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCESS_DENIED.getCode()))
                .andExpect(jsonPath("$.path").value("/api/v1/skills"));
        assertIsoTimestamp("403", result);
    }

    @Test
    void notFound404_timestampIsIsoString() throws Exception {
        ResultActions result = mockMvc.perform(get("/api/v1/quizzes/999999").header("Authorization", "Bearer " + token))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCode.QUIZ_NOT_FOUND.getCode()));
        assertIsoTimestamp("404", result);
    }

    // ===================== Helpers =====================

    private void assertIsoTimestamp(String label, ResultActions result) throws Exception {
        String body = result.andReturn().getResponse().getContentAsString();
        // In ra để đối chiếu JSON thực tế khi test lỗi
        System.out.println("[timestamp-check " + label + "] " + body);
        result.andExpect(jsonPath("$.timestamp").isString());
        String timestamp = JsonPath.read(body, "$.timestamp");
        assertThatCode(() -> Instant.parse(timestamp)).doesNotThrowAnyException();
    }

    private String login() throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"normal\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return JsonPath.read(body, "$.data.accessToken");
    }
}
