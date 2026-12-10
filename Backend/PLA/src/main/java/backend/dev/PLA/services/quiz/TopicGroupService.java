package backend.dev.PLA.services.quiz;

import backend.dev.PLA.annotation.EvictCatalogCache;
import backend.dev.PLA.configurations.CacheNames;
import backend.dev.PLA.dto.request.Quiz.TopicGroupRequest;
import backend.dev.PLA.dto.request.Quiz.UpdateTopicGroupRequest;
import backend.dev.PLA.dto.response.quiz.TopicGroupResponse;
import backend.dev.PLA.entities.quiz.Topic;
import backend.dev.PLA.entities.quiz.TopicGroup;
import backend.dev.PLA.enums.TopicGroupType;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.mapper.TopicGroupMapper;
import backend.dev.PLA.repositories.quiz.TopicGroupRepository;
import java.util.Comparator;
import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class TopicGroupService {

    TopicGroupRepository topicGroupRepository;

    @EvictCatalogCache
    @Transactional(rollbackFor = Exception.class)
    public TopicGroupResponse createTopicGroup(TopicGroupRequest topicGroupRequest) {
        checkExistsTopicGroup(topicGroupRequest);
        TopicGroup topicGroup = TopicGroupMapper.requestToTopicGroup(topicGroupRequest);

        try {
            TopicGroup saved = topicGroupRepository.saveAndFlush(topicGroup);
            return TopicGroupMapper.topicGroupToTopicGroupResponse(saved);
        } catch (DataIntegrityViolationException e) {
            throw new AppException(ErrorCode.TOPIC_GROUP_EXISTED);
        }
    }

    private static final Comparator<Topic> TOPIC_ORDER =
            Comparator.comparing(Topic::getSortOrder).thenComparing(Topic::getId);

    /**
     * Trả mọi topic group kèm các topic thuộc group đó. includeInactive = true (admin) lấy cả topic đang tắt; user
     * thường chỉ thấy topic đang bật. Group chưa có topic vẫn trả về với topics rỗng.
     */
    @Cacheable(cacheNames = CacheNames.TOPIC_GROUPS, key = "'all:' + #includeInactive")
    @Transactional(readOnly = true)
    public List<TopicGroupResponse> getTopicGroup(boolean includeInactive) {
        // Không lọc is_active trong JOIN FETCH được (làm sai collection), nên lọc ở đây
        return topicGroupRepository.findAllByOrderBySortOrderAscIdAsc().stream()
                .map(group -> TopicGroupMapper.topicGroupToTopicGroupResponse(
                        group,
                        group.getTopics().stream()
                                .filter(t -> includeInactive || t.isActive())
                                .sorted(TOPIC_ORDER)
                                .toList()))
                .toList();
    }

    @EvictCatalogCache
    @Transactional(rollbackFor = Exception.class)
    public TopicGroupResponse updateTopicGroup(Long id, UpdateTopicGroupRequest request) {
        TopicGroup topicGroup = getTopicGroup(id);

        String newName = request.getName() != null ? request.getName().trim() : topicGroup.getName();
        TopicGroupType newType = request.getType() != null ? request.getType() : topicGroup.getType();

        if (topicGroupRepository.existsByNameAndTypeAndIdNot(newName, newType, id)) {
            throw new AppException(ErrorCode.TOPIC_GROUP_EXISTED);
        }

        TopicGroupMapper.updateTopicGroup(topicGroup, request);
        try {
            TopicGroup saved = topicGroupRepository.saveAndFlush(topicGroup);
            return TopicGroupMapper.topicGroupToTopicGroupResponse(saved);
        } catch (DataIntegrityViolationException e) {
            throw new AppException(ErrorCode.TOPIC_GROUP_EXISTED);
        }
    }

    @EvictCatalogCache
    @Transactional(rollbackFor = Exception.class)
    public Void DeleteTopicGroup(Long id) {
        TopicGroup topicGroup = getTopicGroup(id);
        try {
            topicGroupRepository.delete(topicGroup);
            topicGroupRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw new AppException(ErrorCode.TOPIC_GROUP_IN_USE);
        }
        return null;
    }

    private void checkExistsTopicGroup(TopicGroupRequest topicGroupRequest) {
        if (topicGroupRepository.existsByNameAndType(topicGroupRequest.getName().trim(), topicGroupRequest.getType())) {
            throw new AppException(ErrorCode.TOPIC_GROUP_EXISTED);
        }
    }

    private TopicGroup getTopicGroup(Long id) {
        return topicGroupRepository.findById(id).orElseThrow(() -> new AppException(ErrorCode.TOPIC_GROUP_NOT_FOUND));
    }
}
