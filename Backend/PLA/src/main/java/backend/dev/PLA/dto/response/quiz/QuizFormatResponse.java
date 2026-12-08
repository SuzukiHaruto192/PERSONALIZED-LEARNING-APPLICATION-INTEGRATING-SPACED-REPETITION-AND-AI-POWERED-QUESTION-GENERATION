package backend.dev.PLA.dto.response.quiz;

import lombok.*;
import lombok.experimental.FieldDefaults;

/** Dạng bài (quiz_formats) của một skill, vd READING: Tin nhắn, Email... Dùng id làm formatId khi sinh quiz. */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class QuizFormatResponse {
    Short id;
    Short skillId;
    String code;
    String name;
    Integer sortOrder;
}
