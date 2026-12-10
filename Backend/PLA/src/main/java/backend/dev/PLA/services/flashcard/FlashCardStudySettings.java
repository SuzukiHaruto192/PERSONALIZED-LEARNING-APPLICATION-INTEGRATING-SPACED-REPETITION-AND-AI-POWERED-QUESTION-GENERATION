package backend.dev.PLA.services.flashcard;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Cấu hình phiên học flashcard (application.yml: app.flashcard). */
@Getter
@Component
public class FlashCardStudySettings {
    /** Số thẻ mới tối đa được học lần đầu mỗi ngày, tính riêng cho từng deck. */
    @Value("${app.flashcard.new-cards-per-day:20}")
    private int newCardsPerDay;

    /** Số thẻ đến hạn tối đa trả về trong một phiên học. */
    @Value("${app.flashcard.max-due-per-session:200}")
    private int maxDuePerSession;
}
