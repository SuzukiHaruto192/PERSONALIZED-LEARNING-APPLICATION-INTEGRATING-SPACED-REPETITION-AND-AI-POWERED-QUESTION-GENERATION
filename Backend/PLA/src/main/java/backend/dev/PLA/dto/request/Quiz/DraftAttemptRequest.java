package backend.dev.PLA.dto.request.Quiz;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import jakarta.validation.Valid;
import java.util.List;
import lombok.*;
import lombok.experimental.FieldDefaults;

/**
 * Body của PUT /api/v1/quizzes/attempts/{attemptId}/draft. Ghi đè toàn bộ nháp: gửi đủ các câu đã làm. Danh sách rỗng
 * (hoặc null) = xoá nháp. Mỗi phần tử cùng dạng với câu trả lời khi nộp bài.
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
@JsonIgnoreProperties(ignoreUnknown = true)
public class DraftAttemptRequest {
    @Valid
    List<AttemptAnswerRequest> answers;
}
