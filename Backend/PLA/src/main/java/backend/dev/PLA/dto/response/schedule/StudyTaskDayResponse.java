package backend.dev.PLA.dto.response.schedule;

import java.time.LocalDate;
import lombok.*;
import lombok.experimental.FieldDefaults;

/** Một ngày học của công việc (study_task_days) và trạng thái hoàn thành. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class StudyTaskDayResponse {
    LocalDate date;
    Boolean isCompleted;
}
