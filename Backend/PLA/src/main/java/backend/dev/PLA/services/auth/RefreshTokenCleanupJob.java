package backend.dev.PLA.services.auth;

import backend.dev.PLA.repositories.auth.RefreshTokenRepository;
import backend.dev.PLA.repositories.quiz.QuizAttemptRepository;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.experimental.NonFinal;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

@Slf4j
@Component
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class RefreshTokenCleanupJob {
    RefreshTokenRepository refreshTokenRepository;
    Clock clock;

    @NonFinal
    @Value("${app.attempt.abandon-after-days}")
    int abandonAfterDays;

    @Scheduled(cron = "0 0 3 * * *", zone = "${app.timezone}")
    @Transactional(rollbackFor = Exception.class)
    public void deleteStaleTokens() {
        Instant now = clock.instant();
        int deleted = refreshTokenRepository.deleteStale(now, now.minus(Duration.ofDays(1)));
        log.info("Đã xoá {} refresh token hết hạn / đã thu hồi", deleted);
    }
}
