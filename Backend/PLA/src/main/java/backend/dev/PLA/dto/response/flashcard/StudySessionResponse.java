package backend.dev.PLA.dto.response.flashcard;

import java.util.List;
import lombok.*;
import lombok.experimental.FieldDefaults;

/**
 * Phiên học hôm nay: thẻ đến hạn (quá hạn lâu nhất trước) rồi tới tối đa N thẻ mới mỗi deck
 * (N = app.flashcard.new-cards-per-day trừ số thẻ mới đã học hôm nay).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class StudySessionResponse {
    // Tổng số thẻ đến hạn (có thể lớn hơn số thẻ đến hạn trong phiên)
    long dueTotal;
    // Số thẻ đến hạn có trong phiên (tối đa app.flashcard.max-due-per-session)
    int dueCount;
    // Số thẻ mới có trong phiên
    int newCount;
    // Giới hạn thẻ mới mỗi ngày của mỗi deck
    int newCardsPerDay;
    // Thẻ đến hạn trước, thẻ mới sau
    List<DeckFlashCardResponse> cards;
}
