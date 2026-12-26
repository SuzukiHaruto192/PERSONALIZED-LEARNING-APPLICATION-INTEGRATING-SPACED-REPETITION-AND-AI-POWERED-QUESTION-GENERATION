package backend.dev.PLA.services.ai.generation;

import backend.dev.PLA.repositories.quiz.QuizRepository;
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
 * Đánh FAILED cho quiz kẹt ở GENERATING quá app.quiz.generation-timeout-minutes phút: app tắt / crash khi worker đang
 * chạy, task còn trong hàng đợi lúc tắt app, hoặc worker không ghi được FAILED. Nếu không, client polling mãi và user
 * không xoá được quiz (quiz GENERATING bị chặn sửa / xoá).
 *
 * <p>Worker trả kết quả muộn sau mốc này sẽ bị bỏ qua (GeneratedQuizSaveService.fill chỉ ghi khi quiz còn GENERATING).
 */
@Slf4j
@Component
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class StaleQuizGenerationCleanupJob {
    QuizRepository quizRepository;
    Clock clock;

    @NonFinal
    @Value("${app.quiz.generation-timeout-minutes}")
    int generationTimeoutMinutes;

    @Scheduled(fixedDelayString = "PT5M", initialDelayString = "PT1M")
    @Transactional(rollbackFor = Exception.class)
    public void failStaleGenerations() {
        Instant cutoff = clock.instant().minus(Duration.ofMinutes(generationTimeoutMinutes));
        int failed = quizRepository.markStaleGeneratingFailed(cutoff);
        if (failed > 0) {
            log.warn("Đã đánh FAILED {} quiz kẹt ở GENERATING tạo trước {}", failed, cutoff);
        }
    }
}
