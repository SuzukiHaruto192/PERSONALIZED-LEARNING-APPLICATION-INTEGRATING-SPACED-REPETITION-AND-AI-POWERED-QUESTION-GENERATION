package backend.dev.PLA.dto.request.Quiz;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.*;
import lombok.experimental.FieldDefaults;

/** Query params của GET /api/v1/quizzes/attempts/recent: lấy các lượt nộp trong {@code days} ngày gần nhất. */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class RecentAttemptRequest {
    @Min(value = 1, message = "ATTEMPT_DAYS_INVALID")
    @Max(value = 90, message = "ATTEMPT_DAYS_INVALID")
    @Schema(
            description =
                    "Số ngày lịch gần nhất, tính cả hôm nay: lấy từ 0h của ngày (hôm nay - days + 1) theo múi giờ app",
            defaultValue = "90",
            minimum = "1",
            maximum = "90")
    @Builder.Default
    int days = 90;
}
