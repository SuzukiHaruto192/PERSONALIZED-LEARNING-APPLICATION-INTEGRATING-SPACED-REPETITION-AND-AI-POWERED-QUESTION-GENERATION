package backend.dev.PLA.services.quiz;

import backend.dev.PLA.dto.request.Quiz.QuizRequest;
import backend.dev.PLA.dto.request.Quiz.QuizSearchRequest;
import backend.dev.PLA.dto.response.PageResponse;
import backend.dev.PLA.dto.response.quiz.QuizResponse;
import backend.dev.PLA.entities.quiz.Quiz;
import backend.dev.PLA.entities.quiz.QuizFormat;
import backend.dev.PLA.entities.quiz.Skill;
import backend.dev.PLA.entities.quiz.Topic;
import backend.dev.PLA.enums.QuizStatus;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.mapper.QuizMapper;
import backend.dev.PLA.repositories.quiz.OptionRepository;
import backend.dev.PLA.repositories.quiz.PassageRepository;
import backend.dev.PLA.repositories.quiz.QuestionRepository;
import backend.dev.PLA.repositories.quiz.QuizAttemptRepository;
import backend.dev.PLA.repositories.quiz.QuizFormatRepository;
import backend.dev.PLA.repositories.quiz.QuizRepository;
import backend.dev.PLA.repositories.quiz.SkillRepository;
import backend.dev.PLA.repositories.quiz.TopicRepository;
import backend.dev.PLA.repositories.user.UserRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class QuizService {
    static final Set<String> SORTABLE_FIELDS = Set.of("createdAt", "title", "difficulty");

    QuizRepository quizRepository;
    QuestionRepository questionRepository;
    OptionRepository optionRepository;
    PassageRepository passageRepository;
    QuizAttemptRepository quizAttemptRepository;
    QuizFormatRepository quizFormatRepository;
    SkillRepository skillRepository;
    TopicRepository topicRepository;
    UserRepository userRepository;
    QuizAccessService quizAccessService;
    PassageService passageService;
    QuestionService questionService;

    @Transactional(rollbackFor = Exception.class)
    public QuizResponse createQuiz(Long userId, QuizRequest request, short difficulty, QuizStatus status) {
        Quiz quiz = Quiz.builder()
                .createdBy(userRepository.getReferenceById(userId))
                .status(status)
                .build();
        applyRequest(quiz, request, difficulty);
        return QuizMapper.toQuizResponse(quizRepository.saveAndFlush(quiz), 0);
    }

    /** User đang có quiz chờ AI sinh (status GENERATING) hay không. */
    @Transactional(readOnly = true)
    public boolean hasGeneratingQuiz(Long userId) {
        return quizRepository.existsByCreatedByIdAndStatus(userId, QuizStatus.GENERATING);
    }

    @Transactional(readOnly = true)
    public PageResponse<QuizResponse> getMyQuizzes(Long userId, QuizSearchRequest filter) {
        return searchQuizzes((root, query, cb) -> cb.equal(root.get("createdBy").get("id"), userId), filter);
    }

    /** Quiz hệ thống (created_by = null): quiz dùng chung, user nào cũng xem và làm bài được. */
    @Transactional(readOnly = true)
    public PageResponse<QuizResponse> getSystemQuizzes(QuizSearchRequest filter) {
        return searchQuizzes((root, query, cb) -> cb.isNull(root.get("createdBy")), filter);
    }

    // Phân trang + lọc theo filter trên tập quiz do ownerSpec chọn (của tôi / hệ thống), kèm số câu hỏi mỗi quiz
    private PageResponse<QuizResponse> searchQuizzes(Specification<Quiz> ownerSpec, QuizSearchRequest filter) {
        PageRequest pageable = PageRequest.of(filter.getPage(), filter.getSize(), parseSort(filter.getSort()));
        Page<Quiz> quizzes = quizRepository.findAll(buildSpecification(ownerSpec, filter), pageable);

        Map<Long, Long> questionCounts = new HashMap<>();
        if (quizzes.hasContent()) {
            List<Long> ids = quizzes.getContent().stream().map(Quiz::getId).toList();
            for (Object[] row : questionRepository.countByQuizIds(ids)) {
                questionCounts.put((Long) row[0], (Long) row[1]);
            }
        }
        return PageResponse.of(
                quizzes, quiz -> QuizMapper.toQuizResponse(quiz, questionCounts.getOrDefault(quiz.getId(), 0L)));
    }

    /** Chi tiết quiz cho controller: kiểm tra quyền (404 / 403), luôn ẩn đáp án. */
    @Transactional(readOnly = true)
    public QuizResponse getQuiz(Long userId, Long quizId) {
        Quiz quiz = findQuizWithRefs(quizId);
        quizAccessService.checkViewable(quiz, userId);
        return toDetailResponse(quiz, false);
    }

    /**
     * Chi tiết quiz kèm đáp án, dùng nội bộ (lịch sử lượt làm). KHÔNG kiểm tra quyền: caller phải kiểm tra trước.
     */
    @Transactional(readOnly = true)
    public QuizResponse getQuizDetail(Long quizId) {
        return toDetailResponse(findQuizWithRefs(quizId), true);
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteQuiz(Long userId, Long quizId) {
        quizAccessService.findWritableQuiz(userId, quizId);
        if (quizAttemptRepository.existsByQuizIdAndSubmittedAtIsNotNull(quizId)) {
            throw new AppException(ErrorCode.QUIZ_HAS_ATTEMPTS);
        }
        // Thứ tự theo khoá ngoại: options -> questions -> passages (bỏ liên kết flashcard) -> quiz
        optionRepository.deleteAllByQuizId(quizId);
        questionRepository.deleteAllByQuizId(quizId);
        passageRepository.detachFlashcardsByQuizId(quizId);
        passageRepository.deleteAllByQuizId(quizId);
        quizRepository.deleteById(quizId);
        quizRepository.flush();
    }

    // ===== Helpers =====

    private void applyRequest(Quiz quiz, QuizRequest request, short difficulty) {
        Skill skill = skillRepository
                .findById(request.getSkillId())
                .orElseThrow(() -> new AppException(ErrorCode.QUIZ_SKILL_INVALID));

        Topic topic = null;
        if (request.getTopicId() != null) {
            topic = topicRepository
                    .findByIdAndSkillId(request.getTopicId(), skill.getId())
                    .orElseThrow(() -> new AppException(ErrorCode.QUIZ_SKILL_TOPIC_MISMATCH));
        }

        QuizFormat format = null;
        if (request.getFormatId() != null) {
            format = quizFormatRepository
                    .findByIdAndSkillId(request.getFormatId(), skill.getId())
                    .orElseThrow(() -> new AppException(ErrorCode.QUIZ_FORMAT_INVALID));
        }

        QuizMapper.fillQuiz(quiz, request, skill, topic, format, difficulty);
    }

    private Specification<Quiz> buildSpecification(Specification<Quiz> ownerSpec, QuizSearchRequest filter) {
        Specification<Quiz> spec = ownerSpec;
        if (filter.getSkillId() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("skill").get("id"), filter.getSkillId()));
        }
        if (filter.getTopicId() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("topic").get("id"), filter.getTopicId()));
        }
        if (filter.getFormatId() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("format").get("id"), filter.getFormatId()));
        }
        if (filter.getDifficulty() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("difficulty"), filter.getDifficulty()));
        }
        if (filter.getStatus() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), filter.getStatus()));
        }
        if (filter.getKeyword() != null && !filter.getKeyword().isBlank()) {
            String pattern = "%" + escapeLike(filter.getKeyword().trim().toLowerCase()) + "%";
            spec = spec.and((root, query, cb) -> cb.like(cb.lower(root.get("title")), pattern, '\\'));
        }
        return spec;
    }

    // sort dạng "field" hoặc "field,asc|desc"; thêm id để thứ tự ổn định khi phân trang
    private Sort parseSort(String sort) {
        String[] parts = sort.split(",");
        String field = parts[0].trim();
        if (!SORTABLE_FIELDS.contains(field) || parts.length > 2) {
            throw new AppException(ErrorCode.QUIZ_SORT_INVALID);
        }
        Sort.Direction direction = Sort.Direction.DESC;
        if (parts.length == 2) {
            direction = Sort.Direction.fromOptionalString(parts[1].trim())
                    .orElseThrow(() -> new AppException(ErrorCode.QUIZ_SORT_INVALID));
        }
        return Sort.by(direction, field).and(Sort.by(direction, "id"));
    }

    private String escapeLike(String value) {
        return value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    private Quiz findQuizWithRefs(Long quizId) {
        return quizRepository.findWithRefsById(quizId).orElseThrow(() -> new AppException(ErrorCode.QUIZ_NOT_FOUND));
    }

    private QuizResponse toDetailResponse(Quiz quiz, boolean includeAnswers) {
        Long quizId = quiz.getId();
        QuizResponse response = QuizMapper.toQuizResponse(quiz, questionRepository.countByQuizId(quizId));
        response.setPassages(passageService.getPassageResponses(quizId));
        response.setQuestions(questionService.getQuestionResponses(quizId, includeAnswers));
        return response;
    }
}
