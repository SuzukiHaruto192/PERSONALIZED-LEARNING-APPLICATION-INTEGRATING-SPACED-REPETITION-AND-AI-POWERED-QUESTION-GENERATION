package backend.dev.PLA.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import backend.dev.PLA.dto.request.Quiz.TopicGroupRequest;
import backend.dev.PLA.dto.request.Quiz.UpdateTopicGroupRequest;
import backend.dev.PLA.dto.response.quiz.TopicGroupResponse;
import backend.dev.PLA.dto.response.quiz.TopicResponse;
import backend.dev.PLA.entities.user.User;
import backend.dev.PLA.enums.Role;
import backend.dev.PLA.enums.TopicGroupType;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.security.CustomUserDetail;
import backend.dev.PLA.services.quiz.TopicGroupService;
import backend.dev.PLA.services.quiz.TopicService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
public class TopicGroupControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private TopicGroupService topicGroupService;

    @MockitoBean
    private TopicService topicService;

    private final JsonMapper objectMapper = new JsonMapper();

    private CustomUserDetail customUserDetail;
    private CustomUserDetail normalUser;

    @BeforeEach
    void initData() {
        // Các endpoint ghi chỉ dành cho ADMIN nên user mặc định trong test là admin.
        customUserDetail = new CustomUserDetail(User.builder()
                .id(1L)
                .username("test")
                .password("123456")
                .role(Role.ADMIN)
                .build());
        normalUser = new CustomUserDetail(
                User.builder().id(2L).username("normal").password("123456").build());
    }

    // ===== GET /api/v1/topic-groups =====

    @Test
    void getTopicGroups_admin_returnsGroupsWithTopics() throws Exception {
        TopicGroupResponse groupResponse = TopicGroupResponse.builder()
                .id(5L)
                .type(TopicGroupType.SITUATION)
                .name("Du lịch")
                .orderBy(1)
                .topics(List.of(
                        TopicResponse.builder().id(1L).slug("airport").build(),
                        TopicResponse.builder().id(2L).slug("hotel").build()))
                .build();
        Mockito.when(topicGroupService.getTopicGroup(true)).thenReturn(List.of(groupResponse));

        mockMvc.perform(get("/api/v1/topic-groups").with(user(customUserDetail)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].id").value(5))
                .andExpect(jsonPath("$.data[0].name").value("Du lịch"))
                .andExpect(jsonPath("$.data[0].topics", hasSize(2)))
                .andExpect(jsonPath("$.data[0].topics[0].slug").value("airport"))
                .andExpect(jsonPath("$.data[0].topics[1].slug").value("hotel"));
    }

    @Test
    void getTopicGroups_normalUser_onlyActive() throws Exception {
        Mockito.when(topicGroupService.getTopicGroup(false)).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/topic-groups").with(user(normalUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));

        Mockito.verify(topicGroupService).getTopicGroup(false);
    }

    @Test
    void getTopicGroups_unauthenticated() throws Exception {
        mockMvc.perform(get("/api/v1/topic-groups")).andExpect(status().isUnauthorized());

        Mockito.verify(topicGroupService, Mockito.never()).getTopicGroup(anyBoolean());
    }

    // ===== GET /api/v1/topic-groups/{id}/topics =====

    @Test
    void getTopicsByGroup_success() throws Exception {
        TopicResponse topic =
                TopicResponse.builder().id(1L).slug("airport").nameVi("Sân bay").build();
        Mockito.when(topicService.getTopicsByGroup(5L, true)).thenReturn(List.of(topic));

        mockMvc.perform(get("/api/v1/topic-groups/5/topics").with(user(customUserDetail)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].id").value(1))
                .andExpect(jsonPath("$.data[0].slug").value("airport"));
    }

    @Test
    void getTopicsByGroup_groupNotFound() throws Exception {
        Mockito.when(topicService.getTopicsByGroup(99L, true))
                .thenThrow(new AppException(ErrorCode.TOPIC_GROUP_NOT_FOUND));

        mockMvc.perform(get("/api/v1/topic-groups/99/topics").with(user(customUserDetail)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCode.TOPIC_GROUP_NOT_FOUND.getCode()));
    }

    @Test
    void getTopicsByGroup_unauthenticated() throws Exception {
        mockMvc.perform(get("/api/v1/topic-groups/5/topics")).andExpect(status().isUnauthorized());

        Mockito.verify(topicService, Mockito.never()).getTopicsByGroup(anyLong(), anyBoolean());
    }

    @Test
    void getTopicsByGroup_normalUser_onlyActive() throws Exception {
        Mockito.when(topicService.getTopicsByGroup(5L, false)).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/topic-groups/5/topics").with(user(normalUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));

        Mockito.verify(topicService).getTopicsByGroup(5L, false);
    }

    // ===== PATCH /api/v1/topic-groups/{id} =====

    @Test
    void updateTopicGroup_success() throws Exception {
        UpdateTopicGroupRequest request =
                UpdateTopicGroupRequest.builder().icon("bus").build();
        TopicGroupResponse response = TopicGroupResponse.builder()
                .id(5L)
                .type(TopicGroupType.SITUATION)
                .name("Du lịch")
                .icon("bus")
                .orderBy(1)
                .build();
        Mockito.when(topicGroupService.updateTopicGroup(eq(5L), any(UpdateTopicGroupRequest.class)))
                .thenReturn(response);

        mockMvc.perform(patch("/api/v1/topic-groups/5")
                        .with(user(customUserDetail))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(5))
                .andExpect(jsonPath("$.data.icon").value("bus"))
                .andExpect(jsonPath("$.data.name").value("Du lịch"));
    }

    @Test
    void updateTopicGroup_blankName_badRequest() throws Exception {
        mockMvc.perform(patch("/api/v1/topic-groups/5")
                        .with(user(customUserDetail))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"   \"}"))
                .andExpect(status().isBadRequest());

        Mockito.verify(topicGroupService, Mockito.never()).updateTopicGroup(anyLong(), any());
    }

    @Test
    void updateTopicGroup_notFound() throws Exception {
        Mockito.when(topicGroupService.updateTopicGroup(eq(99L), any(UpdateTopicGroupRequest.class)))
                .thenThrow(new AppException(ErrorCode.TOPIC_GROUP_NOT_FOUND));

        mockMvc.perform(patch("/api/v1/topic-groups/99")
                        .with(user(customUserDetail))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ẩm thực\"}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCode.TOPIC_GROUP_NOT_FOUND.getCode()));
    }

    @Test
    void updateTopicGroup_duplicate() throws Exception {
        Mockito.when(topicGroupService.updateTopicGroup(eq(5L), any(UpdateTopicGroupRequest.class)))
                .thenThrow(new AppException(ErrorCode.TOPIC_GROUP_EXISTED));

        mockMvc.perform(patch("/api/v1/topic-groups/5")
                        .with(user(customUserDetail))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ẩm thực\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.TOPIC_GROUP_EXISTED.getCode()));
    }

    // ===== POST /api/v1/topic-groups =====

    @Test
    void createTopicGroup_success_readsJsonBody() throws Exception {
        TopicGroupRequest request = TopicGroupRequest.builder()
                .type(TopicGroupType.SITUATION)
                .name("Du lịch")
                .icon("plane")
                .sortOrder(1)
                .build();
        TopicGroupResponse response = TopicGroupResponse.builder()
                .id(5L)
                .type(TopicGroupType.SITUATION)
                .name("Du lịch")
                .icon("plane")
                .orderBy(1)
                .build();
        Mockito.when(topicGroupService.createTopicGroup(any(TopicGroupRequest.class)))
                .thenReturn(response);

        mockMvc.perform(post("/api/v1/topic-groups")
                        .with(user(customUserDetail))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.id").value(5))
                .andExpect(jsonPath("$.data.name").value("Du lịch"));

        ArgumentCaptor<TopicGroupRequest> captor = ArgumentCaptor.forClass(TopicGroupRequest.class);
        Mockito.verify(topicGroupService).createTopicGroup(captor.capture());
        org.junit.jupiter.api.Assertions.assertEquals(
                "Du lịch", captor.getValue().getName());
        org.junit.jupiter.api.Assertions.assertEquals(
                TopicGroupType.SITUATION, captor.getValue().getType());
    }

    @Test
    void createTopicGroup_missingFields_badRequest() throws Exception {
        mockMvc.perform(post("/api/v1/topic-groups")
                        .with(user(customUserDetail))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.type").exists())
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.sortOrder").exists());

        Mockito.verify(topicGroupService, Mockito.never()).createTopicGroup(any());
    }

    @Test
    void createTopicGroup_duplicate() throws Exception {
        Mockito.when(topicGroupService.createTopicGroup(any(TopicGroupRequest.class)))
                .thenThrow(new AppException(ErrorCode.TOPIC_GROUP_EXISTED));

        mockMvc.perform(post("/api/v1/topic-groups")
                        .with(user(customUserDetail))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"SITUATION\",\"name\":\"Du lịch\",\"sortOrder\":1}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.TOPIC_GROUP_EXISTED.getCode()));
    }

    // ===== DELETE /api/v1/topic-groups/{id} =====

    @Test
    void deleteTopicGroup_success_usesPathVariable() throws Exception {
        mockMvc.perform(delete("/api/v1/topic-groups/5").with(user(customUserDetail)))
                .andExpect(status().isOk());

        Mockito.verify(topicGroupService).DeleteTopicGroup(5L);
    }

    @Test
    void deleteTopicGroup_stillHasTopics() throws Exception {
        Mockito.when(topicGroupService.DeleteTopicGroup(5L)).thenThrow(new AppException(ErrorCode.TOPIC_GROUP_IN_USE));

        mockMvc.perform(delete("/api/v1/topic-groups/5").with(user(customUserDetail)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.TOPIC_GROUP_IN_USE.getCode()));
    }

    // ===== Phân quyền: user thường không được ghi =====

    @Test
    void createTopicGroup_notAdmin_forbidden() throws Exception {
        TopicGroupRequest groupRequest = TopicGroupRequest.builder()
                .type(TopicGroupType.SITUATION)
                .name("Du lịch")
                .icon("plane")
                .sortOrder(1)
                .build();
        mockMvc.perform(post("/api/v1/topic-groups")
                        .with(user(normalUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(groupRequest)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCESS_DENIED.getCode()));

        Mockito.verifyNoInteractions(topicGroupService);
    }

    @Test
    void updateTopicGroup_notAdmin_forbidden() throws Exception {
        UpdateTopicGroupRequest updateRequest =
                UpdateTopicGroupRequest.builder().icon("bus").build();
        mockMvc.perform(patch("/api/v1/topic-groups/5")
                        .with(user(normalUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateRequest)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCESS_DENIED.getCode()));

        Mockito.verifyNoInteractions(topicGroupService);
    }

    @Test
    void deleteTopicGroup_notAdmin_forbidden() throws Exception {
        mockMvc.perform(delete("/api/v1/topic-groups/5").with(user(normalUser)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCESS_DENIED.getCode()));

        Mockito.verifyNoInteractions(topicGroupService);
    }
}
