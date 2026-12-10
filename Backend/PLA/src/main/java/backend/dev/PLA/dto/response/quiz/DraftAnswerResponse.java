package backend.dev.PLA.dto.response.quiz;

import lombok.*;
import lombok.experimental.FieldDefaults;

/** Một đáp án nháp của lượt chưa nộp (cũng là dạng phần tử lưu trong cột JSONB quiz_attempts.draft_answers). */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class DraftAnswerResponse {
    Long questionId;
    Long optionId;
    String answerText;
}
