package backend.dev.PLA.services.ai.grading;

import static backend.dev.PLA.services.ai.AiQuizRules.MAX_ATTEMPTS;

import backend.dev.PLA.configurations.AiConfig;
import backend.dev.PLA.dto.ai.EssayFeedback;
import backend.dev.PLA.dto.ai.EssayGradingInput;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.services.ai.AiQuizRules;
import backend.dev.PLA.services.ai.GeminiCaller;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Chấm một bài viết ở luồng nền: gọi LLM → kiểm tra → sai thì yêu cầu làm lại → lưu GRADED, lỗi thì FAILED (user bấm
 * chấm lại được). Client biết kết quả bằng cách polling GET /api/v1/quizzes/attempts/{attemptId}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class EssayGradingWorker extends GeminiCaller {
    ChatClient chatClient;
    EssayGradingPromptService promptService;
    EssayGradingService gradingService;

    @Async(AiConfig.AI_EXECUTOR)
    public void grade(Long attemptId, Long questionId) {
        try {
            Optional<EssayGradingInput> input = gradingService.loadPending(attemptId, questionId);
            if (input.isEmpty()) {
                return; // đã bị xoá hoặc không còn chờ chấm
            }
            EssayFeedback feedback = callUntilValid(input.get());
            if (gradingService.saveResult(attemptId, questionId, feedback)) {
                log.info("Chấm xong bài viết: lượt {}, câu {}", attemptId, questionId);
            }
        } catch (AppException e) {
            log.warn("Chấm bài viết lượt {} câu {} thất bại: {}", attemptId, questionId, e.getErrorCode());
            markFailed(attemptId, questionId);
        } catch (RuntimeException e) {
            log.error("Chấm bài viết lượt {} câu {} lỗi không xác định", attemptId, questionId, e);
            markFailed(attemptId, questionId);
        }
    }

    private EssayFeedback callUntilValid(EssayGradingInput input) {
        List<Message> messages = new ArrayList<>();
        messages.add(new UserMessage(promptService.buildPrompt(input)));
        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            String content = callLlm(chatClient, EssayGradingPromptService.SYSTEM_PROMPT, messages);
            List<String> errors;
            try {
                EssayFeedback feedback = AiQuizRules.isBlank(content) ? null : promptService.parse(content);
                errors = EssayGradingRules.validate(feedback);
                if (errors.isEmpty()) {
                    EssayGradingRules.clean(feedback, input.essay());
                    return feedback;
                }
            } catch (RuntimeException e) {
                errors = List.of("Không parse được JSON: " + e.getMessage());
            }
            log.warn("LLM trả kết quả chấm sai định dạng (lần {}/{}): {}", attempt, MAX_ATTEMPTS, errors);
            messages.add(new AssistantMessage(content == null ? "" : content));
            messages.add(new UserMessage(promptService.buildRetryPrompt(errors)));
        }
        throw new AppException(ErrorCode.AI_GENERATION_FAILED);
    }

    private void markFailed(Long attemptId, Long questionId) {
        try {
            gradingService.markFailed(attemptId, questionId);
        } catch (RuntimeException e) {
            // DB lỗi: bài kẹt PENDING, StaleEssayGradingCleanupJob sẽ đánh FAILED sau
            log.error("Không đánh dấu FAILED được cho bài viết lượt {} câu {}", attemptId, questionId, e);
        }
    }
}
