package backend.dev.PLA.services.ai;

import static backend.dev.PLA.services.ai.AiQuizRules.MAX_ATTEMPTS;

import backend.dev.PLA.configurations.AiConfig;
import backend.dev.PLA.dto.ai.GeneratedQuiz;
import backend.dev.PLA.exceptions.AiOutputInvalidException;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.services.tts.QuizAudioService;
import java.util.ArrayList;
import java.util.List;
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
 * Phần chạy nền của luồng sinh quiz: gọi LLM → kiểm tra (QuizOutputValidator) → sai thì gửi lỗi cho LLM làm lại → ghi
 * nội dung vào quiz GENERATING (READY), lỗi thì đánh FAILED. Client biết kết quả bằng cách polling GET
 * /api/v1/quizzes/{id}.
 *
 * <p>Tách thành bean riêng vì @Async chỉ có tác dụng khi gọi qua proxy từ bean khác (AIGenerativeService).
 */
@Slf4j
@Component
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class QuizGenerationWorker {
    // Bean khai báo trong AiConfig, đã gắn sẵn system prompt
    ChatClient chatClient;
    QuizPromptService quizPromptService;
    QuizOutputValidator quizOutputValidator;
    GeneratedQuizSaveService generatedQuizSaveService;
    QuizAudioService quizAudioService;

    /**
     * Chạy trên pool aiExecutor. Ném TaskRejectedException ngay tại chỗ gọi nếu pool và hàng đợi đều đầy. Mọi lỗi bên
     * trong đều được bắt và chuyển quiz sang FAILED (lỗi của method @Async void không về được tới caller).
     */
    @Async(AiConfig.AI_EXECUTOR)
    public void generate(Long quizId, String prompt, int questionCount, boolean listening) {
        try {
            GeneratedQuiz quiz = callUntilValid(prompt, questionCount);
            // Listening: đọc từng đoạn văn thành audio trước khi mở transaction ghi quiz (gọi mạng lâu)
            List<String> audioUrls = listening ? quizAudioService.createAudio(quizId, quiz.getPassages()) : List.of();
            if (saveWithAudio(quizId, quiz, audioUrls)) {
                log.info("Sinh xong quiz {}", quizId);
            }
        } catch (AppException e) {
            log.warn("Sinh quiz {} thất bại: {}", quizId, e.getErrorCode());
            markFailed(quizId);
        } catch (RuntimeException e) {
            log.error("Sinh quiz {} lỗi không xác định", quizId, e);
            markFailed(quizId);
        }
    }

    /** Lưu quiz; không lưu được (lỗi hoặc quiz không còn GENERATING) thì xoá audio đã upload để khỏi rác Cloudinary. */
    private boolean saveWithAudio(Long quizId, GeneratedQuiz quiz, List<String> audioUrls) {
        boolean saved = false;
        try {
            saved = generatedQuizSaveService.fill(quizId, quiz, audioUrls);
            return saved;
        } finally {
            if (!saved && !audioUrls.isEmpty()) {
                quizAudioService.deleteAudio(quizId, audioUrls.size());
            }
        }
    }

    private void markFailed(Long quizId) {
        try {
            generatedQuizSaveService.markFailed(quizId);
        } catch (RuntimeException e) {
            // DB lỗi: quiz kẹt GENERATING, StaleQuizGenerationCleanupJob sẽ đánh FAILED sau
            log.error("Không đánh dấu FAILED được cho quiz {}", quizId, e);
        }
    }

    /**
     * Gọi LLM tối đa MAX_ATTEMPTS lần. Mỗi lần sai chuẩn: đưa câu trả lời cũ + danh sách lỗi vào context (để LLM biết
     * mình đã trả gì và sai ở đâu) rồi yêu cầu làm lại.
     */
    GeneratedQuiz callUntilValid(String prompt, int questionCount) {
        List<Message> messages = new ArrayList<>();
        messages.add(new UserMessage(prompt));

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            String content = callLlm(messages);
            try {
                return quizOutputValidator.validate(content, questionCount);
            } catch (AiOutputInvalidException e) {
                log.warn("LLM trả quiz sai định dạng (lần {}/{}): {}", attempt, MAX_ATTEMPTS, e.getErrors());
                messages.add(new AssistantMessage(content == null ? "" : content));
                messages.add(new UserMessage(quizPromptService.buildRetryPrompt(e.getErrors())));
            }
        }
        throw new AppException(ErrorCode.AI_GENERATION_FAILED);
    }

    /**
     * Một lần gọi Gemini. Lỗi phía AI (429 hết quota, 5xx, timeout, sai API key...) do Spring AI ném ra là
     * RuntimeException; đổi thành AI_SERVICE_UNAVAILABLE. Không thử lại vì lỗi này thường không tự hết ngay.
     */
    private String callLlm(List<Message> messages) {
        try {
            return chatClient.prompt().messages(messages).call().content();
        } catch (RuntimeException e) {
            log.error("Gọi Gemini thất bại: {}", e.getMessage(), e);
            throw new AppException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        }
    }
}
