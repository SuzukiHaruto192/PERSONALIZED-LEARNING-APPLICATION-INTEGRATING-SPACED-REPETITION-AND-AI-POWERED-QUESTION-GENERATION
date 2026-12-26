package backend.dev.PLA.services.ai.generation;

import backend.dev.PLA.dto.ai.QuizPromptInput;
import backend.dev.PLA.dto.request.Quiz.QuizRequest;
import backend.dev.PLA.dto.response.quiz.QuizResponse;
import backend.dev.PLA.entities.quiz.QuizFormat;
import backend.dev.PLA.entities.quiz.Skill;
import backend.dev.PLA.entities.quiz.Topic;
import backend.dev.PLA.entities.quiz.UserTopicProgress;
import backend.dev.PLA.entities.quiz.UserTopicProgressId;
import backend.dev.PLA.entities.user.User;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.repositories.quiz.QuizFormatRepository;
import backend.dev.PLA.repositories.quiz.SkillRepository;
import backend.dev.PLA.repositories.quiz.TopicRepository;
import backend.dev.PLA.repositories.quiz.UserTopicProgressRepository;
import backend.dev.PLA.repositories.user.UserRepository;
import backend.dev.PLA.services.ai.AiQuizRules;
import backend.dev.PLA.services.quiz.QuizService;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Service;

/**
 * Phần đồng bộ của luồng sinh quiz bằng AI (chạy trong request): kiểm tra request → lấy dữ liệu → dựng prompt
 * (QuizPromptService) → tạo quiz rỗng GENERATING → giao việc gọi LLM cho QuizGenerationWorker chạy nền → trả quiz
 * GENERATING ngay. Client polling GET /api/v1/quizzes/{id} tới khi status là READY hoặc FAILED.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class AIGenerativeService {
    static final int CUSTOM_TOPIC_MAX_LENGTH = 200;

    QuizPromptService quizPromptService;
    QuizService quizService;
    GeneratedQuizSaveService generatedQuizSaveService;
    QuizGenerationWorker quizGenerationWorker;
    SkillRepository skillRepository;
    TopicRepository topicRepository;
    QuizFormatRepository quizFormatRepository;
    UserTopicProgressRepository userTopicProgressRepository;
    UserRepository userRepository;
    CustomTopicModerationService customTopicModerationService;

    /**
     * Tạo quiz GENERATING cá nhân hoá theo trình độ và độ nhớ của người dùng với (skill, topic), rồi giao việc sinh nội
     * dung cho worker chạy nền. Lỗi request / dữ liệu (400, 404) vẫn trả ngay vì được kiểm tra trước khi tạo quiz.
     *
     * <p>Không đặt @Transactional: quiz GENERATING phải được commit trước khi worker (luồng khác) đọc tới nó.
     *
     * @return quiz vừa tạo, status GENERATING, chưa có passages / questions
     */
    public QuizResponse generateQuizByAI(QuizRequest request, Long userId) {
        // B0: kiểm tra request trước khi đọc DB / gọi LLM, tránh tốn lượt gọi Gemini cho request chắc chắn lưu lỗi
        validateRequest(request);

        if (quizService.hasGeneratingQuiz(userId)) {
            throw new AppException(ErrorCode.QUIZ_GENERATION_IN_PROGRESS);
        }

        // Lớp 2: AI kiểm duyệt chủ đề tự nhập (1 lần gọi ngắn, fail-open) trước khi đọc DB và tạo quiz GENERATING
        if (!isBlank(request.getCustomTopic())) {
            customTopicModerationService.check(request.getCustomTopic());
        }

        // B1: lấy trình độ người dùng (users.current_score), skill / topic / format và biến FSRS từ
        // user_topic_progress. Độ khó lấy mức người dùng chọn, hai nguồn này chỉ chỉnh ±1.
        User user = userRepository.findById(userId).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        Skill skill = findSkill(request.getSkillId());
        Topic topic = findTopic(request.getTopicId(), skill.getId());
        QuizFormat format = findFormat(request.getFormatId(), skill.getId());
        UserTopicProgress progress = findProgress(userId, skill, topic);

        short difficulty =
                QuizPromptService.computeDifficulty(user.getCurrentScore(), progress, request.getDifficulty());
        boolean needsPassage = AiQuizRules.needsPassage(skill.getCode());

        // B2 + B3: prompt sinh quiz + ràng buộc định dạng đầu ra
        QuizPromptInput promptInput =
                quizPromptService.toPromptInput(request, skill, topic, format, progress, difficulty, needsPassage);
        String prompt = quizPromptService.buildPrompt(promptInput);

        // B4: tạo quiz rỗng GENERATING (transaction ngắn, commit ngay) để có id trả cho client
        QuizResponse pending = generatedQuizSaveService.createPending(request, userId, difficulty);

        // B5: gọi LLM + lưu nội dung chạy nền trên pool aiExecutor
        try {
            quizGenerationWorker.generate(pending.getId(), prompt, promptInput.getQuestionCount(), skill.getCode());
        } catch (TaskRejectedException e) {
            // Pool và hàng đợi đều đầy: không để lại quiz GENERATING không ai xử lý
            log.warn("Pool sinh quiz đã đầy, từ chối quiz {}", pending.getId());
            generatedQuizSaveService.deletePending(pending.getId());
            throw new AppException(ErrorCode.AI_SERVICE_BUSY);
        }
        return pending;
    }

    /**
     * Cùng quy tắc với annotation trong QuizRequest (service không chạy @Valid nên kiểm tra lại ở đây, phòng khi
     * được gọi không qua controller). questionCount chỉ kiểm tra
     * bằng annotation ở controller.
     */
    private void validateRequest(QuizRequest request) {
        if (request.getSkillId() == null) {
            throw new AppException(ErrorCode.SKILL_BLANK);
        }
        if (isBlank(request.getTitle())) {
            throw new AppException(ErrorCode.QUIZ_TITLE_BLANK);
        }
        if (request.getTitle().trim().length() > AiQuizRules.TITLE_MAX_LENGTH) {
            throw new AppException(ErrorCode.QUIZ_TITLE_SIZE);
        }
        // chk_quiz_topic: đúng một trong topicId hoặc customTopic
        boolean hasCustomTopic = !isBlank(request.getCustomTopic());
        if ((request.getTopicId() != null) == hasCustomTopic) {
            throw new AppException(ErrorCode.QUIZ_TOPIC_EXACTLY_ONE);
        }
        // quizzes.custom_topic VARCHAR(200)
        if (hasCustomTopic && request.getCustomTopic().trim().length() > CUSTOM_TOPIC_MAX_LENGTH) {
            throw new AppException(ErrorCode.CUSTOM_TOPIC_SIZE);
        }
        // Lớp 1: chặn chủ đề tự nhập vô nghĩa bằng heuristic, không gọi AI
        if (hasCustomTopic && CustomTopicRules.isGibberish(request.getCustomTopic())) {
            throw new AppException(ErrorCode.CUSTOM_TOPIC_INVALID);
        }
        if (request.getDifficulty() == null) {
            throw new AppException(ErrorCode.QUIZ_DIFFICULTY_BLANK);
        }
        if (request.getDifficulty() < 1 || request.getDifficulty() > 5) {
            throw new AppException(ErrorCode.QUIZ_DIFFICULTY_OUT_OF_RANGE);
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private Skill findSkill(Short skillId) {
        return skillRepository.findById(skillId).orElseThrow(() -> new AppException(ErrorCode.QUIZ_SKILL_INVALID));
    }

    private Topic findTopic(Long topicId, Short skillId) {
        if (topicId == null) return null;
        Topic topic = topicRepository
                .findByIdAndSkillId(topicId, skillId)
                .orElseThrow(() -> new AppException(ErrorCode.QUIZ_SKILL_TOPIC_MISMATCH));
        // Topic admin đã tắt thì không sinh quiz mới (kiểm tra trước khi gọi AI cho đỡ tốn lượt)
        if (!topic.isActive()) {
            throw new AppException(ErrorCode.TOPIC_INACTIVE);
        }
        return topic;
    }

    private QuizFormat findFormat(Short formatId, Short skillId) {
        if (formatId == null) return null;
        return quizFormatRepository
                .findByIdAndSkillId(formatId, skillId)
                .orElseThrow(() -> new AppException(ErrorCode.QUIZ_FORMAT_INVALID));
    }

    // customTopic không có progress; topic chưa từng làm cũng chưa có dòng progress → null (người học mới)
    private UserTopicProgress findProgress(Long userId, Skill skill, Topic topic) {
        if (topic == null) return null;
        return userTopicProgressRepository
                .findById(new UserTopicProgressId(userId, skill.getId(), topic.getId()))
                .orElse(null);
    }
}
