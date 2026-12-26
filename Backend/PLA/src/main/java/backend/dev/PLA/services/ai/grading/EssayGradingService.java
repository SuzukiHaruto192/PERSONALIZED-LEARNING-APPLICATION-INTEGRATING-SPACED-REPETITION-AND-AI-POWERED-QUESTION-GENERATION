package backend.dev.PLA.services.ai.grading;

import backend.dev.PLA.dto.ai.EssayFeedback;
import backend.dev.PLA.dto.ai.EssayGrade;
import backend.dev.PLA.dto.ai.EssayGradingInput;
import backend.dev.PLA.entities.quiz.AttemptAnswerId;
import backend.dev.PLA.entities.quiz.AttemptSubjectiveAnswer;
import backend.dev.PLA.entities.quiz.Passage;
import backend.dev.PLA.entities.quiz.QuizAttempt;
import backend.dev.PLA.entities.quiz.QuizFormat;
import backend.dev.PLA.enums.GradingStatus;
import backend.dev.PLA.repositories.quiz.AttemptSubjectiveAnswerRepository;
import backend.dev.PLA.repositories.quiz.QuizAttemptRepository;
import backend.dev.PLA.services.quiz.TopicProgressService;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/** Phần đọc / ghi DB của việc chấm bài viết, tách khỏi worker để không giữ transaction trong lúc gọi LLM. */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class EssayGradingService {
    AttemptSubjectiveAnswerRepository answerRepository;
    QuizAttemptRepository quizAttemptRepository;
    TopicProgressService topicProgressService;
    JsonMapper jsonMapper;
    Clock clock;

    /** Dữ liệu để chấm; rỗng nếu bài không còn hoặc không ở PENDING. */
    @Transactional(readOnly = true)
    public Optional<EssayGradingInput> loadPending(Long attemptId, Long questionId) {
        return answerRepository
                .findById(new AttemptAnswerId(attemptId, questionId))
                .filter(a -> a.getGradingStatus() == GradingStatus.PENDING)
                .map(a -> {
                    Passage passage = a.getQuestion().getPassage();
                    QuizFormat format = a.getAttempt().getQuiz().getFormat();
                    return new EssayGradingInput(
                            format == null ? null : format.getName(),
                            passage == null ? null : passage.getContent(),
                            a.getQuestion().getContent(),
                            a.getAnswerText());
                });
    }

    /**
     * Lưu band + nhận xét. Khi mọi bài viết của lượt đã chấm xong và đề không có câu nào khác thì cập nhật lịch ôn.
     *
     * @return false nếu bài không còn PENDING (bị xoá, hoặc job đã đánh FAILED vì quá hạn): bỏ qua, không ghi
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean saveResult(Long attemptId, Long questionId, EssayFeedback feedback) {
        // Khoá lượt làm: 2 bài của cùng một lượt chấm xong cùng lúc thì chỉ một bên cập nhật lịch ôn
        QuizAttempt attempt = quizAttemptRepository.findByIdForUpdate(attemptId).orElse(null);
        AttemptSubjectiveAnswer answer = attempt == null
                ? null
                : answerRepository
                        .findById(new AttemptAnswerId(attemptId, questionId))
                        .orElse(null);
        if (answer == null || answer.getGradingStatus() != GradingStatus.PENDING) {
            return false;
        }
        answer.setScore(EssayGradingRules.overallBand(feedback));
        answer.setFeedback(jsonMapper.writeValueAsString(feedback));
        answer.setGradingStatus(GradingStatus.GRADED);
        answer.setGradedAt(clock.instant());
        answerRepository.saveAndFlush(answer);

        List<EssayGrade> grades = answerRepository.findGradesByAttemptIds(List.of(attemptId));
        boolean allGraded = grades.stream().allMatch(g -> g.status() == GradingStatus.GRADED);
        // correctCount != null: đề có câu trắc nghiệm / điền từ, lịch ôn đã cập nhật lúc nộp bài
        if (allGraded && attempt.getCorrectCount() == null) {
            BigDecimal sum = grades.stream().map(EssayGrade::score).reduce(BigDecimal.ZERO, BigDecimal::add);
            topicProgressService.recordEssay(
                    attempt.getUser().getId(),
                    attempt.getQuiz(),
                    EssayGradingRules.averageBand(sum, grades.size()),
                    grades.size(),
                    attempt.getSubmittedAt());
        }
        return true;
    }

    /** PENDING → FAILED. REQUIRES_NEW vì còn được gọi ở pha AFTER_COMMIT, lúc transaction cũ đã đóng. */
    @Transactional(propagation = Propagation.REQUIRES_NEW, rollbackFor = Exception.class)
    public void markFailed(Long attemptId, Long questionId) {
        answerRepository.markFailedIfPending(attemptId, questionId);
    }
}
