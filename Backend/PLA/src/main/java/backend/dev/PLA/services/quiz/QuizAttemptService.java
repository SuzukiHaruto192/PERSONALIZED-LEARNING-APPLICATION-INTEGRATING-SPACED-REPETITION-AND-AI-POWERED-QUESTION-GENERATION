package backend.dev.PLA.services.quiz;

import backend.dev.PLA.dto.request.Quiz.AttemptAnswerRequest;
import backend.dev.PLA.dto.request.Quiz.AttemptRequest;
import backend.dev.PLA.dto.request.Quiz.AttemptSearchRequest;
import backend.dev.PLA.dto.request.Quiz.RecentAttemptRequest;
import backend.dev.PLA.dto.response.PageResponse;
import backend.dev.PLA.dto.response.quiz.AttemptResponse;
import backend.dev.PLA.dto.response.quiz.QuestionResponse;
import backend.dev.PLA.dto.response.quiz.QuizAttemptHistoryResponse;
import backend.dev.PLA.dto.response.quiz.QuizResponse;
import backend.dev.PLA.entities.quiz.AttemptAnswer;
import backend.dev.PLA.entities.quiz.Option;
import backend.dev.PLA.entities.quiz.Question;
import backend.dev.PLA.entities.quiz.Quiz;
import backend.dev.PLA.entities.quiz.QuizAttempt;
import backend.dev.PLA.enums.QuestionType;
import backend.dev.PLA.enums.QuizStatus;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.mapper.AttemptMapper;
import backend.dev.PLA.mapper.QuestionMapper;
import backend.dev.PLA.repositories.quiz.AttemptAnswerRepository;
import backend.dev.PLA.repositories.quiz.QuestionRepository;
import backend.dev.PLA.repositories.quiz.QuizAttemptRepository;
import backend.dev.PLA.repositories.quiz.QuizRepository;
import backend.dev.PLA.repositories.user.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Lịch sử làm bài quiz của user hiện tại: nộp bài (chấm điểm + lưu), xem tất cả lượt làm, xem lượt làm theo quiz. */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class QuizAttemptService {
    QuizAttemptRepository quizAttemptRepository;
    AttemptAnswerRepository attemptAnswerRepository;
    QuizRepository quizRepository;
    QuestionRepository questionRepository;
    UserRepository userRepository;
    QuizAccessService quizAccessService;
    QuizService quizService;
    TopicProgressService topicProgressService;
    Clock clock;

    @Transactional(readOnly = true)
    public PageResponse<AttemptResponse> getMyAttempts(Long userId, AttemptSearchRequest filter) {
        PageRequest pageable = PageRequest.of(
                filter.getPage(),
                filter.getSize(),
                Sort.by(Sort.Direction.DESC, "submittedAt").and(Sort.by(Sort.Direction.DESC, "id")));
        // Chỉ lượt đã nộp; lượt đang làm dở không nằm trong lịch sử
        Page<QuizAttempt> attempts = quizAttemptRepository.findByUserIdAndSubmittedAtIsNotNull(userId, pageable);
        return PageResponse.of(attempts, AttemptMapper::toAttemptResponse);
    }

    @Transactional(readOnly = true)
    public List<AttemptResponse> getRecentAttempts(Long userId, RecentAttemptRequest filter) {
        // `days` ngày lịch gần nhất tính cả hôm nay (theo múi giờ app): từ 0h của ngày (hôm nay - days + 1)
        Instant from = LocalDate.now(clock)
                .minusDays(filter.getDays() - 1L)
                .atStartOfDay(clock.getZone())
                .toInstant();
        return quizAttemptRepository
                .findByUserIdAndSubmittedAtGreaterThanEqualOrderBySubmittedAtDescIdDesc(userId, from)
                .stream()
                .map(AttemptMapper::toAttemptResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public QuizAttemptHistoryResponse getQuizAttempts(Long userId, Long quizId) {
        // Kiểm tra quyền (404 / 403) trước
        quizAccessService.findViewableQuiz(userId, quizId);

        // User hiện tại chưa nộp lượt nào cho quiz này → 404, không trả đề kèm đáp án
        List<QuizAttempt> attempts =
                quizAttemptRepository.findByQuizIdAndUserIdAndSubmittedAtIsNotNullOrderBySubmittedAtDescIdDesc(
                        quizId, userId);
        if (attempts.isEmpty()) {
            throw new AppException(ErrorCode.QUIZ_NO_ATTEMPTS);
        }

        // Đề kèm đáp án để ghép với câu trả lời
        QuizResponse quiz = quizService.getQuizDetail(quizId);
        List<Long> ids = attempts.stream().map(QuizAttempt::getId).toList();
        Map<Long, List<AttemptAnswer>> answersByAttempt = attemptAnswerRepository.findByAttemptIds(ids).stream()
                .collect(Collectors.groupingBy(a -> a.getId().getAttemptId(), Collectors.toList()));

        // Câu hỏi nằm trong từng passage (passage đã sắp theo position, câu hỏi trong passage cũng vậy)
        List<QuestionResponse> questions = quiz.getPassages().stream()
                .flatMap(p -> p.getQuestions().stream())
                .toList();
        return QuizAttemptHistoryResponse.builder()
                .quiz(quiz)
                .attempts(attempts.stream()
                        .map(attempt -> AttemptMapper.toAttemptHistoryResponse(
                                attempt, questions, answersByAttempt.getOrDefault(attempt.getId(), List.of())))
                        .toList())
                .build();
    }

    /**
     * Chi tiết một lượt làm của user hiện tại. Lượt đã nộp: kèm questions[] = cặp { question (kèm options và đáp án
     * đúng), answer } cho mọi câu của quiz, cùng shape với response nộp bài. Lượt chưa nộp: báo lỗi
     * ATTEMPT_NOT_SUBMITTED để không lộ đáp án khi đang làm.
     */
    @Transactional(readOnly = true)
    public AttemptResponse getAttempt(Long userId, Long attemptId) {
        // Lượt của người khác trả 404 như không tồn tại
        QuizAttempt attempt = quizAttemptRepository
                .findByIdAndUserId(attemptId, userId)
                .orElseThrow(() -> new AppException(ErrorCode.ATTEMPT_NOT_FOUND));
        quizAccessService.checkViewable(attempt.getQuiz(), userId);

        if (attempt.getSubmittedAt() == null) {
            throw new AppException(ErrorCode.ATTEMPT_NOT_SUBMITTED);
        }

        List<QuestionResponse> questions = questionRepository
                .findDetailsByQuizId(attempt.getQuiz().getId())
                .stream()
                .map(question -> QuestionMapper.toQuestionResponse(question, true))
                .toList();
        List<AttemptAnswer> answers = attemptAnswerRepository.findByAttemptIds(List.of(attemptId));
        return AttemptMapper.toAttemptHistoryResponse(attempt, questions, answers);
    }

    /**
     * Bắt đầu làm bài: tạo lượt làm với started_at = giờ server, submitted_at = NULL. Lượt chưa nộp không có trong
     * lịch sử và không khoá đáp án đúng của quiz.
     */
    @Transactional(rollbackFor = Exception.class)
    public AttemptResponse startAttempt(Long userId, Long quizId) {
        Quiz quiz =
                quizRepository.findByIdForShare(quizId).orElseThrow(() -> new AppException(ErrorCode.QUIZ_NOT_FOUND));
        quizAccessService.checkViewable(quiz, userId);
        ensureReady(quiz);
        long questionCount = questionRepository.countByQuizId(quizId);
        if (questionCount == 0) {
            throw new AppException(ErrorCode.QUIZ_HAS_NO_QUESTIONS);
        }

        // Đã có lượt đang làm (chưa nộp) thì trả lại lượt đó, không tạo lượt mới
        Optional<QuizAttempt> inProgress =
                quizAttemptRepository.findFirstByQuizIdAndUserIdAndSubmittedAtIsNullOrderByIdDesc(quizId, userId);
        if (inProgress.isPresent()) {
            return AttemptMapper.toAttemptResponse(inProgress.get());
        }

        QuizAttempt attempt = QuizAttempt.builder()
                .quiz(quiz)
                .user(userRepository.getReferenceById(userId))
                .totalQuestions((int) questionCount)
                .build();
        try {
            quizAttemptRepository.saveAndFlush(attempt);
        } catch (DataIntegrityViolationException e) {
            // 2 request bắt đầu cùng lúc: uq_attempts_in_progress chặn lượt thứ 2 ở DB.
            // Postgres huỷ transaction khi lỗi unique nên không đọc lại được; client gọi lại sẽ nhận lượt kia.
            throw new AppException(ErrorCode.ATTEMPT_IN_PROGRESS);
        }
        return AttemptMapper.toAttemptResponse(attempt);
    }

    /** Nộp bài cho lượt đã bắt đầu: chấm điểm, lưu câu trả lời, submitted_at = giờ server lúc nộp. */
    @Transactional(rollbackFor = Exception.class)
    public AttemptResponse submitAttempt(Long userId, Long attemptId, AttemptRequest request) {
        // Lượt của người khác trả 404 như không tồn tại
        Long quizId = quizAttemptRepository
                .findQuizIdByIdAndUserId(attemptId, userId)
                .orElseThrow(() -> new AppException(ErrorCode.ATTEMPT_NOT_FOUND));
        // Khoá quiz (FOR SHARE) trước rồi mới khoá lượt làm (FOR UPDATE), cùng thứ tự với luồng xoá quiz
        Quiz quiz = quizRepository
                .findByIdForShare(quizId)
                .orElseThrow(() -> new AppException(ErrorCode.ATTEMPT_NOT_FOUND));
        QuizAttempt attempt = quizAttemptRepository
                .findByIdForUpdate(attemptId)
                .orElseThrow(() -> new AppException(ErrorCode.ATTEMPT_NOT_FOUND));
        if (attempt.getSubmittedAt() != null) {
            throw new AppException(ErrorCode.ATTEMPT_ALREADY_SUBMITTED);
        }
        quizAccessService.checkViewable(quiz, userId);
        ensureReady(quiz);

        List<Question> questions = questionRepository.findDetailsByQuizId(quizId);
        if (questions.isEmpty()) {
            throw new AppException(ErrorCode.QUIZ_HAS_NO_QUESTIONS);
        }
        Map<Long, Question> questionById = new HashMap<>();
        for (Question question : questions) {
            questionById.put(question.getId(), question);
        }

        // Số câu có thể đổi giữa lúc bắt đầu và lúc nộp: lấy theo đề hiện tại
        attempt.setTotalQuestions(questions.size());
        if (attempt.getAttemptAnswers() == null) {
            attempt.setAttemptAnswers(new ArrayList<>());
        }

        Set<Long> answeredIds = new HashSet<>();
        int correctCount = 0;
        for (AttemptAnswerRequest answerRequest : request.getAnswers()) {
            Question question = questionById.get(answerRequest.getQuestionId());
            if (question == null) {
                throw new AppException(ErrorCode.ATTEMPT_QUESTION_NOT_IN_QUIZ);
            }
            if (!answeredIds.add(question.getId())) {
                throw new AppException(ErrorCode.ATTEMPT_QUESTION_DUPLICATED);
            }
            AttemptAnswer answer = gradeAnswer(attempt, question, answerRequest);
            if (answer.isCorrect()) {
                correctCount++;
            }
            attempt.getAttemptAnswers().add(answer);
        }
        attempt.setCorrectCount(correctCount);
        // Postgres lưu tới micro giây: cắt trước để response khớp với giá trị trong DB
        attempt.setSubmittedAt(Instant.now().truncatedTo(ChronoUnit.MICROS));
        quizAttemptRepository.flush();

        // Cập nhật lịch ôn FSRS của cặp (skill, topic) của quiz cho user nộp bài (chỉ lưu, không trả về)
        topicProgressService.recordAttempt(
                userId, quiz, correctCount, attempt.getTotalQuestions(), attempt.getSubmittedAt());

        List<QuestionResponse> questionResponses = questions.stream()
                .map(question -> QuestionMapper.toQuestionResponse(question, true))
                .toList();
        return AttemptMapper.toAttemptHistoryResponse(attempt, questionResponses, attempt.getAttemptAnswers());
    }

    // ===== Helpers =====

    private static void ensureReady(Quiz quiz) {
        if (quiz.getStatus() != QuizStatus.READY) {
            throw new AppException(ErrorCode.QUIZ_NOT_READY);
        }
    }

    /**
     * SINGLE_CHOICE: đúng khi option được chọn có is_correct. FILL_BLANK: so với correct_text, không phân biệt hoa
     * thường và khoảng trắng thừa. Không chọn / không điền = bỏ qua câu, tính sai.
     */
    private AttemptAnswer gradeAnswer(QuizAttempt attempt, Question question, AttemptAnswerRequest request) {
        String answerText = trimToNull(request.getAnswerText());
        Option selected = null;
        boolean correct;

        if (question.getType() == QuestionType.FILL_BLANK) {
            if (request.getOptionId() != null) {
                throw new AppException(ErrorCode.ATTEMPT_ANSWER_TYPE_MISMATCH);
            }
            correct = answerText != null
                    && question.getCorrectText() != null
                    && normalize(answerText).equals(normalize(question.getCorrectText()));
        } else {
            if (answerText != null) {
                throw new AppException(ErrorCode.ATTEMPT_ANSWER_TYPE_MISMATCH);
            }
            if (request.getOptionId() != null) {
                List<Option> options = question.getOptions() == null ? List.of() : question.getOptions();
                selected = options.stream()
                        .filter(o -> Objects.equals(o.getId(), request.getOptionId()))
                        .findFirst()
                        .orElseThrow(() -> new AppException(ErrorCode.ATTEMPT_OPTION_NOT_IN_QUESTION));
            }
            correct = selected != null && selected.isCorrect();
        }

        return AttemptAnswer.builder()
                .attempt(attempt)
                .question(question)
                .selectedOption(selected)
                .answerText(answerText)
                .isCorrect(correct)
                .build();
    }

    private static String normalize(String value) {
        return value.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
