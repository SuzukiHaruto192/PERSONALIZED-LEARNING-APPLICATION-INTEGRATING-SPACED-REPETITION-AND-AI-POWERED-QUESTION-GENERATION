package backend.dev.PLA.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import backend.dev.PLA.dto.request.Quiz.UpdateTopicGroupRequest;
import backend.dev.PLA.dto.response.quiz.TopicGroupResponse;
import backend.dev.PLA.dto.response.quiz.TopicResponse;
import backend.dev.PLA.entities.quiz.Topic;
import backend.dev.PLA.entities.quiz.TopicGroup;
import backend.dev.PLA.enums.TopicGroupType;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.repositories.quiz.TopicGroupRepository;
import backend.dev.PLA.services.quiz.TopicGroupService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

@ExtendWith(MockitoExtension.class)
public class TopicGroupServiceTest {
    @Mock
    TopicGroupRepository topicGroupRepository;

    @InjectMocks
    TopicGroupService topicGroupService;

    private TopicGroup group;

    @BeforeEach
    void initData() {
        group = TopicGroup.builder()
                .id(5L)
                .type(TopicGroupType.SITUATION)
                .name("Du lịch")
                .icon("plane")
                .sortOrder(1)
                .build();
    }

    // ===== getTopicGroup =====

    private Topic topic(long id, String slug, int sortOrder, boolean active) {
        return Topic.builder()
                .id(id)
                .slug(slug)
                .nameVi(slug)
                .sortOrder(sortOrder)
                .isActive(active)
                .build();
    }

    @Test
    void getTopicGroup_normalUser_onlyActiveTopics_sortedAndKeepsEmptyGroups() {
        // topics từ DB không theo thứ tự → service phải sắp lại theo sortOrder rồi id
        group.setTopics(
                List.of(topic(3L, "hotel", 2, true), topic(1L, "airport", 1, true), topic(2L, "taxi", 1, false)));
        TopicGroup grammar = TopicGroup.builder()
                .id(3L)
                .type(TopicGroupType.GRAMMAR)
                .name("Thì hiện tại")
                .sortOrder(2)
                .topics(List.of(topic(4L, "present-simple", 0, true)))
                .build();
        TopicGroup empty = TopicGroup.builder()
                .id(7L)
                .type(TopicGroupType.SITUATION)
                .name("Ẩm thực")
                .sortOrder(3)
                .topics(List.of())
                .build();
        when(topicGroupRepository.findAllByOrderBySortOrderAscIdAsc()).thenReturn(List.of(group, grammar, empty));

        List<TopicGroupResponse> response = topicGroupService.getTopicGroup(false);

        assertEquals(
                List.of(5L, 3L, 7L),
                response.stream().map(TopicGroupResponse::getId).toList());
        assertEquals("Du lịch", response.get(0).getName());
        assertEquals(
                List.of("airport", "hotel"),
                response.get(0).getTopics().stream().map(TopicResponse::getSlug).toList());
        assertEquals(
                List.of("present-simple"),
                response.get(1).getTopics().stream().map(TopicResponse::getSlug).toList());
        assertTrue(response.get(2).getTopics().isEmpty());
    }

    @Test
    void getTopicGroup_admin_includesInactiveTopics() {
        group.setTopics(
                List.of(topic(3L, "hotel", 2, true), topic(2L, "taxi", 1, false), topic(1L, "airport", 1, true)));
        when(topicGroupRepository.findAllByOrderBySortOrderAscIdAsc()).thenReturn(List.of(group));

        List<TopicResponse> topics =
                topicGroupService.getTopicGroup(true).get(0).getTopics();

        assertEquals(
                List.of("airport", "taxi", "hotel"),
                topics.stream().map(TopicResponse::getSlug).toList());
        assertEquals(false, topics.get(1).getIsActive());
    }

    @Test
    void getTopicGroup_noGroups_returnsEmpty() {
        when(topicGroupRepository.findAllByOrderBySortOrderAscIdAsc()).thenReturn(List.of());

        assertTrue(topicGroupService.getTopicGroup(false).isEmpty());
    }

    // ===== updateTopicGroup =====

    @Test
    void updateTopicGroup_allFields_success() {
        UpdateTopicGroupRequest request = UpdateTopicGroupRequest.builder()
                .type(TopicGroupType.GRAMMAR)
                .name("  Thì hiện tại  ")
                .icon("clock")
                .sortOrder(3)
                .build();
        when(topicGroupRepository.findById(5L)).thenReturn(Optional.of(group));
        when(topicGroupRepository.existsByNameAndTypeAndIdNot("Thì hiện tại", TopicGroupType.GRAMMAR, 5L))
                .thenReturn(false);
        when(topicGroupRepository.saveAndFlush(group)).thenReturn(group);

        TopicGroupResponse response = topicGroupService.updateTopicGroup(5L, request);

        assertEquals(5L, response.getId());
        assertEquals(TopicGroupType.GRAMMAR, response.getType());
        assertEquals("Thì hiện tại", response.getName());
        assertEquals("clock", response.getIcon());
        assertEquals(3, response.getOrderBy());
    }

    @Test
    void updateTopicGroup_partial_keepsNullFieldsUnchanged() {
        UpdateTopicGroupRequest request =
                UpdateTopicGroupRequest.builder().icon("bus").build();
        when(topicGroupRepository.findById(5L)).thenReturn(Optional.of(group));
        when(topicGroupRepository.existsByNameAndTypeAndIdNot("Du lịch", TopicGroupType.SITUATION, 5L))
                .thenReturn(false);
        when(topicGroupRepository.saveAndFlush(group)).thenReturn(group);

        TopicGroupResponse response = topicGroupService.updateTopicGroup(5L, request);

        assertEquals("bus", response.getIcon());
        assertEquals("Du lịch", response.getName());
        assertEquals(TopicGroupType.SITUATION, response.getType());
        assertEquals(1, response.getOrderBy());
    }

    @Test
    void updateTopicGroup_notFound() {
        when(topicGroupRepository.findById(99L)).thenReturn(Optional.empty());

        AppException ex = assertThrows(
                AppException.class,
                () -> topicGroupService.updateTopicGroup(
                        99L, UpdateTopicGroupRequest.builder().name("x").build()));

        assertEquals(ErrorCode.TOPIC_GROUP_NOT_FOUND, ex.getErrorCode());
        verify(topicGroupRepository, never()).saveAndFlush(any());
    }

    @Test
    void updateTopicGroup_duplicateNameAndType() {
        UpdateTopicGroupRequest request =
                UpdateTopicGroupRequest.builder().name("Ẩm thực").build();
        when(topicGroupRepository.findById(5L)).thenReturn(Optional.of(group));
        when(topicGroupRepository.existsByNameAndTypeAndIdNot("Ẩm thực", TopicGroupType.SITUATION, 5L))
                .thenReturn(true);

        AppException ex = assertThrows(AppException.class, () -> topicGroupService.updateTopicGroup(5L, request));

        assertEquals(ErrorCode.TOPIC_GROUP_EXISTED, ex.getErrorCode());
        verify(topicGroupRepository, never()).saveAndFlush(any());
    }

    @Test
    void updateTopicGroup_onlyTypeChanged_checksDuplicateWithOldName() {
        UpdateTopicGroupRequest request =
                UpdateTopicGroupRequest.builder().type(TopicGroupType.GRAMMAR).build();
        when(topicGroupRepository.findById(5L)).thenReturn(Optional.of(group));
        when(topicGroupRepository.existsByNameAndTypeAndIdNot("Du lịch", TopicGroupType.GRAMMAR, 5L))
                .thenReturn(true);

        AppException ex = assertThrows(AppException.class, () -> topicGroupService.updateTopicGroup(5L, request));

        assertEquals(ErrorCode.TOPIC_GROUP_EXISTED, ex.getErrorCode());
    }

    @Test
    void updateTopicGroup_uniqueConstraintRace_mapsToExisted() {
        UpdateTopicGroupRequest request =
                UpdateTopicGroupRequest.builder().name("Ẩm thực").build();
        when(topicGroupRepository.findById(5L)).thenReturn(Optional.of(group));
        when(topicGroupRepository.existsByNameAndTypeAndIdNot("Ẩm thực", TopicGroupType.SITUATION, 5L))
                .thenReturn(false);
        when(topicGroupRepository.saveAndFlush(group)).thenThrow(new DataIntegrityViolationException("uk"));

        AppException ex = assertThrows(AppException.class, () -> topicGroupService.updateTopicGroup(5L, request));

        assertEquals(ErrorCode.TOPIC_GROUP_EXISTED, ex.getErrorCode());
    }

    // ===== DeleteTopicGroup =====

    @Test
    void deleteTopicGroup_success() {
        when(topicGroupRepository.findById(5L)).thenReturn(Optional.of(group));

        topicGroupService.DeleteTopicGroup(5L);

        verify(topicGroupRepository).delete(group);
        verify(topicGroupRepository).flush();
    }

    @Test
    void deleteTopicGroup_notFound() {
        when(topicGroupRepository.findById(99L)).thenReturn(Optional.empty());

        AppException ex = assertThrows(AppException.class, () -> topicGroupService.DeleteTopicGroup(99L));

        assertEquals(ErrorCode.TOPIC_GROUP_NOT_FOUND, ex.getErrorCode());
        verify(topicGroupRepository, never()).delete(any());
    }

    @Test
    void deleteTopicGroup_stillHasTopics_mapsToInUse() {
        when(topicGroupRepository.findById(5L)).thenReturn(Optional.of(group));
        doThrow(new DataIntegrityViolationException("fk"))
                .when(topicGroupRepository)
                .flush();

        AppException ex = assertThrows(AppException.class, () -> topicGroupService.DeleteTopicGroup(5L));

        assertEquals(ErrorCode.TOPIC_GROUP_IN_USE, ex.getErrorCode());
    }
}
