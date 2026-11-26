package backend.dev.PLA.controller;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import backend.dev.PLA.entities.user.User;
import backend.dev.PLA.enums.Role;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.security.CustomUserDetail;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Topic đã tắt (is_active = false) bị ẩn với user thường ở mọi API đọc topic, ADMIN vẫn thấy để bật lại. Chạy trên
 * Postgres thật để kiểm tra luôn các câu JPQL lọc is_active.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class TopicActiveIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    long readingId;
    long groupId;
    long activeTopic;
    long inactiveTopic;

    @BeforeEach
    void resetData() {
        jdbc.execute("TRUNCATE users, topic_groups, flashcard RESTART IDENTITY CASCADE");
        readingId = jdbc.queryForObject("SELECT id FROM skills WHERE code = 'READING'", Long.class);
        groupId = jdbc.queryForObject(
                "INSERT INTO topic_groups (type, name) VALUES ('SITUATION', 'Daily life') RETURNING id", Long.class);
        activeTopic = insertTopic("travel", true);
        inactiveTopic = insertTopic("food", false);
    }

    @Nested
    class NormalUser {
        @Test
        void listTopics_onlyActive() throws Exception {
            mockMvc.perform(get("/api/v1/topics").with(as(Role.USER)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(1)))
                    .andExpect(jsonPath("$.data[0].slug").value("travel"));
        }

        @Test
        void topicDetail_inactive_returnsNotFound_active_returnsTopic() throws Exception {
            mockMvc.perform(get("/api/v1/topics/{id}", inactiveTopic).with(as(Role.USER)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.TOPIC_NOT_FOUND.getCode()));

            mockMvc.perform(get("/api/v1/topics/{id}", activeTopic).with(as(Role.USER)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.slug").value("travel"));
        }

        @Test
        void topicsOfGroup_onlyActive() throws Exception {
            mockMvc.perform(get("/api/v1/topic-groups/{id}/topics", groupId).with(as(Role.USER)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(1)))
                    .andExpect(jsonPath("$.data[0].slug").value("travel"));
        }

        @Test
        void skillDetail_hidesInactiveTopics() throws Exception {
            mockMvc.perform(get("/api/v1/skills/{id}", readingId).with(as(Role.USER)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.topicGroups[*].topics[*].slug").value(containsInAnyOrder("travel")));
        }
    }

    @Nested
    class Admin {
        @Test
        void listTopics_includesInactive() throws Exception {
            mockMvc.perform(get("/api/v1/topics").with(as(Role.ADMIN)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].slug").value(containsInAnyOrder("travel", "food")));
        }

        @Test
        void topicDetail_inactive_stillVisible() throws Exception {
            mockMvc.perform(get("/api/v1/topics/{id}", inactiveTopic).with(as(Role.ADMIN)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.slug").value("food"))
                    .andExpect(jsonPath("$.data.isActive").value(false));
        }

        @Test
        void topicsOfGroup_includesInactive() throws Exception {
            mockMvc.perform(get("/api/v1/topic-groups/{id}/topics", groupId).with(as(Role.ADMIN)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[*].slug").value(containsInAnyOrder("travel", "food")));
        }
    }

    // ===================== Helpers =====================

    RequestPostProcessor as(Role role) {
        return user(new CustomUserDetail(User.builder()
                .id(1L)
                .username(role.name().toLowerCase())
                .password("x")
                .role(role)
                .build()));
    }

    long insertTopic(String slug, boolean active) {
        long topic = jdbc.queryForObject(
                "INSERT INTO topics (group_id, slug, name_vi, is_active) VALUES (?, ?, ?, ?) RETURNING id",
                Long.class,
                groupId,
                slug,
                slug,
                active);
        jdbc.update("INSERT INTO skill_topics (skill_id, topic_id) VALUES (?, ?)", readingId, topic);
        return topic;
    }
}
