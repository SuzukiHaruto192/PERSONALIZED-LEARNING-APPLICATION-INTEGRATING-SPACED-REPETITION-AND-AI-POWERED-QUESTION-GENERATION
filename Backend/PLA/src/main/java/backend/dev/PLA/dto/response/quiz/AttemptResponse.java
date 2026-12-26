package backend.dev.PLA.dto.response.quiz;

import backend.dev.PLA.enums.GradingStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import lombok.*;
import lombok.experimental.FieldDefaults;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class AttemptResponse {
    Long id;

    RefResponse quiz;

    SkillRefResponse skill;

    RefResponse topic;
    String customTopic;

    Instant startedAt;
    Instant submittedAt;
    Integer correctCount;
    Integer totalQuestions;
    // Thang 10, chỉ tính câu có đáp án cố định; null với đề toàn bài viết
    Double score;

    // Lượt có bài viết: band 0 - 9 (null khi chưa chấm xong) và trạng thái chấm
    @JsonInclude(JsonInclude.Include.NON_NULL)
    BigDecimal bandScore;

    @JsonInclude(JsonInclude.Include.NON_NULL)
    GradingStatus gradingStatus;

    // Response nộp bài và lịch sử theo quiz: danh sách câu phẳng
    @JsonInclude(JsonInclude.Include.NON_NULL)
    List<AttemptQuestionResponse> questions;

    // Chi tiết một lượt (GET /quizzes/attempts/{attemptId}): câu hỏi lồng trong passage
    @JsonInclude(JsonInclude.Include.NON_NULL)
    List<AttemptPassageResponse> passages;

    // Lượt chưa nộp (bắt đầu / tiếp tục làm, lưu nháp): đáp án nháp đã lưu, [] nếu chưa có
    @JsonInclude(JsonInclude.Include.NON_NULL)
    List<DraftAnswerResponse> draftAnswers;
}
