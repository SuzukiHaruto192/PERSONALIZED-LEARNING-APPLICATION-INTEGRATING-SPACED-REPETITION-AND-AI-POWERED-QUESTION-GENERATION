package backend.dev.PLA.dto.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * Kết quả AI kiểm duyệt chủ đề tự nhập (CustomTopicModerationService). valid null = AI trả thiếu field, xử lý như
 * không kiểm duyệt được (cho qua).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TopicModerationResult(Boolean valid, String reason) {}
