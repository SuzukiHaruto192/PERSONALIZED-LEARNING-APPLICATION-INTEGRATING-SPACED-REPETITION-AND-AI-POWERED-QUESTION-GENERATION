package backend.dev.PLA.services.quiz;

import backend.dev.PLA.dto.ai.EssayGrade;
import backend.dev.PLA.dto.ai.EssaySubmittedEvent;
import backend.dev.PLA.dto.request.Quiz.*;
import backend.dev.PLA.dto.response.PageResponse;
import backend.dev.PLA.dto.response.quiz.*;
import backend.dev.PLA.entities.quiz.*;
import backend.dev.PLA.enums.GradingStatus;
import backend.dev.PLA.enums.QuestionType;
import backend.dev.PLA.enums.QuizStatus;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.mapper.AttemptMapper;
import backend.dev.PLA.repositories.quiz.AttemptObjectiveAnswerRepository;
import backend.dev.PLA.repositories.quiz.AttemptSubjectiveAnswerRepository;
import backend.dev.PLA.repositories.quiz.QuestionRepository;
import backend.dev.PLA.repositories.quiz.QuizAttemptRepository;
import backend.dev.PLA.repositories.quiz.QuizRepository;
import backend.dev.PLA.repositories.user.UserRepository;
import backend.dev.PLA.services.user.StudyStatsService;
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
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Lịch sử làm bài quiz của user hiện tại: nộp bài (chấm điểm + lưu), xem tất cả lượt làm, xem lượt làm theo quiz. */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class QuizAttemptService {
    // Cột answer_text của attempt_objective_answers là VARCHAR(255)
    private static final int FILL_BLANK_MAX_LENGTH = 255;

    QuizAttemptRepository quizAttemptRepository;
    AttemptObjectiveAnswerRepository attemptObjectiveAnswerRepository;
    AttemptSubjectiveAnswerRepository attemptSubjectiveAnswerRepository;
    QuizRepository quizRepository;
    QuestionRepository questionRepository;
    UserRepository userRepository;
    QuizAccessService quizAccessService;
    QuizService quizService;
    PassageService passageService;
    TopicProgressService topicProgressService;
    StudyStatsService studyStatsService;
    Clock clock;
    JsonMapper jsonMapper;
    ApplicationEventPublisher eventPublisher;

    @Transactional(readOnly = true)
    public PageResponse<AttemptResponse> getMyAttempts(Long userId, AttemptSearchRequest filter) {
        PageRequest pageable = PageRequest.of(
                filter.getPage(),
                filter.getSize(),
                Sort.by(Sort.Direction.DESC, "submittedAt").and(Sort.by(Sort.Direction.DESC, "id")));
        // Chỉ lượt đã nộp; lượt đang làm dở không nằm trong lịch sử
        Page<QuizAttempt> attempts = quizAttemptRepository.findByUserIdAndSubmittedAtIsNotNull(userId, pageable);
        Map<Long, List<EssayGrade>> grades = essayGrades(attempts.getContent());
        return PageResponse.of(attempts, attempt -> toSummary(attempt, grades));
    }

    /**
     * Các lượt đang làm dở (chưa nộp) của user, mới bắt đầu trước, kèm nháp đáp án để client hiện số câu đã làm.
     * Lượt bỏ dở quá ATTEMPT_ABANDON_AFTER_DAYS ngày đã bị job dọn nên không còn ở đây.
     */
    @Transactional(readOnly = true)
    public List<AttemptResponse> getInProgressAttempts(Long userId) {
        return quizAttemptRepository.findByUserIdAndSubmittedAtIsNullOrderByStartedAtDescIdDesc(userId).stream()
                .map(attempt -> {
                    AttemptResponse response = AttemptMapper.toAttemptResponse(attempt);
                    response.setDraftAnswers(readDraft(attempt.getDraftAnswers()));
                    return response;
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<AttemptResponse> getRecentAttempts(Long userId, RecentAttemptRequest filter) {
        // `days` ngày lịch gần nhất tính cả hôm nay (theo múi giờ app): từ 0h của ngày (hôm nay - days + 1)
        Instant from = LocalDate.now(clock)
                .minusDays(filter.getDays() - 1L)
                .atStartOfDay(clock.getZone())
                .toInstant();
        List<QuizAttempt> attempts =
                quizAttemptRepository.findByUserIdAndSubmittedAtGreaterThanEqualOrderBySubmittedAtDescIdDesc(
                        userId, from);
        Map<Long, List<EssayGrade>> grades = essayGrades(attempts);
        return attempts.stream().map(attempt -> toSummary(attempt, grades)).toList();
    }

    private static AttemptResponse toSummary(QuizAttempt attempt, Map<Long, List<EssayGrade>> grades) {
        AttemptResponse response = AttemptMapper.toAttemptResponse(attempt);
        AttemptMapper.setEssayGrade(response, grades.get(attempt.getId()));
        return response;
    }

    /** Band bài viết của nhiều lượt trong một query, gom theo attemptId. */
    private Map<Long, List<EssayGrade>> essayGrades(List<QuizAttempt> attempts) {
        if (attempts.isEmpty()) {
            return Map.of();
        }
        List<Long> ids = attempts.stream().map(QuizAttempt::getId).toList();
        return attemptSubjectiveAnswerRepository.findGradesByAttemptIds(ids).stream()
                .collect(Collectors.groupingBy(EssayGrade::attemptId));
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
        Map<Long, List<AttemptObjectiveAnswer>> answersByAttempt =
                attemptObjectiveAnswerRepository.findByAttemptIds(ids).stream()
                        .collect(Collectors.groupingBy(a -> a.getId().getAttemptId(), Collectors.toList()));
        Map<Long, List<AttemptSubjectiveAnswer>> essaysByAttempt =
                attemptSubjectiveAnswerRepository.findByAttemptIds(ids).stream()
                        .collect(Collectors.groupingBy(a -> a.getId().getAttemptId(), Collectors.toList()));

        // Câu hỏi nằm trong từng passage (passage đã sắp theo position, câu hỏi trong passage cũng vậy)
        List<QuestionResponse> questions = quiz.getPassages().stream()
                .flatMap(p -> p.getQuestions().stream())
                .toList();
        return QuizAttemptHistoryResponse.builder()
                .quiz(quiz)
                .attempts(attempts.stream()
                        .map(attempt -> AttemptMapper.toAttemptHistoryResponse(
                                attempt,
                                questions,
                                answersByAttempt.getOrDefault(attempt.getId(), List.of()),
                                essaysByAttempt.getOrDefault(attempt.getId(), List.of())))
                        .toList())
                .build();
    }

    /**
     * Chi tiết một lượt làm của user hiện tại. Lượt đã nộp: kèm passages[] (sắp theo position, có transcript), mỗi
     * passage có questions[] = cặp { question (kèm options và đáp án đúng), answer }. Lượt chưa nộp: báo lỗi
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

        List<PassageResponse> passages =
                passageService.getPassageResponses(attempt.getQuiz().getId(), true);
        List<AttemptObjectiveAnswer> answers = attemptObjectiveAnswerRepository.findByAttemptIds(List.of(attemptId));
        List<AttemptSubjectiveAnswer> essays = attemptSubjectiveAnswerRepository.findByAttemptIds(List.of(attemptId));
        return AttemptMapper.toAttemptDetailResponse(attempt, passages, answers, essays);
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
            // Tiếp tục lượt dở: trả kèm nháp đáp án đã lưu để client khôi phục
            AttemptResponse response = AttemptMapper.toAttemptResponse(inProgress.get());
            response.setDraftAnswers(readDraft(inProgress.get().getDraftAnswers()));
            return response;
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
        AttemptResponse response = AttemptMapper.toAttemptResponse(attempt);
        response.setDraftAnswers(List.of());
        return response;
    }
    /** Lấy nháp đáp án đã lưu của lượt chưa nộp, [] nếu chưa có nháp. */
    @Transactional(readOnly = true)
    public AttemptResponse getDraft(Long userId, Long attemptId) {

        QuizAttempt attempt = quizAttemptRepository
                .findByIdAndUserId(attemptId, userId)
                .orElseThrow(() -> new AppException(ErrorCode.ATTEMPT_NOT_FOUND));
        quizAccessService.checkViewable(attempt.getQuiz(), userId);
        if (attempt.getSubmittedAt() != null) {
            throw new AppException(ErrorCode.ATTEMPT_ALREADY_SUBMITTED);
        }

        AttemptResponse response = AttemptMapper.toAttemptResponse(attempt);
        response.setDraftAnswers(readDraft(attempt.getDraftAnswers()));
        return response;
    }

    /**
     * Lưu tạm đáp án của lượt chưa nộp vào quiz_attempts.draft_answers (ghi đè toàn bộ nháp cũ). Kiểm tra câu hỏi /
     * đáp án giống lúc nộp nhưng không chấm điểm. Câu bỏ trống cả optionId và answerText không được lưu; danh sách
     * rỗng = xoá nháp.
     */
    @Transactional(rollbackFor = Exception.class)
    public AttemptResponse saveDraft(Long userId, Long attemptId, DraftAttemptRequest request) {
        // Cùng thứ tự khoá với nộp bài: quiz (FOR SHARE) rồi lượt làm (FOR UPDATE)
        Long quizId = quizAttemptRepository
                .findQuizIdByIdAndUserId(attemptId, userId)
                .orElseThrow(() -> new AppException(ErrorCode.ATTEMPT_NOT_FOUND));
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

        List<AttemptAnswerRequest> answers = request.getAnswers() == null ? List.of() : request.getAnswers();
        List<DraftAnswerResponse> drafts = new ArrayList<>();
        if (!answers.isEmpty()) {
            Map<Long, Question> questionById = new HashMap<>();
            for (Question question : questionRepository.findDetailsByQuizId(quizId)) {
                questionById.put(question.getId(), question);
            }
            Set<Long> answeredIds = new HashSet<>();
            for (AttemptAnswerRequest answerRequest : answers) {
                Question question = questionById.get(answerRequest.getQuestionId());
                if (question == null) {
                    throw new AppException(ErrorCode.ATTEMPT_QUESTION_NOT_IN_QUIZ);
                }
                if (!answeredIds.add(question.getId())) {
                    throw new AppException(ErrorCode.ATTEMPT_QUESTION_DUPLICATED);
                }
                String answerText = trimToNull(answerRequest.getAnswerText());
                Option selected = resolveSelectedOption(question, answerRequest.getOptionId(), answerText);
                if (selected == null && answerText == null) {
                    continue; // câu bỏ trống: không cần lưu
                }
                drafts.add(DraftAnswerResponse.builder()
                        .questionId(question.getId())
                        .optionId(selected == null ? null : selected.getId())
                        .answerText(answerText)
                        .build());
            }
        }

        attempt.setDraftAnswers(drafts.isEmpty() ? null : jsonMapper.writeValueAsString(drafts));
        AttemptResponse response = AttemptMapper.toAttemptResponse(attempt);
        response.setDraftAnswers(drafts);
        return response;
    }

    /**
     * Nộp bài cho lượt đã bắt đầu, submitted_at = giờ server lúc nộp. Câu có đáp án cố định được chấm ngay và lưu vào
     * attempt_objective_answers; câu ESSAY lưu vào attempt_subjective_answers ở trạng thái PENDING, không tính vào
     * correctCount và lịch ôn.
     */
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
        if (attempt.getObjectiveAnswers() == null) {
            attempt.setObjectiveAnswers(new ArrayList<>());
        }
        if (attempt.getSubjectiveAnswers() == null) {
            attempt.setSubjectiveAnswers(new ArrayList<>());
        }
        int objectiveCount = (int) questions.stream()
                .filter(q -> q.getType() != QuestionType.ESSAY)
                .count();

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
            if (question.getType() == QuestionType.ESSAY) {
                AttemptSubjectiveAnswer essay = toEssayAnswer(attempt, question, answerRequest);
                if (essay != null) {
                    attempt.getSubjectiveAnswers().add(essay);
                }
                continue;
            }
            AttemptObjectiveAnswer answer = gradeAnswer(attempt, question, answerRequest);
            if (answer.isCorrect()) {
                correctCount++;
            }
            attempt.getObjectiveAnswers().add(answer);
        }
        // Đề toàn câu ESSAY: chưa có điểm, để NULL thay vì 0 (score trả về cũng là null)
        attempt.setCorrectCount(objectiveCount == 0 ? null : correctCount);
        // Đã nộp thì nháp không còn dùng
        attempt.setDraftAnswers(null);
        // Postgres lưu tới micro giây: cắt trước để response khớp với giá trị trong DB
        attempt.setSubmittedAt(Instant.now().truncatedTo(ChronoUnit.MICROS));
        quizAttemptRepository.flush();

        // Bài viết được AI chấm ở luồng nền sau khi transaction này commit (EssayGradingTrigger)
        requestGrading(attemptId, attempt.getSubjectiveAnswers());

        // Cập nhật lịch ôn FSRS của cặp (skill, topic) của quiz cho user nộp bài (chỉ lưu, không trả về)
        // Đề toàn ESSAY thì cập nhật sau khi chấm xong (EssayGradingService)
        if (objectiveCount > 0) {
            topicProgressService.recordAttempt(userId, quiz, correctCount, objectiveCount, attempt.getSubmittedAt());
        }
        // Điểm hiện tại của user và ngày học
        studyStatsService.onAttemptSubmitted(userId, attempt.getSubmittedAt());

        // Cùng dạng với GET /attempts/{attemptId}: passages[] (kèm transcript) bọc questions[] = { question, answer }
        List<PassageResponse> passages = passageService.getPassageResponses(quizId, true);
        return AttemptMapper.toAttemptDetailResponse(
                attempt, passages, attempt.getObjectiveAnswers(), attempt.getSubjectiveAnswers());
    }

    /**
     * Chấm lại các bài viết chấm lỗi (FAILED) của một lượt đã nộp. Bài đã có band thì không chấm lại, để điểm và lịch ôn
     * không bị tính hai lần.
     */
    @Transactional(rollbackFor = Exception.class)
    public AttemptResponse regrade(Long userId, Long attemptId) {
        quizAttemptRepository
                .findQuizIdByIdAndUserId(attemptId, userId)
                .orElseThrow(() -> new AppException(ErrorCode.ATTEMPT_NOT_FOUND));
        // Khoá lượt làm: bấm hai lần liên tiếp chỉ tạo một lần chấm
        quizAttemptRepository
                .findByIdForUpdate(attemptId)
                .orElseThrow(() -> new AppException(ErrorCode.ATTEMPT_NOT_FOUND));
        List<AttemptSubjectiveAnswer> failed =
                attemptSubjectiveAnswerRepository.findByAttemptIds(List.of(attemptId)).stream()
                        .filter(a -> a.getGradingStatus() == GradingStatus.FAILED)
                        .toList();
        if (failed.isEmpty()) {
            throw new AppException(ErrorCode.ATTEMPT_NOTHING_TO_GRADE);
        }
        Instant now = Instant.now();
        for (AttemptSubjectiveAnswer answer : failed) {
            answer.setGradingStatus(GradingStatus.PENDING);
            answer.setGradingRequestedAt(now);
        }
        attemptSubjectiveAnswerRepository.flush();
        requestGrading(attemptId, failed);
        return getAttempt(userId, attemptId);
    }

    // ===== Helpers =====

    private void requestGrading(Long attemptId, List<AttemptSubjectiveAnswer> essays) {
        if (essays.isEmpty()) {
            return;
        }
        List<Long> questionIds =
                essays.stream().map(a -> a.getQuestion().getId()).toList();
        eventPublisher.publishEvent(new EssaySubmittedEvent(attemptId, questionIds));
    }

    private static void ensureReady(Quiz quiz) {
        if (quiz.getStatus() != QuizStatus.READY) {
            throw new AppException(ErrorCode.QUIZ_NOT_READY);
        }
    }

    /**
     * SINGLE_CHOICE: đúng khi option được chọn có is_correct. FILL_BLANK: so với correct_text, không phân biệt hoa
     * thường và khoảng trắng thừa. Không chọn / không điền = bỏ qua câu, tính sai.
     */
    private AttemptObjectiveAnswer gradeAnswer(QuizAttempt attempt, Question question, AttemptAnswerRequest request) {
        String answerText = trimToNull(request.getAnswerText());
        Option selected = resolveSelectedOption(question, request.getOptionId(), answerText);
        boolean correct;

        if (question.getType() == QuestionType.FILL_BLANK) {
            correct = answerText != null
                    && question.getCorrectText() != null
                    && normalize(answerText).equals(normalize(question.getCorrectText()));
        } else {
            correct = selected != null && selected.isCorrect();
        }

        return AttemptObjectiveAnswer.builder()
                .attempt(attempt)
                .question(question)
                .selectedOption(selected)
                .answerText(answerText)
                .isCorrect(correct)
                .build();
    }

    /** Bài viết chờ chấm (PENDING). Bỏ trống thì trả null, không lưu: bảng bắt buộc có answer_text hoặc audio_url. */
    private static AttemptSubjectiveAnswer toEssayAnswer(
            QuizAttempt attempt, Question question, AttemptAnswerRequest request) {
        String answerText = trimToNull(request.getAnswerText());
        resolveSelectedOption(question, request.getOptionId(), answerText);
        if (answerText == null) {
            return null;
        }
        return AttemptSubjectiveAnswer.builder()
                .attempt(attempt)
                .question(question)
                .answerText(answerText)
                .build();
    }

    /**
     * Kiểm tra câu trả lời đúng loại câu hỏi (SINGLE_CHOICE chỉ optionId, FILL_BLANK và ESSAY chỉ answerText), độ dài
     * câu FILL_BLANK và optionId thuộc câu hỏi. Trả option được chọn, null nếu không chọn.
     */
    private static Option resolveSelectedOption(Question question, Long optionId, String answerText) {
        if (question.getType() != QuestionType.SINGLE_CHOICE) {
            if (optionId != null) {
                throw new AppException(ErrorCode.ATTEMPT_ANSWER_TYPE_MISMATCH);
            }
            if (question.getType() == QuestionType.FILL_BLANK
                    && answerText != null
                    && answerText.length() > FILL_BLANK_MAX_LENGTH) {
                throw new AppException(ErrorCode.ATTEMPT_ANSWER_TEXT_SIZE);
            }
            return null;
        }
        if (answerText != null) {
            throw new AppException(ErrorCode.ATTEMPT_ANSWER_TYPE_MISMATCH);
        }
        if (optionId == null) {
            return null;
        }
        List<Option> options = question.getOptions() == null ? List.of() : question.getOptions();
        return options.stream()
                .filter(o -> Objects.equals(o.getId(), optionId))
                .findFirst()
                .orElseThrow(() -> new AppException(ErrorCode.ATTEMPT_OPTION_NOT_IN_QUESTION));
    }

    /** Đọc JSON nháp đã lưu; NULL = chưa có nháp → danh sách rỗng. */
    private List<DraftAnswerResponse> readDraft(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        return jsonMapper.readValue(json, new TypeReference<List<DraftAnswerResponse>>() {});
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
