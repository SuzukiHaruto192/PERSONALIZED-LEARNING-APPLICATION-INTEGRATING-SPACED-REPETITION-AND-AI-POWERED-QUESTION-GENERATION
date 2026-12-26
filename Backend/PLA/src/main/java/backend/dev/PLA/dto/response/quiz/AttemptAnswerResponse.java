package backend.dev.PLA.dto.response.quiz;

import backend.dev.PLA.dto.ai.EssayFeedback;
import backend.dev.PLA.enums.GradingStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import lombok.*;
import lombok.experimental.FieldDefaults;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class AttemptAnswerResponse {
    Long attemptId;
    Long questionId;
    Long selectedOptionId;
    String answerText;

    // Boolean để JSON đúng tên "isCorrect"; null với câu ESSAY (không chấm đúng / sai)
    Boolean isCorrect;

    // Chỉ có với câu ESSAY
    @JsonInclude(JsonInclude.Include.NON_NULL)
    GradingStatus gradingStatus;

    // Band 0 - 9 và nhận xét, chỉ có khi gradingStatus = GRADED
    @JsonInclude(JsonInclude.Include.NON_NULL)
    BigDecimal score;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    EssayFeedback feedback;
}
