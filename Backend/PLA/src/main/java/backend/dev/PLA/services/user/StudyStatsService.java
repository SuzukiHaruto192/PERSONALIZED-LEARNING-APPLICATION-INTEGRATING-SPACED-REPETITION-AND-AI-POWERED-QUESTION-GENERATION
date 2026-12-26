package backend.dev.PLA.services.user;

import backend.dev.PLA.dto.response.user.StudyStatsResponse;
import backend.dev.PLA.repositories.quiz.QuizAttemptRepository;
import backend.dev.PLA.repositories.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Số liệu học tập của user: điểm hiện tại, số ngày đã học, số buổi học với AI. */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class StudyStatsService {
    /** Điểm hiện tại là trung bình của bấy nhiêu bài nộp gần nhất. Đổi số này thì xem lại V17 (tính cho dữ liệu cũ). */
    static final int SCORE_WINDOW = 10;

    UserRepository userRepository;
    QuizAttemptRepository quizAttemptRepository;
    // Ngày học tính theo múi giờ nghiệp vụ (app.timezone)
    Clock clock;

    /** Gọi sau khi lượt làm đã được ghi xuống DB (flush), trong cùng transaction nộp bài. */
    @Transactional(rollbackFor = Exception.class)
    public void onAttemptSubmitted(Long userId, Instant submittedAt) {
        userRepository.refreshCurrentScore(userId, SCORE_WINDOW);
        userRepository.recordStudyDay(userId, LocalDate.ofInstant(submittedAt, clock.getZone()));
    }

    /** Gọi khi user ôn một thẻ flashcard. */
    @Transactional(rollbackFor = Exception.class)
    public void onFlashCardReviewed(Long userId) {
        userRepository.recordStudyDay(userId, LocalDate.now(clock));
    }

    @Transactional(readOnly = true)
    public StudyStatsResponse getStats(Long userId) {
        return StudyStatsResponse.builder()
                .studyDays(userRepository.countStudyDays(userId, LocalDate.now(clock)))
                .aiSessions(quizAttemptRepository.countSubmittedOfOwnQuizzes(userId))
                .build();
    }
}
