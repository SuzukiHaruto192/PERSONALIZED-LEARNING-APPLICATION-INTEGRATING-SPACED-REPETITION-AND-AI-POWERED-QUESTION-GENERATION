package backend.dev.PLA.dto.request.Quiz;

import backend.dev.PLA.annotation.CheckDateSchedule;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import lombok.*;
import lombok.experimental.FieldDefaults;
import org.springframework.format.annotation.DateTimeFormat;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
@CheckDateSchedule
@FieldDefaults(level = AccessLevel.PRIVATE)
public class WeekScheduleRequest {
    @NotNull(message = "SCHEDULE_DATE_REQUIRED")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    LocalDate startDate;

    @NotNull(message = "SCHEDULE_DATE_REQUIRED")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    LocalDate endDate;
}
