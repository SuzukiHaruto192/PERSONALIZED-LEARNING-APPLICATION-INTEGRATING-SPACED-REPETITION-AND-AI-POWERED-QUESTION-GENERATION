package backend.dev.PLA.dto.response.schedule;

import java.util.List;
import lombok.*;
import lombok.experimental.FieldDefaults;

/** Công việc trong kế hoạch học (study_tasks) trả về cho client. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class StudyTaskResponse {
    Long id;
    Long planId;
    String title;
    Short durationMinutes;
    // Đã sắp tăng dần: 1 = Thứ 2 ... 7 = Chủ nhật
    List<Short> daysOfWeek;
    // Các ngày học của công việc (study_task_days) kèm trạng thái hoàn thành, ngày tăng dần
    List<StudyTaskDayResponse> savedDates;
}
