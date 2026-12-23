package backend.dev.PLA.dto.request.schedule;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import lombok.*;
import lombok.experimental.FieldDefaults;

/**
 * Body tạo kế hoạch học (bảng study_plans). id, user_id và created_at do server gán nên không có ở đây, client có gửi
 * thì bị bỏ qua.
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
@JsonIgnoreProperties(ignoreUnknown = true)
public class TaskPlanRequest {
    @NotBlank(message = "STUDY_PLAN_TITLE_BLANK")
    @Size(max = 100, message = "STUDY_PLAN_TITLE_SIZE")
    @Schema(example = "Ôn IELTS Listening tháng 1", maxLength = 100)
    String title;

    @Size(max = 255, message = "STUDY_PLAN_DESCRIPTION_SIZE")
    @Schema(example = "Mỗi buổi nghe 1 bài Part 1 rồi chép chính tả", maxLength = 255, nullable = true)
    String description;

    // Ngày kết thúc kế hoạch, không được trước hôm nay (kiểm tra ở service theo Clock nghiệp vụ)
    @NotNull(message = "STUDY_PLAN_END_DATE_BLANK")
    @Schema(example = "2027-01-31", type = "string", format = "date", description = "Ngày kết thúc kế hoạch")
    LocalDate endDate;

    // Không gửi thì mặc định true
    @Schema(example = "true", nullable = true, description = "Kế hoạch có đang được áp dụng không, mặc định true")
    Boolean isActive;
}
