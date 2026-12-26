package backend.dev.PLA.services.quiz;

import backend.dev.PLA.dto.fsrs.FSRSResult;
import backend.dev.PLA.entities.quiz.Quiz;
import backend.dev.PLA.entities.quiz.UserTopicProgress;
import backend.dev.PLA.entities.quiz.UserTopicProgressId;
import backend.dev.PLA.enums.FsrsState;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.repositories.quiz.TopicRepository;
import backend.dev.PLA.repositories.quiz.UserTopicProgressRepository;
import backend.dev.PLA.services.repetition.SpacedRepetitionService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.function.Consumer;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cập nhật lịch ôn FSRS trong user_topic_progress sau khi nộp bài. Đơn vị lập lịch là cặp (skill_id, topic_id) của
 * quiz trong skill_topics: làm quiz Reading chỉ giãn lịch của cặp Reading – topic, không đụng tới Listening.
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class TopicProgressService {
    private static final BigDecimal MAX_BAND = BigDecimal.valueOf(9);
    static final BigDecimal EASY_THRESHOLD = new BigDecimal("7.5");
    static final BigDecimal NORMAL_THRESHOLD = new BigDecimal("5.0");
    static final BigDecimal HARD_THRESHOLD = new BigDecimal("2.5");

    UserTopicProgressRepository userTopicProgressRepository;
    TopicRepository topicRepository;
    SpacedRepetitionService spacedRepetitionService;

    /**
     * Chạy trong transaction của lượt nộp bài (lỗi thì rollback cả lượt). Quiz dùng custom_topic (không có topic_id)
     * hoặc cặp (skill, topic) của quiz đã bị gỡ khỏi skill_topics thì không có lịch ôn, bỏ qua. Chỉ ghi DB, không trả
     * kết quả cho người dùng.
     */
    @Transactional(rollbackFor = Exception.class)
    public void recordAttempt(Long userId, Quiz quiz, int correctCount, int totalQuestions, Instant submittedAt) {
        if (totalQuestions <= 0) {
            return;
        }
        record(userId, quiz, calculateScore(correctCount, totalQuestions), submittedAt, progress -> {
            progress.setQuestionsAnswered(progress.getQuestionsAnswered() + totalQuestions);
            progress.setQuestionsCorrect(progress.getQuestionsCorrect() + correctCount);
            progress.setMastery(calculateMastery(progress.getQuestionsCorrect(), progress.getQuestionsAnswered()));
        });
    }

    /**
     * Lượt chỉ có bài viết, gọi khi đã chấm xong. Band 0-9 quy về thang 10 rồi dùng chung ngưỡng rating với
     * recordAttempt (band ≥ 7 → Easy, ≥ 4.5 → Good, ≥ 2.5 → Hard). Không có câu đúng / sai nên mastery là trung bình
     * điểm các bài đã chấm và questions_correct giữ nguyên.
     */
    @Transactional(rollbackFor = Exception.class)
    public void recordEssay(Long userId, Quiz quiz, BigDecimal band, int essayCount, Instant submittedAt) {
        BigDecimal score = band.multiply(BigDecimal.TEN).divide(MAX_BAND, 1, RoundingMode.HALF_UP);
        record(userId, quiz, score, submittedAt, progress -> {
            int before = progress.getQuestionsAnswered();
            BigDecimal oldMastery = progress.getMastery() == null ? BigDecimal.ZERO : progress.getMastery();
            progress.setMastery(oldMastery
                    .multiply(BigDecimal.valueOf(before))
                    .add(score.multiply(BigDecimal.valueOf(10L * essayCount)))
                    .divide(BigDecimal.valueOf((long) before + essayCount), 2, RoundingMode.HALF_UP));
            progress.setQuestionsAnswered(before + essayCount);
        });
    }

    private void record(
            Long userId, Quiz quiz, BigDecimal score, Instant submittedAt, Consumer<UserTopicProgress> updateCounts) {
        if (quiz.getTopic() == null || quiz.getSkill() == null) {
            return;
        }
        UserTopicProgressId id = new UserTopicProgressId(
                userId, quiz.getSkill().getId(), quiz.getTopic().getId());

        if (topicRepository.lockSkillTopic(id.getSkillId(), id.getTopicId()).isEmpty()) {
            return;
        }

        userTopicProgressRepository.insertIfAbsent(id.getUserId(), id.getSkillId(), id.getTopicId());
        UserTopicProgress progress = userTopicProgressRepository
                .findByIdForUpdate(id)
                .orElseThrow(() -> new AppException(ErrorCode.UNCATEGORIZED_EXCEPTION));

        int rating = toRating(score);

        FSRSResult result = spacedRepetitionService.calculateNextReview(
                progress.getStability(), progress.getDifficulty(), progress.getLastReviewDate(), rating);
        FsrsState stateAfter = spacedRepetitionService.nextState(progress.getFsrsState(), rating);

        progress.setStability(result.getStability());
        progress.setDifficulty(result.getDifficulty());
        progress.setLastReviewDate(result.getLastReviewAt().toLocalDate());
        progress.setNextReviewDate(result.getNextReviewAt().toLocalDate());
        progress.setFsrsState(stateAfter);
        if (rating == 1) {
            progress.setLapses(progress.getLapses() + 1);
        }
        progress.setAttemptsCount(progress.getAttemptsCount() + 1);
        updateCounts.accept(progress);
        progress.setLastPracticedAt(submittedAt);
        userTopicProgressRepository.saveAndFlush(progress);
    }

    /** Điểm thang 10 = đúng × 10 / tổng, làm tròn 1 chữ số thập phân (HALF_UP). Câu bỏ trống tính sai. */
    public static BigDecimal calculateScore(int correctCount, int totalQuestions) {
        return BigDecimal.valueOf(correctCount * 10L)
                .divide(BigDecimal.valueOf(totalQuestions), 1, RoundingMode.HALF_UP);
    }

    /** Điểm đã làm tròn → rating FSRS: ≥7.5 → 4, ≥5 → 3, ≥2.5 → 2, còn lại → 1. Bằng ngưỡng thì thuộc khoảng trên. */
    public static int toRating(BigDecimal score) {
        if (score.compareTo(EASY_THRESHOLD) >= 0) return 4;
        if (score.compareTo(NORMAL_THRESHOLD) >= 0) return 3;
        if (score.compareTo(HARD_THRESHOLD) >= 0) return 2;
        return 1;
    }

    /** mastery = tổng câu đúng / tổng câu đã làm × 100, làm tròn 2 chữ số thập phân. */
    static BigDecimal calculateMastery(int questionsCorrect, int questionsAnswered) {
        if (questionsAnswered <= 0) {
            return BigDecimal.ZERO.setScale(2);
        }
        return BigDecimal.valueOf(questionsCorrect * 100L)
                .divide(BigDecimal.valueOf(questionsAnswered), 2, RoundingMode.HALF_UP);
    }
}
