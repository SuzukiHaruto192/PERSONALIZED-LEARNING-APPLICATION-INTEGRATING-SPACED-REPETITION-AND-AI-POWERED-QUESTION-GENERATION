package backend.dev.PLA.dto.request.schedule;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import lombok.*;
import lombok.experimental.FieldDefaults;

/**
 * Body tạo công việc trong kế hoạch học (bảng study_tasks). id do server gán; plan_id lấy từ đường dẫn
 * /study-plans/{planId}/tasks nên không có ở đây. daysOfWeek nhận dạng mảng số, service sắp xếp rồi ghép thành chuỗi
 * "1,3,5" lưu vào cột days_of_week.
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
@JsonIgnoreProperties(ignoreUnknown = true)
public class StudyTaskRequest {
    @NotBlank(message = "STUDY_TASK_TITLE_BLANK")
    @Size(max = 100, message = "STUDY_TASK_TITLE_SIZE")
    @Schema(example = "Luyện nghe IELTS Part 1", maxLength = 100)
    String title;

    @NotNull(message = "STUDY_TASK_DURATION_BLANK")
    @Min(value = 5, message = "STUDY_TASK_DURATION_OUT_OF_RANGE")
    @Max(value = 600, message = "STUDY_TASK_DURATION_OUT_OF_RANGE")
    @Schema(example = "30", minimum = "5", maximum = "600", description = "Số phút học mỗi buổi")
    Short durationMinutes;

    // Set để bỏ trùng (client gửi [1, 1, 3] vẫn chỉ là T2, T4)
    @NotEmpty(message = "STUDY_TASK_DAYS_BLANK")
    @ArraySchema(
            schema = @Schema(minimum = "1", maximum = "7"),
            arraySchema = @Schema(example = "[1, 3, 5]", description = "Các thứ lặp lại: 1 = Thứ 2 ... 7 = Chủ nhật"))
    Set<
                    @NotNull(message = "STUDY_TASK_DAY_INVALID") @Min(value = 1, message = "STUDY_TASK_DAY_INVALID")
                    @Max(value = 7, message = "STUDY_TASK_DAY_INVALID") Short>
            daysOfWeek;

    // Các ngày chính xác của công việc, định dạng yyyy-MM-dd; mỗi ngày thành 1 dòng study_task_days
    @NotEmpty(message = "STUDY_TASK_SAVED_DATE_BLANK")
    @ArraySchema(
            schema = @Schema(type = "string", format = "date"),
            arraySchema =
                    @Schema(example = "[\"2026-12-21\", \"2026-12-23\"]", description = "Các ngày học của công việc"))
    List<@NotNull(message = "STUDY_TASK_SAVED_DATE_BLANK") LocalDate> savedDates;
}
