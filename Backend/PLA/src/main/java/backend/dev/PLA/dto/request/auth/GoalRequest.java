package backend.dev.PLA.dto.request.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.*;
import lombok.experimental.FieldDefaults;

/** Body đặt mục tiêu: ghi đè cả điểm và hạn. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class GoalRequest {
    @NotNull(message = "TARGET_SCORE_BLANK")
    @DecimalMin(value = "0.0", message = "TARGET_SCORE_MIN")
    @DecimalMax(value = "10.0", message = "TARGET_SCORE_MAX")
    @Schema(example = "8.0", description = "Điểm mục tiêu, thang 0 - 10")
    BigDecimal targetScore;

    // Không được trước hôm nay (kiểm tra ở service theo Clock nghiệp vụ)
    @Schema(example = "2027-03-31", nullable = true, description = "Hạn đạt mục tiêu, null = không đặt hạn")
    LocalDate targetDate;
}
