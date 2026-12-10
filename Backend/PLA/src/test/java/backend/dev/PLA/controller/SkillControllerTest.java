package backend.dev.PLA.controller;

import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.ArgumentMatchers.eq;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import backend.dev.PLA.dto.request.Quiz.SkillRequest;
import backend.dev.PLA.dto.response.quiz.QuizFormatResponse;
import backend.dev.PLA.dto.response.quiz.SkillResponse;
import backend.dev.PLA.dto.response.quiz.TopicGroupResponse;
import backend.dev.PLA.dto.response.quiz.TopicResponse;
import backend.dev.PLA.entities.user.User;
import backend.dev.PLA.enums.Role;
import backend.dev.PLA.enums.TopicGroupType;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.security.CustomUserDetail;
import backend.dev.PLA.services.quiz.SkillService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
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
public class SkillControllerTest {
    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SkillService skillService;

    private final JsonMapper objectMapper = new JsonMapper();

    private CustomUserDetail customUserDetail;
    private CustomUserDetail normalUser;
    private SkillRequest request;
    private SkillResponse response;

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

        request = SkillRequest.builder()
                .name("Ngữ pháp")
                .code("GRAMMAR")
                .icon("book")
                .build();

        response = SkillResponse.builder()
                .id((short) 1)
                .name("Ngữ pháp")
                .code("GRAMMAR")
                .icon("book")
                .build();
    }

    // ===== GET /api/v1/skills =====

    @Test
    void getSkills_admin_returnsSkillGroupTopicTree() throws Exception {
        response.setTopicGroups(List.of(TopicGroupResponse.builder()
                .id(5L)
                .type(TopicGroupType.SITUATION)
                .name("Du lịch")
                .topics(List.of(TopicResponse.builder().id(10L).slug("airport").build()))
                .build()));
        Mockito.when(skillService.getSkills(true)).thenReturn(List.of(response));

        mockMvc.perform(get("/api/v1/skills").with(user(customUserDetail)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(1)))
                .andExpect(jsonPath("$.data[0].code").value("GRAMMAR"))
                .andExpect(jsonPath("$.data[0].name").value("Ngữ pháp"))
                .andExpect(jsonPath("$.data[0].topicGroups[0].id").value(5))
                .andExpect(jsonPath("$.data[0].topicGroups[0].topics[0].slug").value("airport"));
    }

    @Test
    void getSkills_normalUser_onlyActive() throws Exception {
        Mockito.when(skillService.getSkills(false)).thenReturn(List.of());

        mockMvc.perform(get("/api/v1/skills").with(user(normalUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(0)));

        Mockito.verify(skillService).getSkills(false);
    }

    @Test
    void getSkills_unauthenticated() throws Exception {
        mockMvc.perform(get("/api/v1/skills")).andExpect(status().isUnauthorized());

        Mockito.verify(skillService, Mockito.never()).getSkills(anyBoolean());
    }

    // ===== GET /api/v1/skills/{id} =====

    @Test
    void getSkill_success_returnsNestedGroupsAndTopics() throws Exception {
        TopicResponse topic = TopicResponse.builder()
                .id(10L)
                .slug("present-simple")
                .nameVi("Hiện tại đơn")
                .build();
        TopicGroupResponse group = TopicGroupResponse.builder()
                .id(3L)
                .type(TopicGroupType.GRAMMAR)
                .name("Thì hiện tại")
                .topics(List.of(topic))
                .build();
        response.setTopicGroups(List.of(group));
        Mockito.when(skillService.getSkillById((short) 1)).thenReturn(response);

        mockMvc.perform(get("/api/v1/skills/1").with(user(customUserDetail)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(1))
                .andExpect(jsonPath("$.data.topicGroups", hasSize(1)))
                .andExpect(jsonPath("$.data.topicGroups[0].name").value("Thì hiện tại"))
                .andExpect(jsonPath("$.data.topicGroups[0].type").value("GRAMMAR"))
                .andExpect(jsonPath("$.data.topicGroups[0].topics[0].slug").value("present-simple"));
    }

    @Test
    void getSkill_notFound() throws Exception {
        Mockito.when(skillService.getSkillById((short) 99)).thenThrow(new AppException(ErrorCode.SKILL_NOT_FOUND));

        mockMvc.perform(get("/api/v1/skills/99").with(user(customUserDetail)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCode.SKILL_NOT_FOUND.getCode()));
    }

    // ===== GET /api/v1/skills/{id}/formats =====

    @Test
    void getFormats_normalUser_success() throws Exception {
        Mockito.when(skillService.getFormats((short) 3))
                .thenReturn(List.of(
                        QuizFormatResponse.builder()
                                .id((short) 4)
                                .skillId((short) 3)
                                .code("MESSAGE")
                                .name("Tin nhắn")
                                .sortOrder(1)
                                .build(),
                        QuizFormatResponse.builder()
                                .id((short) 5)
                                .skillId((short) 3)
                                .code("EMAIL")
                                .name("Email")
                                .sortOrder(2)
                                .build()));

        mockMvc.perform(get("/api/v1/skills/3/formats").with(user(normalUser)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data", hasSize(2)))
                .andExpect(jsonPath("$.data[0].id").value(4))
                .andExpect(jsonPath("$.data[0].skillId").value(3))
                .andExpect(jsonPath("$.data[0].code").value("MESSAGE"))
                .andExpect(jsonPath("$.data[0].name").value("Tin nhắn"))
                .andExpect(jsonPath("$.data[0].sortOrder").value(1))
                .andExpect(jsonPath("$.data[1].code").value("EMAIL"));
    }

    @Test
    void getFormats_skillNotFound() throws Exception {
        Mockito.when(skillService.getFormats((short) 99)).thenThrow(new AppException(ErrorCode.SKILL_NOT_FOUND));

        mockMvc.perform(get("/api/v1/skills/99/formats").with(user(normalUser)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCode.SKILL_NOT_FOUND.getCode()));
    }

    @Test
    void getFormats_unauthenticated() throws Exception {
        mockMvc.perform(get("/api/v1/skills/3/formats")).andExpect(status().isUnauthorized());

        Mockito.verify(skillService, Mockito.never()).getFormats(anyShort());
    }

    // ===== POST /api/v1/skills =====

    @Test
    void createSkill_success() throws Exception {
        Mockito.when(skillService.saveSkill(any(SkillRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/v1/skills")
                        .with(user(customUserDetail))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(1))
                .andExpect(jsonPath("$.data.code").value("GRAMMAR"));
    }

    @Test
    void createSkill_invalidCode_badRequest() throws Exception {
        request.setCode("grammar");

        mockMvc.perform(post("/api/v1/skills")
                        .with(user(customUserDetail))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_INPUT.getCode()))
                .andExpect(jsonPath("$.errors.code").exists());

        Mockito.verify(skillService, Mockito.never()).saveSkill(any());
    }

    @Test
    void createSkill_missingRequiredFields_badRequest() throws Exception {
        mockMvc.perform(post("/api/v1/skills")
                        .with(user(customUserDetail))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists())
                .andExpect(jsonPath("$.errors.code").exists());

        Mockito.verify(skillService, Mockito.never()).saveSkill(any());
    }

    @Test
    void createSkill_codeExisted() throws Exception {
        Mockito.when(skillService.saveSkill(any(SkillRequest.class)))
                .thenThrow(new AppException(ErrorCode.SKILL_CODE_EXISTED));

        mockMvc.perform(post("/api/v1/skills")
                        .with(user(customUserDetail))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.SKILL_CODE_EXISTED.getCode()));
    }

    @Test
    void createSkill_unauthenticated() throws Exception {
        mockMvc.perform(post("/api/v1/skills")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized());

        Mockito.verify(skillService, Mockito.never()).saveSkill(any());
    }

    // ===== PUT /api/v1/skills/{id} =====

    @Test
    void updateSkill_success() throws Exception {
        Mockito.when(skillService.updateSkill(eq((short) 1), any(SkillRequest.class)))
                .thenReturn(response);

        mockMvc.perform(put("/api/v1/skills/1")
                        .with(user(customUserDetail))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(1));
    }

    @Test
    void updateSkill_nameTooLong_badRequest() throws Exception {
        request.setName("a".repeat(51));

        mockMvc.perform(put("/api/v1/skills/1")
                        .with(user(customUserDetail))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").exists());

        Mockito.verify(skillService, Mockito.never()).updateSkill(anyShort(), any());
    }

    @Test
    void updateSkill_notFound() throws Exception {
        Mockito.when(skillService.updateSkill(eq((short) 99), any(SkillRequest.class)))
                .thenThrow(new AppException(ErrorCode.SKILL_NOT_FOUND));

        mockMvc.perform(put("/api/v1/skills/99")
                        .with(user(customUserDetail))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCode.SKILL_NOT_FOUND.getCode()));
    }

    @Test
    void updateSkill_codeExisted() throws Exception {
        Mockito.when(skillService.updateSkill(eq((short) 1), any(SkillRequest.class)))
                .thenThrow(new AppException(ErrorCode.SKILL_CODE_EXISTED));

        mockMvc.perform(put("/api/v1/skills/1")
                        .with(user(customUserDetail))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.SKILL_CODE_EXISTED.getCode()));
    }

    // ===== DELETE /api/v1/skills/{id} =====

    @Test
    void deleteSkill_success() throws Exception {
        mockMvc.perform(delete("/api/v1/skills/1").with(user(customUserDetail))).andExpect(status().isOk());

        Mockito.verify(skillService).deleteSkill((short) 1);
    }

    @Test
    void deleteSkill_notFound() throws Exception {
        Mockito.when(skillService.deleteSkill((short) 99)).thenThrow(new AppException(ErrorCode.SKILL_NOT_FOUND));

        mockMvc.perform(delete("/api/v1/skills/99").with(user(customUserDetail)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value(ErrorCode.SKILL_NOT_FOUND.getCode()));
    }

    @Test
    void deleteSkill_inUse() throws Exception {
        Mockito.when(skillService.deleteSkill((short) 1)).thenThrow(new AppException(ErrorCode.SKILL_IN_USE));

        mockMvc.perform(delete("/api/v1/skills/1").with(user(customUserDetail)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value(ErrorCode.SKILL_IN_USE.getCode()));
    }

    // ===== Phân quyền: user thường không được ghi =====

    @Test
    void createSkill_notAdmin_forbidden() throws Exception {
        mockMvc.perform(post("/api/v1/skills")
                        .with(user(normalUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCESS_DENIED.getCode()));

        Mockito.verifyNoInteractions(skillService);
    }

    @Test
    void updateSkill_notAdmin_forbidden() throws Exception {
        mockMvc.perform(put("/api/v1/skills/1")
                        .with(user(normalUser))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCESS_DENIED.getCode()));

        Mockito.verifyNoInteractions(skillService);
    }

    @Test
    void deleteSkill_notAdmin_forbidden() throws Exception {
        mockMvc.perform(delete("/api/v1/skills/1").with(user(normalUser)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value(ErrorCode.ACCESS_DENIED.getCode()));

        Mockito.verifyNoInteractions(skillService);
    }
}
