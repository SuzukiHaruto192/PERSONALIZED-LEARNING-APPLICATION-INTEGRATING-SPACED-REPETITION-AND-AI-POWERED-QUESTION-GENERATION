package backend.dev.PLA.dto.response.flashcard;

import lombok.*;
import lombok.experimental.FieldDefaults;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class DeckStatsResponse {
    long totalCards;
    long dueToday;
    long newCards;
    long learning;
    long review;
    long relearning;
    // Số thẻ mới đã học lần đầu hôm nay
    long newIntroducedToday;
    // Số thẻ mới còn được học hôm nay: min(newCards, giới hạn mỗi ngày - newIntroducedToday)
    long newAvailableToday;
    // Số thẻ của phiên học hôm nay: dueToday + newAvailableToday
    long studyToday;
}
