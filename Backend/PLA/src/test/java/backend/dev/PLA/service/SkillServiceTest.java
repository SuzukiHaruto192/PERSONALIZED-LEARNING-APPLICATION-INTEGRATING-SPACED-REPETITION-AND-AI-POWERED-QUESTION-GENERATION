package backend.dev.PLA.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyShort;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import backend.dev.PLA.dto.request.Quiz.SkillRequest;
import backend.dev.PLA.dto.response.quiz.QuizFormatResponse;
import backend.dev.PLA.dto.response.quiz.SkillResponse;
import backend.dev.PLA.dto.response.quiz.TopicGroupResponse;
import backend.dev.PLA.entities.quiz.QuizFormat;
import backend.dev.PLA.entities.quiz.Skill;
import backend.dev.PLA.entities.quiz.Topic;
import backend.dev.PLA.entities.quiz.TopicGroup;
import backend.dev.PLA.enums.TopicGroupType;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.repositories.quiz.QuizFormatRepository;
import backend.dev.PLA.repositories.quiz.SkillRepository;
import backend.dev.PLA.repositories.quiz.TopicRepository;
import backend.dev.PLA.services.quiz.SkillService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
public class SkillServiceTest {
    @Mock
    SkillRepository skillRepository;

    @Mock
    TopicRepository topicRepository;

    @Mock
    QuizFormatRepository quizFormatRepository;

    @InjectMocks
    SkillService skillService;

    private Skill grammar;
    private Skill vocab;
    private SkillRequest request;

    @BeforeEach
    void initData() {
        grammar = Skill.builder()
                .id((short) 1)
                .code("GRAMMAR")
                .name("Ngữ pháp")
                .icon("book")
                .build();
        vocab = Skill.builder().id((short) 2).code("VOCAB").name("Từ vựng").build();

        request = SkillRequest.builder()
                .name("  Nghe  ")
                .code("  LISTENING ")
                .icon("  headphone  ")
                .build();
    }

    // ===== getSkills =====

    private Topic topic(long id, TopicGroup group, String slug, int sortOrder, boolean active) {
        return Topic.builder()
                .id(id)
                .group(group)
                .slug(slug)
                .nameVi(slug)
                .sortOrder(sortOrder)
                .isActive(active)
                .build();
    }

    @Test
    void getSkills_normalUser_buildsGroupTopicTree_onlyActive_sorted() {
        TopicGroup travel = TopicGroup.builder()
                .id(5L)
                .type(TopicGroupType.SITUATION)
                .name("Du lịch")
                .sortOrder(1)
                .build();
        TopicGroup tense = TopicGroup.builder()
                .id(3L)
                .type(TopicGroupType.GRAMMAR)
                .name("Thì hiện tại")
                .sortOrder(2)
                .build();
        // Set từ DB không có thứ tự → service sắp theo group rồi topic
        grammar.getTopics()
                .addAll(List.of(
                        topic(12L, tense, "present-simple", 0, true),
                        topic(11L, travel, "hotel", 2, true),
                        topic(13L, travel, "taxi", 1, false),
                        topic(10L, travel, "airport", 1, true)));
        when(skillRepository.findAllByOrderByIdAsc()).thenReturn(List.of(grammar, vocab));

        List<SkillResponse> response = skillService.getSkills(false);

        assertEquals(
                List.of("GRAMMAR", "VOCAB"),
                response.stream().map(SkillResponse::getCode).toList());
        assertEquals("Ngữ pháp", response.get(0).getName());
        assertEquals("book", response.get(0).getIcon());

        List<TopicGroupResponse> groups = response.get(0).getTopicGroups();
        assertEquals(
                List.of(5L, 3L), groups.stream().map(TopicGroupResponse::getId).toList());
        assertEquals("Du lịch", groups.get(0).getName());
        assertEquals(
                List.of("airport", "hotel"),
                groups.get(0).getTopics().stream().map(t -> t.getSlug()).toList());
        assertEquals(
                List.of("present-simple"),
                groups.get(1).getTopics().stream().map(t -> t.getSlug()).toList());

        // skill chưa có topic vẫn có mặt với topicGroups rỗng
        assertTrue(response.get(1).getTopicGroups().isEmpty());
    }

    @Test
    void getSkills_admin_includesInactiveTopics() {
        TopicGroup travel = TopicGroup.builder()
                .id(5L)
                .type(TopicGroupType.SITUATION)
                .name("Du lịch")
                .sortOrder(1)
                .build();
        grammar.getTopics()
                .addAll(List.of(topic(10L, travel, "airport", 1, true), topic(13L, travel, "taxi", 1, false)));
        when(skillRepository.findAllByOrderByIdAsc()).thenReturn(List.of(grammar));

        List<SkillResponse> response = skillService.getSkills(true);

        assertEquals(
                List.of("airport", "taxi"),
                response.get(0).getTopicGroups().get(0).getTopics().stream()
                        .map(t -> t.getSlug())
                        .toList());
    }

    @Test
    void getSkills_skillWithOnlyInactiveTopics_normalUser_emptyGroups() {
        TopicGroup travel =
                TopicGroup.builder().id(5L).name("Du lịch").sortOrder(1).build();
        grammar.getTopics().add(topic(13L, travel, "taxi", 1, false));
        when(skillRepository.findAllByOrderByIdAsc()).thenReturn(List.of(grammar));

        assertTrue(skillService.getSkills(false).get(0).getTopicGroups().isEmpty());
    }

    @Test
    void getSkills_empty() {
        when(skillRepository.findAllByOrderByIdAsc()).thenReturn(List.of());

        assertTrue(skillService.getSkills(false).isEmpty());
    }

    // ===== getSkillById =====

    @Test
    void getSkillById_groupsTopicsByGroupKeepingQueryOrder() {
        TopicGroup travel = TopicGroup.builder()
                .id(5L)
                .type(TopicGroupType.SITUATION)
                .name("Du lịch")
                .sortOrder(1)
                .build();
        TopicGroup tense = TopicGroup.builder()
                .id(3L)
                .type(TopicGroupType.GRAMMAR)
                .name("Thì hiện tại")
                .sortOrder(2)
                .build();
        Topic airport = Topic.builder()
                .id(10L)
                .group(travel)
                .slug("airport")
                .nameVi("Sân bay")
                .build();
        Topic hotel = Topic.builder()
                .id(11L)
                .group(travel)
                .slug("hotel")
                .nameVi("Khách sạn")
                .build();
        Topic simple = Topic.builder()
                .id(12L)
                .group(tense)
                .slug("present-simple")
                .nameVi("Hiện tại đơn")
                .build();
        airport.getSkills().add(grammar);

        when(skillRepository.findById((short) 1)).thenReturn(Optional.of(grammar));
        // repository đã sắp xếp theo group.sortOrder, group.id, topic.sortOrder
        when(topicRepository.findActiveBySkillIdWithGroup((short) 1)).thenReturn(List.of(airport, hotel, simple));

        SkillResponse response = skillService.getSkillById((short) 1);

        assertEquals((short) 1, response.getId());
        assertEquals("GRAMMAR", response.getCode());

        List<TopicGroupResponse> groups = response.getTopicGroups();
        assertEquals(2, groups.size());

        assertEquals(5L, groups.get(0).getId());
        assertEquals("Du lịch", groups.get(0).getName());
        assertEquals(TopicGroupType.SITUATION, groups.get(0).getType());
        assertEquals(
                List.of("airport", "hotel"),
                groups.get(0).getTopics().stream().map(t -> t.getSlug()).toList());

        assertEquals(3L, groups.get(1).getId());
        assertEquals(
                List.of("present-simple"),
                groups.get(1).getTopics().stream().map(t -> t.getSlug()).toList());
    }

    @Test
    void getSkillById_withoutTopics_returnsEmptyGroups() {
        when(skillRepository.findById((short) 1)).thenReturn(Optional.of(grammar));
        when(topicRepository.findActiveBySkillIdWithGroup((short) 1)).thenReturn(List.of());

        SkillResponse response = skillService.getSkillById((short) 1);

        assertEquals("GRAMMAR", response.getCode());
        assertTrue(response.getTopicGroups().isEmpty());
    }

    @Test
    void getSkillById_notFound() {
        when(skillRepository.findById((short) 99)).thenReturn(Optional.empty());

        AppException ex = assertThrows(AppException.class, () -> skillService.getSkillById((short) 99));

        assertEquals(ErrorCode.SKILL_NOT_FOUND, ex.getErrorCode());
        verify(topicRepository, never()).findActiveBySkillIdWithGroup(anyShort());
    }

    // ===== saveSkill =====

    @Test
    void saveSkill_success_trimsFields() {
        when(skillRepository.existsByCode("LISTENING")).thenReturn(false);
        when(skillRepository.saveAndFlush(any(Skill.class))).thenAnswer(inv -> {
            Skill s = inv.getArgument(0);
            s.setId((short) 3);
            return s;
        });

        SkillResponse response = skillService.saveSkill(request);

        ArgumentCaptor<Skill> captor = ArgumentCaptor.forClass(Skill.class);
        verify(skillRepository).saveAndFlush(captor.capture());
        Skill saved = captor.getValue();
        assertEquals("Nghe", saved.getName());
        assertEquals("LISTENING", saved.getCode());
        assertEquals("headphone", saved.getIcon());

        assertEquals((short) 3, response.getId());
        assertEquals("LISTENING", response.getCode());
        assertEquals("Nghe", response.getName());
    }

    @Test
    void saveSkill_nullIcon_isAllowed() {
        request.setIcon(null);
        when(skillRepository.existsByCode("LISTENING")).thenReturn(false);
        when(skillRepository.saveAndFlush(any(Skill.class))).thenAnswer(inv -> inv.getArgument(0));

        SkillResponse response = skillService.saveSkill(request);

        assertNull(response.getIcon());
    }

    @Test
    void saveSkill_codeExisted() {
        when(skillRepository.existsByCode("LISTENING")).thenReturn(true);

        AppException ex = assertThrows(AppException.class, () -> skillService.saveSkill(request));

        assertEquals(ErrorCode.SKILL_CODE_EXISTED, ex.getErrorCode());
        verify(skillRepository, never()).saveAndFlush(any());
    }

    @Test
    void saveSkill_uniqueConstraintRace_mapsToCodeExisted() {
        when(skillRepository.existsByCode("LISTENING")).thenReturn(false);
        when(skillRepository.saveAndFlush(any(Skill.class))).thenThrow(new DataIntegrityViolationException("uk"));

        AppException ex = assertThrows(AppException.class, () -> skillService.saveSkill(request));

        assertEquals(ErrorCode.SKILL_CODE_EXISTED, ex.getErrorCode());
    }

    // ===== updateSkill =====

    @Test
    void updateSkill_success() {
        when(skillRepository.findById((short) 1)).thenReturn(Optional.of(grammar));
        when(skillRepository.existsByCodeAndIdNot("LISTENING", (short) 1)).thenReturn(false);
        when(skillRepository.saveAndFlush(grammar)).thenReturn(grammar);

        SkillResponse response = skillService.updateSkill((short) 1, request);

        assertEquals("Nghe", grammar.getName());
        assertEquals("LISTENING", grammar.getCode());
        assertEquals("headphone", grammar.getIcon());
        assertEquals((short) 1, response.getId());
        assertEquals("LISTENING", response.getCode());
    }

    @Test
    void updateSkill_keepSameCode_success() {
        request.setCode("GRAMMAR");
        when(skillRepository.findById((short) 1)).thenReturn(Optional.of(grammar));
        when(skillRepository.existsByCodeAndIdNot("GRAMMAR", (short) 1)).thenReturn(false);
        when(skillRepository.saveAndFlush(grammar)).thenReturn(grammar);

        SkillResponse response = skillService.updateSkill((short) 1, request);

        assertEquals("GRAMMAR", response.getCode());
        assertEquals("Nghe", response.getName());
    }

    @Test
    void updateSkill_nullIcon_clearsIcon() {
        request.setIcon(null);
        when(skillRepository.findById((short) 1)).thenReturn(Optional.of(grammar));
        when(skillRepository.existsByCodeAndIdNot("LISTENING", (short) 1)).thenReturn(false);
        when(skillRepository.saveAndFlush(grammar)).thenReturn(grammar);

        skillService.updateSkill((short) 1, request);

        assertNull(grammar.getIcon());
    }

    @Test
    void updateSkill_notFound() {
        when(skillRepository.findById((short) 99)).thenReturn(Optional.empty());

        AppException ex = assertThrows(AppException.class, () -> skillService.updateSkill((short) 99, request));

        assertEquals(ErrorCode.SKILL_NOT_FOUND, ex.getErrorCode());
        verify(skillRepository, never()).saveAndFlush(any());
    }

    @Test
    void updateSkill_codeUsedByOtherSkill() {
        request.setCode("VOCAB");
        when(skillRepository.findById((short) 1)).thenReturn(Optional.of(grammar));
        when(skillRepository.existsByCodeAndIdNot("VOCAB", (short) 1)).thenReturn(true);

        AppException ex = assertThrows(AppException.class, () -> skillService.updateSkill((short) 1, request));

        assertEquals(ErrorCode.SKILL_CODE_EXISTED, ex.getErrorCode());
        assertEquals("GRAMMAR", grammar.getCode());
        verify(skillRepository, never()).saveAndFlush(any());
    }

    @Test
    void updateSkill_uniqueConstraintRace_mapsToCodeExisted() {
        when(skillRepository.findById((short) 1)).thenReturn(Optional.of(grammar));
        when(skillRepository.existsByCodeAndIdNot("LISTENING", (short) 1)).thenReturn(false);
        when(skillRepository.saveAndFlush(grammar)).thenThrow(new DataIntegrityViolationException("uk"));

        AppException ex = assertThrows(AppException.class, () -> skillService.updateSkill((short) 1, request));

        assertEquals(ErrorCode.SKILL_CODE_EXISTED, ex.getErrorCode());
    }

    // ===== deleteSkill =====

    @Test
    void deleteSkill_success() {
        when(skillRepository.findById((short) 1)).thenReturn(Optional.of(grammar));

        assertNull(skillService.deleteSkill((short) 1));

        verify(skillRepository).delete(grammar);
        verify(skillRepository).flush();
    }

    @Test
    void deleteSkill_notFound() {
        when(skillRepository.findById((short) 99)).thenReturn(Optional.empty());

        AppException ex = assertThrows(AppException.class, () -> skillService.deleteSkill((short) 99));

        assertEquals(ErrorCode.SKILL_NOT_FOUND, ex.getErrorCode());
        verify(skillRepository, never()).delete(any());
    }

    @Test
    void deleteSkill_referenced_mapsToInUse() {
        when(skillRepository.findById((short) 1)).thenReturn(Optional.of(grammar));
        doThrow(new DataIntegrityViolationException("fk")).when(skillRepository).flush();

        AppException ex = assertThrows(AppException.class, () -> skillService.deleteSkill((short) 1));

        assertEquals(ErrorCode.SKILL_IN_USE, ex.getErrorCode());
    }

    // ===== getFormats =====

    @Test
    void getFormats_success_mapsInRepositoryOrder() {
        Skill reading = Skill.builder().id((short) 3).code("READING").build();
        when(skillRepository.existsById((short) 3)).thenReturn(true);
        when(quizFormatRepository.findBySkillIdOrderBySortOrderAscIdAsc((short) 3))
                .thenReturn(List.of(
                        QuizFormat.builder()
                                .id((short) 4)
                                .skill(reading)
                                .code("MESSAGE")
                                .name("Tin nhắn")
                                .sortOrder(1)
                                .build(),
                        QuizFormat.builder()
                                .id((short) 5)
                                .skill(reading)
                                .code("EMAIL")
                                .name("Email")
                                .sortOrder(2)
                                .build()));

        List<QuizFormatResponse> formats = skillService.getFormats((short) 3);

        assertEquals(2, formats.size());
        assertEquals((short) 4, formats.get(0).getId());
        assertEquals((short) 3, formats.get(0).getSkillId());
        assertEquals("MESSAGE", formats.get(0).getCode());
        assertEquals("Tin nhắn", formats.get(0).getName());
        assertEquals(1, formats.get(0).getSortOrder());
        assertEquals("EMAIL", formats.get(1).getCode());
    }

    @Test
    void getFormats_skillWithoutFormats_returnsEmpty() {
        when(skillRepository.existsById((short) 1)).thenReturn(true);
        when(quizFormatRepository.findBySkillIdOrderBySortOrderAscIdAsc((short) 1))
                .thenReturn(List.of());

        assertTrue(skillService.getFormats((short) 1).isEmpty());
    }

    @Test
    void getFormats_skillNotFound() {
        when(skillRepository.existsById((short) 99)).thenReturn(false);

        AppException ex = assertThrows(AppException.class, () -> skillService.getFormats((short) 99));

        assertEquals(ErrorCode.SKILL_NOT_FOUND, ex.getErrorCode());
        verify(quizFormatRepository, never()).findBySkillIdOrderBySortOrderAscIdAsc(anyShort());
    }
}
