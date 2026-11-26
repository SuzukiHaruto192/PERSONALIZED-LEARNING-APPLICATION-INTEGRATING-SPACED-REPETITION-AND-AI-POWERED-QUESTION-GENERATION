package backend.dev.PLA.services.quiz;

import backend.dev.PLA.dto.request.Quiz.TopicRequest;
import backend.dev.PLA.dto.response.quiz.TopicResponse;
import backend.dev.PLA.entities.quiz.Skill;
import backend.dev.PLA.entities.quiz.Topic;
import backend.dev.PLA.entities.quiz.TopicGroup;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.mapper.TopicMapper;
import backend.dev.PLA.repositories.quiz.SkillRepository;
import backend.dev.PLA.repositories.quiz.TopicGroupRepository;
import backend.dev.PLA.repositories.quiz.TopicRepository;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class TopicService {
    TopicRepository topicRepository;
    TopicGroupRepository topicGroupRepository;
    SkillRepository skillRepository;

    @Transactional(rollbackFor = Exception.class)
    public TopicResponse createTopic(TopicRequest request) {
        TopicGroup group = findTopicGroupById(request.getIdTopicGroup());
        if (topicRepository.existsBySlug(normalizeSlug(request.getSlug()))) {
            throw new AppException(ErrorCode.TOPIC_SLUG_EXISTED);
        }

        Set<Skill> skills = findSkillsByIds(request.getSkillIds());

        Topic topic = TopicMapper.requestToTopic(request, group);
        topic.setSkills(skills);
        try {
            return TopicMapper.topicToTopicResponse(topicRepository.saveAndFlush(topic));
        } catch (DataIntegrityViolationException e) {
            throw new AppException(ErrorCode.TOPIC_SLUG_EXISTED);
        }
    }

    /** includeInactive = true (admin) lấy cả topic đang tắt để còn bật lại; user thường chỉ thấy topic đang bật. */
    @Transactional(readOnly = true)
    public List<TopicResponse> getTopics(boolean includeInactive) {
        List<Topic> topics =
                includeInactive ? topicRepository.findAllByOrderBySortOrderAsc() : topicRepository.findAllActive();
        return topics.stream().map(TopicMapper::topicToTopicResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<TopicResponse> getTopicsByGroup(Long groupId, boolean includeInactive) {
        if (!topicGroupRepository.existsById(groupId)) {
            throw new AppException(ErrorCode.TOPIC_GROUP_NOT_FOUND);
        }
        List<Topic> topics = includeInactive
                ? topicRepository.findByGroupIdOrderBySortOrderAsc(groupId)
                : topicRepository.findActiveByGroupId(groupId);
        return topics.stream().map(TopicMapper::topicToTopicResponse).toList();
    }

    /** Topic đang tắt coi như không tồn tại với user thường (TOPIC_NOT_FOUND). */
    @Transactional(readOnly = true)
    public TopicResponse getTopicById(Long id, boolean includeInactive) {
        Topic topic = includeInactive
                ? findTopicById(id)
                : topicRepository.findActiveById(id).orElseThrow(() -> new AppException(ErrorCode.TOPIC_NOT_FOUND));
        return TopicMapper.topicToTopicResponse(topic);
    }

    @Transactional(rollbackFor = Exception.class)
    public TopicResponse updateTopic(Long id, TopicRequest request) {
        Topic topic = findTopicById(id);
        TopicGroup group = findTopicGroupById(request.getIdTopicGroup());
        if (topicRepository.existsBySlugAndIdNot(normalizeSlug(request.getSlug()), id)) {
            throw new AppException(ErrorCode.TOPIC_SLUG_EXISTED);
        }

        Set<Skill> skills = findSkillsByIds(request.getSkillIds());

        TopicMapper.updateTopic(topic, request, group);
        topic.getSkills().clear();
        topic.getSkills().addAll(skills);
        try {
            return TopicMapper.topicToTopicResponse(topicRepository.saveAndFlush(topic));
        } catch (DataIntegrityViolationException e) {
            throw new AppException(ErrorCode.TOPIC_SLUG_EXISTED);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public TopicResponse updateTopicActive(Long id, boolean active) {
        Topic topic = findTopicById(id);
        topic.setActive(active);
        return TopicMapper.topicToTopicResponse(topicRepository.save(topic));
    }

    @Transactional(rollbackFor = Exception.class)
    public Void deleteTopic(Long id) {
        Topic topic = findTopicById(id);
        try {
            topicRepository.delete(topic);
            topicRepository.flush();
        } catch (DataIntegrityViolationException e) {
            throw new AppException(ErrorCode.TOPIC_IN_USE);
        }
        return null;
    }

    private Topic findTopicById(Long id) {
        return topicRepository.findById(id).orElseThrow(() -> new AppException(ErrorCode.TOPIC_NOT_FOUND));
    }

    private TopicGroup findTopicGroupById(Long groupId) {
        return topicGroupRepository
                .findById(groupId)
                .orElseThrow(() -> new AppException(ErrorCode.TOPIC_GROUP_NOT_FOUND));
    }

    private Set<Skill> findSkillsByIds(Set<Short> skillIds) {
        List<Skill> skills = skillRepository.findAllById(skillIds);
        if (skills.size() != skillIds.size()) {
            throw new AppException(ErrorCode.SKILL_NOT_FOUND);
        }
        return new HashSet<>(skills);
    }

    private String normalizeSlug(String slug) {
        return slug.trim();
    }
}
