package backend.dev.PLA.services.ai;

import static backend.dev.PLA.services.ai.AiQuizRules.*;

import backend.dev.PLA.configurations.AiConfig;
import backend.dev.PLA.dto.ai.GeneratedQuiz;
import backend.dev.PLA.exceptions.AiOutputInvalidException;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.services.tts.QuizAudioService;
import com.google.genai.errors.ClientException;
import com.google.genai.errors.ServerException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
    public void generate(Long quizId, String prompt, int questionCount, String skillCode) {
        try {
            GeneratedQuiz quiz = callUntilValid(prompt, questionCount, isEssay(skillCode));
            // Listening: đọc từng đoạn văn thành audio trước khi mở transaction ghi quiz (gọi mạng lâu)
            List<String> audioUrls =
                    needsAudio(skillCode) ? quizAudioService.createAudio(quizId, quiz.getPassages()) : List.of();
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
    GeneratedQuiz callUntilValid(String prompt, int questionCount, boolean essay) {
        List<Message> messages = new ArrayList<>();
        messages.add(new UserMessage(prompt));

        for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
            String content = callLlm(messages);
            try {
                return quizOutputValidator.validate(content, questionCount, essay);
            } catch (AiOutputInvalidException e) {
                log.warn("LLM trả quiz sai định dạng (lần {}/{}): {}", attempt, MAX_ATTEMPTS, e.getErrors());
                messages.add(new AssistantMessage(content == null ? "" : content));
                messages.add(new UserMessage(quizPromptService.buildRetryPrompt(e.getErrors())));
            }
        }
        throw new AppException(ErrorCode.AI_GENERATION_FAILED);
    }

    /**
     * Thời gian chờ trước mỗi lần gọi lại khi Gemini báo lỗi 5xx (vd 503 "model is currently experiencing high
     * demand"). Lỗi quá tải thường hết sau vài giây nên thử lại tối đa 3 lần, tổng chờ 17 giây.
     */
    static final long[] SERVER_ERROR_BACKOFF_MS = {2_000, 5_000, 10_000};

    /**
     * Thời gian chờ trước mỗi lần gọi lại khi Gemini báo 429 (hết quota / vượt giới hạn request mỗi phút). Giới hạn
     * theo phút sẽ hồi sau tối đa 1 phút nên thử lại tối đa 6 lần, tổng chờ khoảng 3 phút, vẫn kém xa
     * app.quiz.generation-timeout-minutes. Nếu Gemini gợi ý thời gian chờ ("retry in 37s") lâu hơn thì chờ theo gợi ý
     * (không quá QUOTA_MAX_WAIT_MS). Hết quota theo ngày thì 6 lần đều lỗi và quiz bị đánh FAILED.
     */
    static final long[] QUOTA_BACKOFF_MS = {5_000, 10_000, 20_000, 30_000, 60_000, 60_000};

    static final long QUOTA_MAX_WAIT_MS = 90_000;

    private static final Pattern RETRY_DELAY = Pattern.compile("retry in ([0-9]+(?:\\.[0-9]+)?)\\s*s");

    /**
     * Một lần gọi Gemini, có tự gọi lại với hai loại lỗi tạm thời (Spring AI không tự thử lại vì nó bọc lỗi của SDK
     * thành RuntimeException thường):
     *
     * <ul>
     *   <li>5xx (quá tải phía Google): chờ theo SERVER_ERROR_BACKOFF_MS, tối đa 3 lần.
     *   <li>429 (hết quota / vượt rate limit): chờ theo QUOTA_BACKOFF_MS, tối đa 6 lần.
     * </ul>
     *
     * Hai bộ đếm tính riêng. Lỗi khác (sai API key / model, request sai...) hoặc đã hết số lần thử thì đổi thành
     * AI_SERVICE_UNAVAILABLE.
     */
    private String callLlm(List<Message> messages) {
        int serverRetries = 0;
        int quotaRetries = 0;
        while (true) {
            try {
                return chatClient.prompt().messages(messages).call().content();
            } catch (RuntimeException e) {
                String reason = rootMessage(e);
                if (isServerError(e) && serverRetries < SERVER_ERROR_BACKOFF_MS.length) {
                    long wait = SERVER_ERROR_BACKOFF_MS[serverRetries++];
                    log.warn(
                            "Gemini lỗi phía server ({}), thử lại sau {} ms (lần {}/{})",
                            reason,
                            wait,
                            serverRetries,
                            SERVER_ERROR_BACKOFF_MS.length);
                    pause(wait);
                    continue;
                }
                if (isQuotaExceeded(e) && quotaRetries < QUOTA_BACKOFF_MS.length) {
                    long wait = quotaWait(QUOTA_BACKOFF_MS[quotaRetries++], reason);
                    log.warn(
                            "Gemini báo hết quota / vượt rate limit (429: {}), thử lại sau {} ms (lần {}/{})",
                            reason,
                            wait,
                            quotaRetries,
                            QUOTA_BACKOFF_MS.length);
                    pause(wait);
                    continue;
                }
                if (isQuotaExceeded(e)) {
                    log.error(
                            "Gemini vẫn báo hết quota sau {} lần thử lại, có thể đã hết quota theo ngày: {}",
                            QUOTA_BACKOFF_MS.length,
                            reason,
                            e);
                } else if (isServerError(e)) {
                    log.error(
                            "Gemini vẫn lỗi phía server sau {} lần thử lại: {}",
                            SERVER_ERROR_BACKOFF_MS.length,
                            reason,
                            e);
                } else {
                    log.error("Gọi Gemini thất bại: {}", e.getMessage(), e);
                }
                throw new AppException(ErrorCode.AI_SERVICE_UNAVAILABLE);
            }
        }
    }

    /** Có ServerException (HTTP 5xx) của SDK google-genai trong chuỗi cause hay không. */
    static boolean isServerError(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof ServerException) {
                return true;
            }
        }
        return false;
    }

    /**
     * Có ClientException 429 trong chuỗi cause hay không. SDK ghi mã HTTP ở đầu message (vd "429 . You exceeded your
     * current quota..."), status là RESOURCE_EXHAUSTED.
     */
    static boolean isQuotaExceeded(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause() == t ? null : t.getCause()) {
            if (t instanceof ClientException) {
                String message = t.getMessage() == null ? "" : t.getMessage();
                return message.startsWith("429") || message.contains("RESOURCE_EXHAUSTED");
            }
        }
        return false;
    }

    /** Chờ theo bảng backoff, hoặc lâu hơn nếu Gemini gợi ý "retry in Xs" (tối đa QUOTA_MAX_WAIT_MS). */
    static long quotaWait(long backoff, String message) {
        if (message == null) {
            return backoff;
        }
        Matcher m = RETRY_DELAY.matcher(message);
        if (!m.find()) {
            return backoff;
        }
        long suggested = (long) Math.ceil(Double.parseDouble(m.group(1)) * 1000);
        return Math.min(Math.max(backoff, suggested), QUOTA_MAX_WAIT_MS);
    }

    private static String rootMessage(Throwable e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) {
            t = t.getCause();
        }
        return t.getMessage();
    }

    /** Tách riêng để test ghi đè, không phải chờ thật. */
    protected void pause(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            // App đang tắt: dừng thử lại, quiz sẽ bị đánh FAILED
            Thread.currentThread().interrupt();
            throw new AppException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        }
    }
}
