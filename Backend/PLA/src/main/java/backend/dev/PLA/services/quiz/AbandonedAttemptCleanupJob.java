package backend.dev.PLA.services.quiz;

import backend.dev.PLA.repositories.quiz.QuizAttemptRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.experimental.NonFinal;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dọn lượt làm bài bỏ dở: lượt chưa nộp đã bắt đầu quá app.attempt.abandon-after-days ngày. Nhờ vậy lượt dở dang
 * cũ không giữ chỗ trong uq_attempts_in_progress mãi; lần "bắt đầu" sau của user sẽ tạo lượt mới.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class AbandonedAttemptCleanupJob {
    QuizAttemptRepository quizAttemptRepository;
    Clock clock;

    @NonFinal
    @Value("${app.attempt.abandon-after-days}")
    int abandonAfterDays;

    // 3h sáng mỗi ngày theo giờ nghiệp vụ (app.timezone), không theo múi giờ của máy chủ
    @Scheduled(cron = "0 0 3 * * *", zone = "${app.timezone}")
    @Transactional(rollbackFor = Exception.class)
    public void deleteAbandonedAttempts() {
        Instant cutoff = clock.instant().minus(Duration.ofDays(abandonAfterDays));
        int deleted = quizAttemptRepository.deleteAbandonedBefore(cutoff);
        log.info("Đã xoá {} lượt làm bài bỏ dở bắt đầu trước {}", deleted, cutoff);
    }
}
