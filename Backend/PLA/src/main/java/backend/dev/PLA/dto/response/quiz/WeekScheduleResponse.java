package backend.dev.PLA.dto.response.quiz;

import java.time.LocalDate;
import lombok.*;
import lombok.experimental.FieldDefaults;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class WeekScheduleResponse {
    LocalDate nextReviewDate;
    DueTopicProgressResponse dueTopicProgressResponse;
}
