package backend.dev.PLA.dto.response.quiz;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.*;
import lombok.experimental.FieldDefaults;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class PassageResponse {
    Long id;
    Long quizId;
    Short position;
    String content;
    String audioUrl;
    long questionCount;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    List<QuestionResponse> questions;
}
