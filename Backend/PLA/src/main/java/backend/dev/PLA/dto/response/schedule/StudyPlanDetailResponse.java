package backend.dev.PLA.dto.response.schedule;

import java.util.List;
import lombok.*;
import lombok.experimental.FieldDefaults;

/** Chi tiết kế hoạch học: thông tin kế hoạch + các công việc, mỗi công việc kèm các ngày học. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class StudyPlanDetailResponse {
    TaskPlanResponse plan;
    // Theo thứ tự tạo (id tăng dần)
    List<StudyTaskResponse> tasks;
}
