package backend.dev.PLA.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import backend.dev.PLA.entities.user.User;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.repositories.user.UserRepository;
import backend.dev.PLA.security.CustomUserDetail;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.HashMap;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Đăng ký / cập nhật hồ sơ trùng username, email, SĐT phải trả ErrorCode trùng tương ứng, không trả 500. */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class UserControllerIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    // Spy repository thật: mặc định gọi DB, riêng case "cùng lúc" thì giả lập bước kiểm tra trùng bị lọt
    @MockitoSpyBean
    UserRepository userRepository;

    final ObjectMapper objectMapper = new ObjectMapper();

    long userA;

    @BeforeEach
    void resetData() {
        jdbc.execute("TRUNCATE users, topic_groups, flashcard RESTART IDENTITY CASCADE");
        userA = insertUser("userAAA", "a@gmail.com", "0900000001");
        insertUser("userBBB", "b@gmail.com", "0900000002");
    }

    @Nested
    class Signup {
        @Test
        void success() throws Exception {
            mockMvc.perform(json(post("/api/v1/users"), signup("newuser1", "new@gmail.com", "0900000009")))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.username").value("newuser1"));
        }

        @Test
        void duplicateUsername_returnsUserExisted() throws Exception {
            mockMvc.perform(json(post("/api/v1/users"), signup("userAAA", "new@gmail.com", "0900000009")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.USER_EXISTED.getCode()));
        }

        @Test
        void duplicateEmail_returnsEmailExisted() throws Exception {
            mockMvc.perform(json(post("/api/v1/users"), signup("newuser1", "a@gmail.com", "0900000009")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.EMAIL_EXISTED.getCode()));
            assertEquals(2, countUsers());
        }

        @Test
        void duplicatePhone_returnsPhoneExisted() throws Exception {
            mockMvc.perform(json(post("/api/v1/users"), signup("newuser1", "new@gmail.com", "0900000001")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.PHONE_EXISTED.getCode()));
            assertEquals(2, countUsers());
        }

        // 2 request cùng lúc: bước kiểm tra của cả hai đều thấy "chưa có", request sau bị UNIQUE của DB chặn
        @Test
        void concurrentDuplicateUsername_blockedByDb_returnsUserExisted() throws Exception {
            doReturn(false).when(userRepository).existsByUsername(any());

            mockMvc.perform(json(post("/api/v1/users"), signup("userAAA", "new@gmail.com", "0900000009")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.USER_EXISTED.getCode()));
        }

        @Test
        void concurrentDuplicateEmail_blockedByDb_returnsEmailExisted() throws Exception {
            doReturn(false).when(userRepository).existsByEmail(any());

            mockMvc.perform(json(post("/api/v1/users"), signup("newuser1", "a@gmail.com", "0900000009")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.EMAIL_EXISTED.getCode()));
        }

        @Test
        void concurrentDuplicatePhone_blockedByDb_returnsPhoneExisted() throws Exception {
            doReturn(false).when(userRepository).existsByPhoneNumber(any());

            mockMvc.perform(json(post("/api/v1/users"), signup("newuser1", "new@gmail.com", "0900000001")))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.PHONE_EXISTED.getCode()));
        }
    }

    @Nested
    class UpdateProfile {
        @Test
        void emailOfAnotherUser_returnsEmailExisted() throws Exception {
            mockMvc.perform(json(patch("/api/v1/users/me"), Map.of("email", "b@gmail.com"))
                            .with(asUserA()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.EMAIL_EXISTED.getCode()));
            assertEquals("a@gmail.com", column("email"));
        }

        @Test
        void phoneOfAnotherUser_returnsPhoneExisted() throws Exception {
            mockMvc.perform(json(patch("/api/v1/users/me"), Map.of("phoneNumber", "0900000002"))
                            .with(asUserA()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.PHONE_EXISTED.getCode()));
            assertEquals("0900000001", column("phone_number"));
        }

        @Test
        void ownEmailAndPhone_orNewOnes_success() throws Exception {
            mockMvc.perform(json(patch("/api/v1/users/me"), Map.of("email", "a@gmail.com", "phoneNumber", "0900000001"))
                            .with(asUserA()))
                    .andExpect(status().isOk());

            mockMvc.perform(json(
                                    patch("/api/v1/users/me"),
                                    Map.of("email", "a2@gmail.com", "phoneNumber", "0900000003"))
                            .with(asUserA()))
                    .andExpect(status().isOk());
            assertEquals("a2@gmail.com", column("email"));
            assertEquals("0900000003", column("phone_number"));
        }

        @Test
        void concurrentDuplicateEmail_blockedByDb_returnsEmailExisted() throws Exception {
            doReturn(false).when(userRepository).existsByEmailAndIdNot(any(), anyLong());

            mockMvc.perform(json(patch("/api/v1/users/me"), Map.of("email", "b@gmail.com"))
                            .with(asUserA()))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.EMAIL_EXISTED.getCode()));
            assertEquals("a@gmail.com", column("email"));
        }
    }

    // ===================== Helpers =====================

    Map<String, Object> signup(String username, String email, String phone) {
        Map<String, Object> body = new HashMap<>();
        body.put("username", username);
        body.put("password", "Passw0rd@");
        body.put("email", email);
        body.put("phoneNumber", phone);
        return body;
    }

    MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder builder, Object body) throws Exception {
        return builder.contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body));
    }

    RequestPostProcessor asUserA() {
        return user(new CustomUserDetail(
                User.builder().id(userA).username("userAAA").password("x").build()));
    }

    long insertUser(String username, String email, String phone) {
        return jdbc.queryForObject(
                "INSERT INTO users (username, password, email, phone_number) VALUES (?, 'x', ?, ?) RETURNING id",
                Long.class,
                username,
                email,
                phone);
    }

    long countUsers() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM users", Long.class);
    }

    String column(String name) {
        return jdbc.queryForObject("SELECT " + name + " FROM users WHERE id = ?", String.class, userA);
    }
}
