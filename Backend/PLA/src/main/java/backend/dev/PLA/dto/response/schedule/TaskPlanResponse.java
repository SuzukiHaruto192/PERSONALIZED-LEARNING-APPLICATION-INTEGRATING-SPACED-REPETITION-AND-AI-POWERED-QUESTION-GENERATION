package backend.dev.PLA.dto.response.schedule;

import java.time.Instant;
import java.time.LocalDate;
import lombok.*;
import lombok.experimental.FieldDefaults;

/** Kế hoạch học (study_plans) trả về cho client. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class TaskPlanResponse {
    Long id;
    String title;
    String description;
    LocalDate endDate;
    Boolean isActive;
    Instant createdAt;
}
