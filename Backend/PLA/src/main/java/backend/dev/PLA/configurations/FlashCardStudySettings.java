package backend.dev.PLA.configurations;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.experimental.FieldDefaults;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Cấu hình phiên học flashcard (application.yml: app.flashcard), dùng chung cho thống kê deck và GET /flashcards/new. */
@Getter
@Component
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class FlashCardStudySettings {
    /** Số thẻ mới tối đa được học lần đầu mỗi ngày, tính riêng cho từng deck. */
    int newCardsPerDay;

    /** Tổng số thẻ mới tối đa trả về trong một lần gọi GET /flashcards/new (gộp mọi deck). */
    int maxNewPerSession;

    public FlashCardStudySettings(
            @Value("${app.flashcard.new-cards-per-day:20}") int newCardsPerDay,
            @Value("${app.flashcard.max-new-per-session:50}") int maxNewPerSession) {
        this.newCardsPerDay = newCardsPerDay;
        this.maxNewPerSession = maxNewPerSession;
    }
}
