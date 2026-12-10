package backend.dev.PLA.services.quiz;

import backend.dev.PLA.annotation.EvictCatalogCache;
import backend.dev.PLA.configurations.CacheNames;
import backend.dev.PLA.dto.request.Quiz.SkillRequest;
import backend.dev.PLA.dto.response.quiz.QuizFormatResponse;
import backend.dev.PLA.dto.response.quiz.SkillResponse;
import backend.dev.PLA.dto.response.quiz.TopicGroupResponse;
import backend.dev.PLA.entities.quiz.Skill;
import backend.dev.PLA.entities.quiz.Topic;
import backend.dev.PLA.entities.quiz.TopicGroup;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.mapper.QuizFormatMapper;
import backend.dev.PLA.mapper.SkillMapper;
import backend.dev.PLA.mapper.TopicGroupMapper;
import backend.dev.PLA.repositories.quiz.QuizFormatRepository;
import backend.dev.PLA.repositories.quiz.SkillRepository;
import backend.dev.PLA.repositories.quiz.TopicRepository;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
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
public class SkillService {
    SkillRepository skillRepository;
    TopicRepository topicRepository;
    QuizFormatRepository quizFormatRepository;

    // Cùng thứ tự với findActiveBySkillIdWithGroup: group (sortOrder, id) rồi topic (sortOrder, id)
    private static final Comparator<Topic> GROUP_THEN_TOPIC_ORDER = Comparator.comparing(
                    (Topic t) -> t.getGroup().getSortOrder())
            .thenComparing(t -> t.getGroup().getId())
            .thenComparing(Topic::getSortOrder)
            .thenComparing(Topic::getId);

    /**
     * Trả mọi skill kèm cây topic group -> topic của skill đó. includeInactive = true (admin) lấy cả topic đang tắt;
     * user thường chỉ thấy topic đang bật. Skill chưa có topic trả topicGroups rỗng.
     */
    // Key có includeInactive: user thường không được nhận bản của admin (có topic đang tắt)
    @Cacheable(cacheNames = CacheNames.SKILLS, key = "'all:' + #includeInactive")
    @Transactional(readOnly = true)
    public List<SkillResponse> getSkills(boolean includeInactive) {
        // Không lọc is_active trong JOIN FETCH (skill.topics sẽ bị nạp thiếu), nên lọc ở đây
        return skillRepository.findAllByOrderByIdAsc().stream()
                .map(skill -> toSkillResponseWithTopics(
                        skill,
                        skill.getTopics().stream()
                                .filter(t -> includeInactive || t.isActive())
                                .sorted(GROUP_THEN_TOPIC_ORDER)
                                .toList()))
                .toList();
    }

    @Cacheable(cacheNames = CacheNames.SKILL_DETAIL, key = "#id")
    @Transactional(readOnly = true)
    public SkillResponse getSkillById(Short id) {
        Skill skill = getSkill(id);
        return toSkillResponseWithTopics(skill, topicRepository.findActiveBySkillIdWithGroup(id));
    }

    /** Dạng bài (quiz_formats) của skill, sắp theo sortOrder rồi id. Skill không có dạng bài (vd GRAMMAR) trả rỗng. */
    @Cacheable(cacheNames = CacheNames.QUIZ_FORMATS, key = "#skillId")
    @Transactional(readOnly = true)
    public List<QuizFormatResponse> getFormats(Short skillId) {
        if (!skillRepository.existsById(skillId)) {
            throw new AppException(ErrorCode.SKILL_NOT_FOUND);
        }
        return quizFormatRepository.findBySkillIdOrderBySortOrderAscIdAsc(skillId).stream()
                .map(format -> QuizFormatMapper.toQuizFormatResponse(format, skillId))
                .toList();
    }

    // topics đã được lọc và sắp xếp sẵn; gom theo group, giữ nguyên thứ tự
    private SkillResponse toSkillResponseWithTopics(Skill skill, List<Topic> topics) {
        Map<TopicGroup, List<Topic>> topicsByGroup = topics.stream()
                .collect(Collectors.groupingBy(Topic::getGroup, LinkedHashMap::new, Collectors.toList()));

        List<TopicGroupResponse> topicGroups = topicsByGroup.entrySet().stream()
                .map(entry -> TopicGroupMapper.topicGroupToTopicGroupResponse(entry.getKey(), entry.getValue()))
                .toList();

        SkillResponse response = SkillMapper.toSkillResponse(skill);
        response.setTopicGroups(topicGroups);
        return response;
    }

    @EvictCatalogCache
    @Transactional(rollbackFor = Exception.class)
    public SkillResponse saveSkill(SkillRequest skillRequest) {
        normalize(skillRequest);
        checkSkillExists(skillRequest);

        Skill skill = SkillMapper.toSkill(skillRequest);
        try {
            return SkillMapper.toSkillResponse(skillRepository.saveAndFlush(skill));
        } catch (DataIntegrityViolationException e) {
            throw new AppException(ErrorCode.SKILL_CODE_EXISTED);
        }
    }

    @EvictCatalogCache
    @Transactional(rollbackFor = Exception.class)
    public SkillResponse updateSkill(Short id, SkillRequest skillRequest) {
        Skill skill = getSkill(id);
        normalize(skillRequest);

        if (skillRepository.existsByCodeAndIdNot(skillRequest.getCode(), id)) {
            throw new AppException(ErrorCode.SKILL_CODE_EXISTED);
        }

        SkillMapper.updateSkill(skill, skillRequest);
        try {
            return SkillMapper.toSkillResponse(skillRepository.saveAndFlush(skill));
        } catch (DataIntegrityViolationException e) {
            throw new AppException(ErrorCode.SKILL_CODE_EXISTED);
        }
    }

    @EvictCatalogCache
    @Transactional(rollbackFor = Exception.class)
    public Void deleteSkill(Short id) {
        Skill skill = getSkill(id);
        try {
            skillRepository.delete(skill);
            skillRepository.flush();
        } catch (DataIntegrityViolationException e) {
            // skill đang được tham chiếu bởi quiz / quiz_format / skill_topics / user_topic_progress
            throw new AppException(ErrorCode.SKILL_IN_USE);
        }
        return null;
    }

    private void checkSkillExists(SkillRequest skillRequest) {
        if (skillRepository.existsByCode(skillRequest.getCode())) {
            throw new AppException(ErrorCode.SKILL_CODE_EXISTED);
        }
    }

    private Skill getSkill(Short id) {
        return skillRepository.findById(id).orElseThrow(() -> new AppException(ErrorCode.SKILL_NOT_FOUND));
    }

    private void normalize(SkillRequest skillRequest) {
        skillRequest.setName(skillRequest.getName().trim());
        skillRequest.setCode(skillRequest.getCode().trim());
        if (skillRequest.getIcon() != null) {
            skillRequest.setIcon(skillRequest.getIcon().trim());
        }
    }
}
