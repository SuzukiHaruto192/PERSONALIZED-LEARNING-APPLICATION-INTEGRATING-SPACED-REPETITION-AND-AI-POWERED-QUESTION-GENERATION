package backend.dev.PLA.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import backend.dev.PLA.repositories.quiz.QuizAttemptRepository;
import backend.dev.PLA.services.quiz.AbandonedAttemptCleanupJob;
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
class AbandonedAttemptCleanupJobTest {
    static final Instant NOW = Instant.parse("2026-11-28T20:00:00Z");

    @Mock
    QuizAttemptRepository quizAttemptRepository;

    AbandonedAttemptCleanupJob job;

    @BeforeEach
    void initJob() {
        job = new AbandonedAttemptCleanupJob(
                quizAttemptRepository, Clock.fixed(NOW, ZoneId.of("Asia/Ho_Chi_Minh")));
        ReflectionTestUtils.setField(job, "abandonAfterDays", 7);
    }

    @Test
    void deletesAttemptsStartedBeforeNowMinusConfiguredDays() {
        Instant cutoff = Instant.parse("2026-11-21T20:00:00Z");
        when(quizAttemptRepository.deleteAbandonedBefore(cutoff)).thenReturn(3);

        job.deleteAbandonedAttempts();

        verify(quizAttemptRepository).deleteAbandonedBefore(cutoff);
    }

    @Test
    void cutoffFollowsConfiguredDays() {
        ReflectionTestUtils.setField(job, "abandonAfterDays", 1);

        job.deleteAbandonedAttempts();

        verify(quizAttemptRepository).deleteAbandonedBefore(Instant.parse("2026-11-27T20:00:00Z"));
    }

    @Test
    void scheduledAt3amInBusinessTimezone() throws NoSuchMethodException {
        Method method = AbandonedAttemptCleanupJob.class.getMethod("deleteAbandonedAttempts");
        Scheduled scheduled = method.getAnnotation(Scheduled.class);

        assertEquals("0 0 3 * * *", scheduled.cron());
        assertEquals("${app.timezone}", scheduled.zone());
    }
}
