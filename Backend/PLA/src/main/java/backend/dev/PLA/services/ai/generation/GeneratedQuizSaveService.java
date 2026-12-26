package backend.dev.PLA.services.ai.generation;

import static backend.dev.PLA.services.ai.AiQuizRules.isBlank;
import static backend.dev.PLA.services.ai.AiQuizRules.nullToEmpty;

import backend.dev.PLA.dto.ai.GeneratedOption;
import backend.dev.PLA.dto.ai.GeneratedPassage;
import backend.dev.PLA.dto.ai.GeneratedQuestion;
import backend.dev.PLA.dto.ai.GeneratedQuiz;
import backend.dev.PLA.dto.request.Quiz.OptionRequest;
import backend.dev.PLA.dto.request.Quiz.PassageRequest;
import backend.dev.PLA.dto.request.Quiz.QuestionRequest;
import backend.dev.PLA.dto.request.Quiz.QuizRequest;
import backend.dev.PLA.dto.response.quiz.QuizResponse;
import backend.dev.PLA.entities.quiz.Quiz;
import backend.dev.PLA.enums.QuestionType;
import backend.dev.PLA.enums.QuizStatus;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.repositories.quiz.QuizRepository;
import backend.dev.PLA.services.quiz.OptionService;
import backend.dev.PLA.services.quiz.PassageService;
import backend.dev.PLA.services.quiz.QuestionService;
import backend.dev.PLA.services.quiz.QuizService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lưu quiz AI sinh theo 2 bước, khớp với luồng sinh nền (QuizGenerationWorker):
 *
 * <ol>
 *   <li>{@link #createPending}: tạo quiz rỗng status GENERATING ngay trong request, để trả quizId cho client polling.
 *   <li>{@link #fill}: worker sinh xong thì ghi passages / questions / options và chuyển READY trong MỘT transaction.
 *       Lỗi ở bước nào cũng rollback toàn bộ, quiz vẫn GENERATING rồi worker gọi {@link #markFailed}.
 * </ol>
 *
 * <p>Nội dung được lưu bằng các service CRUD có sẵn (PassageService → QuestionService → OptionService) để dùng lại quy
 * tắc nghiệp vụ của chúng (quyền sở hữu, tự tính position, giới hạn số câu / số đáp án, một đáp án đúng...).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class GeneratedQuizSaveService {
    /** Partial unique index (V11): mỗi user tối đa một quiz GENERATING. */
    static final String ONE_GENERATING_INDEX = "uq_quizzes_one_generating";

    QuizRepository quizRepository;
    QuizService quizService;
    PassageService passageService;
    QuestionService questionService;
    OptionService optionService;

    /**
     * Tạo quiz chưa có nội dung, status GENERATING. Title / skill / topic / format / description lấy từ request người
     * dùng; description sẽ được thay bằng mô tả AI sinh (nếu có) ở bước fill.
     */
    @Transactional(rollbackFor = Exception.class)
    public QuizResponse createPending(QuizRequest request, Long userId, short difficulty) {
        try {
            return quizService.createQuiz(userId, toQuizRequest(request), difficulty, QuizStatus.GENERATING);
        } catch (DataIntegrityViolationException e) {
            // 2 request tạo quiz cùng lúc đều qua bước kiểm tra hasGeneratingQuiz: index chặn request thứ 2
            String cause = e.getMostSpecificCause().getMessage();
            if (cause != null && cause.contains(ONE_GENERATING_INDEX)) {
                throw new AppException(ErrorCode.QUIZ_GENERATION_IN_PROGRESS);
            }
            throw e;
        }
    }

    /**
     * Ghi nội dung AI sinh vào quiz đang GENERATING rồi chuyển READY. Khoá dòng quiz (FOR UPDATE) nên job đánh dấu
     * FAILED không chen vào giữa chừng.
     *
     * @return false nếu quiz không còn GENERATING (đã bị xoá hoặc job đánh FAILED vì quá hạn): bỏ qua, không ghi gì
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean fill(Long quizId, GeneratedQuiz generated) {
        return fill(quizId, generated, List.of());
    }

    /**
     * Như {@link #fill(Long, GeneratedQuiz)}, kèm URL audio (quiz Listening) gán cho passage cùng vị trí. List rỗng
     * hoặc thiếu phần tử thì passage tương ứng không có audio.
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean fill(Long quizId, GeneratedQuiz generated, List<String> audioUrls) {
        Quiz quiz = quizRepository.findByIdForUpdate(quizId).orElse(null);
        if (quiz == null || quiz.getStatus() != QuizStatus.GENERATING) {
            log.warn("Bỏ qua kết quả AI của quiz {}: quiz không còn ở trạng thái GENERATING", quizId);
            return false;
        }
        if (!isBlank(generated.getDescription())) {
            quiz.setDescription(generated.getDescription().trim());
        }
        // Chuyển READY trước: các service con gọi findWritableQuiz, vốn chặn quiz GENERATING. Cùng transaction nên
        // bên ngoài không thấy quiz READY mà chưa có câu hỏi.
        quiz.setStatus(QuizStatus.READY);
        quizRepository.flush();

        Long userId = quiz.getCreatedBy().getId();
        try {
            // position để trống: các service tự xếp cuối (max + 1) theo đúng thứ tự AI trả về
            List<GeneratedPassage> passages = nullToEmpty(generated.getPassages());
            for (int i = 0; i < passages.size(); i++) {
                GeneratedPassage gp = passages.get(i);
                String audioUrl = i < audioUrls.size() ? audioUrls.get(i) : null;
                Long passageId = passageService
                        .createPassage(userId, quizId, toPassageRequest(gp, audioUrl))
                        .getId();
                for (GeneratedQuestion gq : nullToEmpty(gp.getQuestions())) {
                    Long questionId = questionService
                            .createQuestion(userId, quizId, toQuestionRequest(gq, passageId))
                            .getId();
                    if (gq.getType() == QuestionType.SINGLE_CHOICE) {
                        for (GeneratedOption go : shuffled(gq.getOptions())) {
                            optionService.createOption(userId, questionId, toOptionRequest(go));
                        }
                    }
                }
            }
            return true;
        } catch (DataIntegrityViolationException e) {
            // Đã qua validator nên hiếm khi xảy ra; nếu có thì rollback toàn bộ nội dung
            log.error(
                    "Lưu quiz AI sinh vi phạm ràng buộc DB: {}",
                    e.getMostSpecificCause().getMessage());
            throw new AppException(ErrorCode.AI_QUIZ_SAVE_FAILED);
        }
    }

    /** Sinh lỗi: GENERATING → FAILED. Quiz đã READY / FAILED / bị xoá thì không làm gì. */
    @Transactional(rollbackFor = Exception.class)
    public void markFailed(Long quizId) {
        quizRepository.markFailedIfGenerating(quizId);
    }

    /** Xoá quiz rỗng vừa tạo khi không đưa được việc sinh vào hàng đợi (pool AI đã đầy). */
    @Transactional(rollbackFor = Exception.class)
    public void deletePending(Long quizId) {
        quizRepository.deleteById(quizId);
    }

    /**
     * LLM hay đặt đáp án đúng ở vị trí đầu; xáo trước khi lưu để position của đáp án đúng phân bố đều. Không sửa list
     * gốc của GeneratedQuestion.
     */
    private static List<GeneratedOption> shuffled(List<GeneratedOption> options) {
        List<GeneratedOption> copy = new ArrayList<>(nullToEmpty(options));
        Collections.shuffle(copy, ThreadLocalRandom.current());
        return copy;
    }

    // ===================== AI output → request DTO =====================

    /** Giữ title / skill / topic / format / description của người dùng; position và nội dung do bước fill ghi. */
    private QuizRequest toQuizRequest(QuizRequest request) {
        return QuizRequest.builder()
                .title(request.getTitle())
                .description(request.getDescription())
                .skillId(request.getSkillId())
                .topicId(request.getTopicId())
                .customTopic(request.getCustomTopic())
                .formatId(request.getFormatId())
                .build();
    }

    private PassageRequest toPassageRequest(GeneratedPassage gp, String audioUrl) {
        return PassageRequest.builder()
                .content(gp.getContent())
                .audioUrl(audioUrl)
                .build();
    }

    private QuestionRequest toQuestionRequest(GeneratedQuestion gq, Long passageId) {
        return QuestionRequest.builder()
                .passageId(passageId)
                .type(gq.getType())
                .content(gq.getContent())
                // SINGLE_CHOICE không được có correctText (AI có thể trả "" thay vì null)
                .correctText(gq.getType() == QuestionType.FILL_BLANK ? gq.getCorrectText() : null)
                .explanation(gq.getExplanation())
                .build();
    }

    private OptionRequest toOptionRequest(GeneratedOption go) {
        return OptionRequest.builder()
                .content(go.getContent())
                .isCorrect(Boolean.TRUE.equals(go.getIsCorrect()))
                .build();
    }
}
