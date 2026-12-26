package backend.dev.PLA.services.ai.grading;

import backend.dev.PLA.repositories.quiz.AttemptSubjectiveAnswerRepository;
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

/** Đánh FAILED bài viết kẹt ở PENDING quá hạn (app tắt khi đang chấm) để user bấm chấm lại được. */
@Slf4j
@Component
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class StaleEssayGradingCleanupJob {
    AttemptSubjectiveAnswerRepository answerRepository;
    Clock clock;

    @NonFinal
    @Value("${app.attempt.grading-timeout-minutes}")
    int gradingTimeoutMinutes;

    @Scheduled(fixedDelayString = "PT5M", initialDelayString = "PT1M")
    @Transactional(rollbackFor = Exception.class)
    public void failStaleGradings() {
        Instant cutoff = clock.instant().minus(Duration.ofMinutes(gradingTimeoutMinutes));
        int failed = answerRepository.markStalePendingFailed(cutoff);
        if (failed > 0) {
            log.warn("Đã đánh FAILED {} bài viết chờ chấm từ trước {}", failed, cutoff);
        }
    }
}
