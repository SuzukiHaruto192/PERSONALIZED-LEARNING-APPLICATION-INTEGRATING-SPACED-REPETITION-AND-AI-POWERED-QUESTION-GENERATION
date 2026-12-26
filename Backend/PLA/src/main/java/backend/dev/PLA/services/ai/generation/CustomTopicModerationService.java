package backend.dev.PLA.services.ai.generation;

import backend.dev.PLA.dto.ai.TopicModerationResult;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import lombok.AccessLevel;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Lớp 2 chặn chủ đề tự nhập không phù hợp: hỏi Gemini một lần ngắn, đồng bộ trong request POST /api/v1/quizzes (trước
 * khi tạo quiz GENERATING). Lớp 1 (heuristic, CustomTopicRules) đã loại chuỗi vô nghĩa rõ ràng trước đó.
 *
 * <p>FAIL-OPEN: Gemini lỗi (5xx, 429, timeout...) hoặc trả JSON không đọc được thì chỉ log và cho qua, không chặn người
 * dùng vì lỗi của dịch vụ AI. Tắt hẳn bằng app.quiz.topic-moderation.enabled=false.
 */
@Slf4j
@Service
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class CustomTopicModerationService {
    /** Lý do AI trả về chỉ để hiển thị kèm lỗi, cắt bớt cho gọn. */
    static final int REASON_MAX_LENGTH = 200;

    TopicModerationClient topicModerationClient;
    boolean enabled;

    public CustomTopicModerationService(
            TopicModerationClient topicModerationClient,
            @Value("${app.quiz.topic-moderation.enabled:true}") boolean enabled) {
        this.topicModerationClient = topicModerationClient;
        this.enabled = enabled;
    }

    /**
     * Ném AppException(CUSTOM_TOPIC_INVALID) khi AI đánh giá chủ đề không hợp lệ (kèm lý do nếu có). Mọi trường hợp
     * khác (hợp lệ, AI lỗi, đầu ra hỏng, đang tắt) đều cho qua.
     */
    public void check(String customTopic) {
        if (!enabled || customTopic == null || customTopic.isBlank()) {
            return;
        }
        TopicModerationResult result = topicModerationClient.moderate(customTopic);
        if (result == null || !Boolean.FALSE.equals(result.valid())) {
            return;
        }
        String reason = trimReason(result.reason());
        log.info("AI từ chối chủ đề tự nhập: {}", reason);
        if (reason == null) {
            throw new AppException(ErrorCode.CUSTOM_TOPIC_INVALID);
        }
        throw new AppException(
                ErrorCode.CUSTOM_TOPIC_INVALID, ErrorCode.CUSTOM_TOPIC_INVALID.getMessage() + ": " + reason);
    }

    private static String trimReason(String reason) {
        if (reason == null || reason.isBlank()) return null;
        String r = reason.strip();
        return r.length() > REASON_MAX_LENGTH ? r.substring(0, REASON_MAX_LENGTH) : r;
    }
}
