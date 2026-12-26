package backend.dev.PLA.dto.request.Quiz;

import backend.dev.PLA.annotation.MeaningfulCustomTopic;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;
import lombok.experimental.FieldDefaults;

/**
 * Body của POST /api/v1/quizzes (sinh quiz bằng AI). difficulty do người dùng chọn, server chỉnh nhẹ theo trình độ +
 * FSRS. Các field server tự gán (id, status, createdBy, createdAt) không có ở đây,
 * client có gửi thì bị bỏ qua.
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
@JsonIgnoreProperties(ignoreUnknown = true)
public class QuizRequest {
    @NotBlank(message = "QUIZ_TITLE_BLANK")
    @Schema(example = "Present Simple - Daily routines", maxLength = 200)
    String title;

    @Schema(example = "Luyện thì hiện tại đơn qua chủ đề sinh hoạt hằng ngày", nullable = true)
    String description;

    @NotNull(message = "SKILL_BLANK")
    @Schema(example = "1")
    Short skillId;

    @Schema(example = "12", nullable = true, description = "Có topicId thì không được có customTopic")
    Long topicId;

    @Size(max = 200, message = "CUSTOM_TOPIC_SIZE")
    @MeaningfulCustomTopic
    @Schema(
            nullable = true,
            description = "Chủ đề tự nhập khi không có topicId. Chuỗi vô nghĩa / không phù hợp bị từ chối"
                    + " (CUSTOM_TOPIC_INVALID)")
    String customTopic;

    @NotNull(message = "QUIZ_DIFFICULTY_BLANK")
    @Min(value = 1, message = "QUIZ_DIFFICULTY_OUT_OF_RANGE")
    @Max(value = 5, message = "QUIZ_DIFFICULTY_OUT_OF_RANGE")
    @Schema(
            example = "3",
            minimum = "1",
            maximum = "5",
            description = "Độ khó người dùng chọn: 1 (dễ) - 5 (khó). Server chỉnh ±1 theo current_score (<5.0 giảm,"
                    + " >8.0 tăng) và ±1 theo tiến độ ôn FSRS của topic, kẹp trong 1-5")
    Short difficulty;

    @Schema(example = "3", nullable = true, description = "Phải thuộc skill đã chọn")
    Short formatId;

    @NotNull(message = "QUIZ_QUESTION_COUNT_BLANK")
    @Min(value = 20, message = "QUIZ_QUESTION_COUNT_OUT_OF_RANGE")
    @Max(value = 40, message = "QUIZ_QUESTION_COUNT_OUT_OF_RANGE")
    @Schema(
            example = "20",
            minimum = "20",
            maximum = "40",
            description = "Số câu hỏi AI sinh ra. Skill WRITING bỏ qua giá trị này: mỗi đề luôn có 1 câu ESSAY")
    Integer questionCount;

    @JsonIgnore
    @AssertTrue(message = "QUIZ_TITLE_SIZE")
    public boolean isTitleSizeValid() {
        return title == null || title.trim().length() <= 200;
    }

    @JsonIgnore
    @AssertTrue(message = "QUIZ_TOPIC_EXACTLY_ONE")
    public boolean isExactlyOneTopic() {
        boolean hasCustomTopic = customTopic != null && !customTopic.isBlank();
        return (topicId != null) != hasCustomTopic;
    }
}
