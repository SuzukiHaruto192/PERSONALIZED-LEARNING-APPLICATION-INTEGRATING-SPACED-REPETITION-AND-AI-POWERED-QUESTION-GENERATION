package backend.dev.PLA.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import backend.dev.PLA.exceptions.ErrorCode;
import com.nimbusds.jwt.SignedJWT;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * POST /api/v1/auth/logout qua JWT thật: bắt buộc access token hợp lệ, đưa jti vào blacklist; nếu gửi kèm
 * refresh token thì thu hồi cả family của phiên đó (các phiên khác không bị ảnh hưởng).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class LogoutIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    static final String USERNAME = "logout_user";
    static final String PASSWORD = "Secret123@";

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwordEncoder;

    final JsonMapper objectMapper = new JsonMapper();

    @BeforeEach
    void resetData() {
        jdbc.execute("TRUNCATE users, token_expired, refresh_tokens RESTART IDENTITY CASCADE");
        jdbc.update("INSERT INTO users (username, password) VALUES (?, ?)", USERNAME, passwordEncoder.encode(PASSWORD));
    }

    @Test
    void logoutWithRefreshToken_blacklistsAccessToken_andRevokesSession() throws Exception {
        Tokens tokens = login();

        logout(tokens.accessToken(), refreshBody(tokens.refreshToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("ok"));

        assertThat(isBlacklisted(tokens.accessToken())).isTrue();
        assertThat(activeRefreshTokenCount()).isZero();
        callProtectedApi(tokens.accessToken())
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHENTICATED.getCode()));
        refresh(tokens.refreshToken()).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutWithoutBody_onlyBlacklistsAccessToken_refreshTokenStillWorks() throws Exception {
        Tokens tokens = login();

        logout(tokens.accessToken(), null).andExpect(status().isOk());

        assertThat(isBlacklisted(tokens.accessToken())).isTrue();
        callProtectedApi(tokens.accessToken()).andExpect(status().isUnauthorized());
        refresh(tokens.refreshToken()).andExpect(status().isOk());
    }

    @Test
    void logoutWithoutAuthorization_returns401_andRevokesNothing() throws Exception {
        Tokens tokens = login();

        logout(null, refreshBody(tokens.refreshToken()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHENTICATED.getCode()));

        assertThat(activeRefreshTokenCount()).isEqualTo(1);
        refresh(tokens.refreshToken()).andExpect(status().isOk());
    }

    @Test
    void logoutWithInvalidAccessToken_returns401() throws Exception {
        Tokens tokens = login();

        logout("not-a-jwt", refreshBody(tokens.refreshToken())).andExpect(status().isUnauthorized());

        assertThat(activeRefreshTokenCount()).isEqualTo(1);
    }

    @Test
    void logoutTwiceWithSameAccessToken_secondCallReturns401() throws Exception {
        Tokens tokens = login();

        logout(tokens.accessToken(), null).andExpect(status().isOk());
        logout(tokens.accessToken(), null)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value(ErrorCode.UNAUTHENTICATED.getCode()));
    }

    @Test
    void logout_onlyRevokesSessionOfGivenRefreshToken() throws Exception {
        Tokens phone = login();
        Tokens laptop = login();

        logout(phone.accessToken(), refreshBody(phone.refreshToken())).andExpect(status().isOk());

        refresh(phone.refreshToken()).andExpect(status().isUnauthorized());
        refresh(laptop.refreshToken()).andExpect(status().isOk());
        callProtectedApi(laptop.accessToken()).andExpect(status().isOk());
    }

    @Test
    void logoutWithAlreadyRotatedRefreshToken_stillRevokesWholeFamily() throws Exception {
        Tokens first = login();
        Tokens rotated = readTokens(refresh(first.refreshToken())
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString());

        // Gửi refresh token cũ (đã xoay): family vẫn phải bị thu hồi, kể cả token mới nhất.
        logout(rotated.accessToken(), refreshBody(first.refreshToken())).andExpect(status().isOk());

        assertThat(activeRefreshTokenCount()).isZero();
        refresh(rotated.refreshToken()).andExpect(status().isUnauthorized());
    }

    @Test
    void logoutWithUnknownRefreshToken_returns200_andKeepsRealSession() throws Exception {
        Tokens tokens = login();

        logout(tokens.accessToken(), refreshBody("unknown-refresh-token")).andExpect(status().isOk());

        assertThat(isBlacklisted(tokens.accessToken())).isTrue();
        refresh(tokens.refreshToken()).andExpect(status().isOk());
    }

    // ===================== helpers =====================

    private Tokens login() throws Exception {
        String body = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"" + USERNAME + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        return readTokens(body);
    }

    private ResultActions logout(String accessToken, String body) throws Exception {
        var request = post("/api/v1/auth/logout");
        if (accessToken != null) {
            request.header("Authorization", "Bearer " + accessToken);
        }
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mockMvc.perform(request);
    }

    private ResultActions refresh(String refreshToken) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content(refreshBody(refreshToken)));
    }

    private ResultActions callProtectedApi(String accessToken) throws Exception {
        return mockMvc.perform(get("/api/v1/skills").header("Authorization", "Bearer " + accessToken));
    }

    private boolean isBlacklisted(String accessToken) throws Exception {
        String jti = SignedJWT.parse(accessToken).getJWTClaimsSet().getJWTID();
        return Boolean.TRUE.equals(
                jdbc.queryForObject("SELECT EXISTS (SELECT 1 FROM token_expired WHERE id = ?)", Boolean.class, jti));
    }

    private int activeRefreshTokenCount() {
        Integer count =
                jdbc.queryForObject("SELECT COUNT(*) FROM refresh_tokens WHERE revoked_at IS NULL", Integer.class);
        return count == null ? 0 : count;
    }

    private Tokens readTokens(String responseBody) {
        JsonNode data = objectMapper.readTree(responseBody).get("data");
        return new Tokens(
                data.get("accessToken").asString(), data.get("refreshToken").asString());
    }

    private static String refreshBody(String refreshToken) {
        return "{\"refreshToken\":\"" + refreshToken + "\"}";
    }

    private record Tokens(String accessToken, String refreshToken) {}
}
