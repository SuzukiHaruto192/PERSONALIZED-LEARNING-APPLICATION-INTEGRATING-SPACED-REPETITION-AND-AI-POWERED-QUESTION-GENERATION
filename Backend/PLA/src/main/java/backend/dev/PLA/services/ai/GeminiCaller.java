package backend.dev.PLA.services.ai;

import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import com.google.genai.errors.ClientException;
import com.google.genai.errors.ServerException;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;

/** Gọi Gemini có thử lại khi quá tải (5xx) hoặc hết quota (429), dùng chung cho worker sinh quiz và chấm bài viết. */
@Slf4j
public abstract class GeminiCaller {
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
     *
     * @param systemPrompt null thì dùng system prompt mặc định của ChatClient (sinh quiz)
     */
    protected String callLlm(ChatClient chatClient, String systemPrompt, List<Message> messages) {
        int serverRetries = 0;
        int quotaRetries = 0;
        while (true) {
            try {
                ChatClient.ChatClientRequestSpec request = chatClient.prompt();
                if (systemPrompt != null) {
                    request = request.system(systemPrompt);
                }
                return request.messages(messages).call().content();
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
    public static boolean isServerError(Throwable e) {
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
            // App đang tắt: dừng thử lại, việc đang làm sẽ bị đánh FAILED
            Thread.currentThread().interrupt();
            throw new AppException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        }
    }
}
