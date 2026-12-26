package backend.dev.PLA.dto.request.Quiz;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.*;
import lombok.experimental.FieldDefaults;

/**
 * Một câu trả lời trong body POST /api/v1/quizzes/attempts/{attemptId}/submit. SINGLE_CHOICE gửi optionId, FILL_BLANK và ESSAY
 * gửi answerText. Bỏ trống cả hai = bỏ qua câu (được lưu, tính sai).
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class AttemptAnswerRequest {
    @NotNull(message = "ATTEMPT_QUESTION_ID_BLANK")
    @Schema(example = "15")
    Long questionId;

    @Schema(example = "31", nullable = true, description = "Chỉ dùng cho câu SINGLE_CHOICE")
    Long optionId;

    // Bài luận 250-400 từ thường dài 1500-2500 ký tự; câu FILL_BLANK giới hạn riêng 255 ở QuizAttemptService
    @Size(max = 10000, message = "ATTEMPT_ANSWER_TEXT_SIZE")
    @Schema(example = "goes", nullable = true, description = "Chỉ dùng cho câu FILL_BLANK và ESSAY")
    String answerText;
}
