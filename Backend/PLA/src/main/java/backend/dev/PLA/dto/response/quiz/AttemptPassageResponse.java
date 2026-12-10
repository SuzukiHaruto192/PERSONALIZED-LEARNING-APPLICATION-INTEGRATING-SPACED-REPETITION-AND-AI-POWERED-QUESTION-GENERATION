package backend.dev.PLA.dto.response.quiz;

import java.util.List;
import lombok.*;
import lombok.experimental.FieldDefaults;

/**
 * Passage trong chi tiết một lượt đã nộp: thông tin passage (luôn kèm content/transcript) và questions[] = cặp
 * { question (kèm options và đáp án đúng), answer } của các câu thuộc passage, sắp theo position.
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class AttemptPassageResponse {
    Long id;
    Short position;
    String content;
    String audioUrl;
    long questionCount;
    List<AttemptQuestionResponse> questions;
}
