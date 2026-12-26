package backend.dev.PLA.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import backend.dev.PLA.dto.request.Quiz.AttemptAnswerRequest;
import backend.dev.PLA.dto.request.Quiz.AttemptRequest;
import backend.dev.PLA.dto.request.Quiz.AttemptSearchRequest;
import backend.dev.PLA.dto.request.Quiz.RecentAttemptRequest;
import backend.dev.PLA.dto.response.PageResponse;
import backend.dev.PLA.dto.response.quiz.AttemptAnswerResponse;
import backend.dev.PLA.dto.response.quiz.AttemptPassageResponse;
import backend.dev.PLA.dto.response.quiz.AttemptQuestionResponse;
import backend.dev.PLA.dto.response.quiz.AttemptResponse;
import backend.dev.PLA.dto.response.quiz.OptionResponse;
import backend.dev.PLA.dto.response.quiz.PassageResponse;
import backend.dev.PLA.dto.response.quiz.QuestionResponse;
import backend.dev.PLA.dto.response.quiz.QuizAttemptHistoryResponse;
import backend.dev.PLA.dto.response.quiz.QuizResponse;
import backend.dev.PLA.entities.quiz.AttemptAnswerId;
import backend.dev.PLA.entities.quiz.AttemptObjectiveAnswer;
import backend.dev.PLA.entities.quiz.AttemptSubjectiveAnswer;
import backend.dev.PLA.entities.quiz.Option;
import backend.dev.PLA.entities.quiz.Question;
import backend.dev.PLA.entities.quiz.Quiz;
import backend.dev.PLA.entities.quiz.QuizAttempt;
import backend.dev.PLA.entities.quiz.Skill;
import backend.dev.PLA.entities.user.User;
import backend.dev.PLA.enums.GradingStatus;
import backend.dev.PLA.enums.QuestionType;
import backend.dev.PLA.enums.QuizStatus;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.mapper.QuestionMapper;
import backend.dev.PLA.repositories.quiz.AttemptObjectiveAnswerRepository;
import backend.dev.PLA.repositories.quiz.AttemptSubjectiveAnswerRepository;
import backend.dev.PLA.repositories.quiz.QuestionRepository;
import backend.dev.PLA.repositories.quiz.QuizAttemptRepository;
import backend.dev.PLA.repositories.quiz.QuizRepository;
import backend.dev.PLA.repositories.user.UserRepository;
import backend.dev.PLA.services.quiz.PassageService;
import backend.dev.PLA.services.quiz.QuizAccessService;
import backend.dev.PLA.services.quiz.QuizAttemptService;
import backend.dev.PLA.services.quiz.QuizService;
import backend.dev.PLA.services.quiz.TopicProgressService;
import backend.dev.PLA.services.user.StudyStatsService;
import backend.dev.PLA.support.TestClocks;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

@ExtendWith(MockitoExtension.class)
class QuizAttemptServiceTest {
    static final long USER_ID = 7L;
    static final long QUIZ_ID = 1L;
    static final long ATTEMPT_ID = 50L;
    static final Instant NOW = Instant.parse("2026-11-18T08:00:00Z");

    @Mock
    QuizAttemptRepository quizAttemptRepository;

    @Mock
    AttemptObjectiveAnswerRepository attemptObjectiveAnswerRepository;

    @Mock
    AttemptSubjectiveAnswerRepository attemptSubjectiveAnswerRepository;

    @Mock
    QuizRepository quizRepository;

    @Mock
    QuestionRepository questionRepository;

    @Mock
    UserRepository userRepository;

    @Mock
    QuizAccessService quizAccessService;

    @Mock
    QuizService quizService;

    @Mock
    PassageService passageService;

    @Mock
    TopicProgressService topicProgressService;

    @Mock
    org.springframework.context.ApplicationEventPublisher eventPublisher;

    @Mock
    StudyStatsService studyStatsService;

    @Mock
    Clock clock;

    @InjectMocks
    QuizAttemptService quizAttemptService;

    Quiz quiz;
    User user;

    // q1 SINGLE_CHOICE (o11 sai, o12 đúng), q2 FILL_BLANK "goes on", q3 SINGLE_CHOICE (o31 đúng)
    Question q1;
    Question q2;
    Question q3;
    Option o11;
    Option o12;
    Option o31;

    @BeforeEach
    void initData() {
        user = User.builder().id(USER_ID).username("userA").build();
        quiz = Quiz.builder()
                .id(QUIZ_ID)
                .title("Quiz A")
                .createdBy(user)
                .status(QuizStatus.READY)
                .skill(Skill.builder()
                        .id((short) 2)
                        .code("READING")
                        .name("Reading")
                        .build())
                .build();

        o11 = Option.builder().id(11L).isCorrect(false).build();
        o12 = Option.builder().id(12L).isCorrect(true).build();
        o31 = Option.builder().id(31L).isCorrect(true).build();
        q1 = question(101L, 1, QuestionType.SINGLE_CHOICE, null, o11, o12);
        q2 = question(102L, 2, QuestionType.FILL_BLANK, "goes on");
        q3 = question(103L, 3, QuestionType.SINGLE_CHOICE, null, o31);
    }

    // ===================== startAttempt =====================

    @Nested
    class Start {
        @Test
        void createsAttemptWithoutSubmittedAt() {
            when(quizRepository.findByIdForShare(QUIZ_ID)).thenReturn(Optional.of(quiz));
            when(questionRepository.countByQuizId(QUIZ_ID)).thenReturn(3L);
            when(userRepository.getReferenceById(USER_ID)).thenReturn(user);
            when(quizAttemptRepository.saveAndFlush(any(QuizAttempt.class))).thenAnswer(inv -> {
                QuizAttempt saved = inv.getArgument(0);
                saved.setId(ATTEMPT_ID);
                saved.setStartedAt(NOW);
                return saved;
            });

            AttemptResponse response = quizAttemptService.startAttempt(USER_ID, QUIZ_ID);

            ArgumentCaptor<QuizAttempt> captor = ArgumentCaptor.forClass(QuizAttempt.class);
            verify(quizAttemptRepository).saveAndFlush(captor.capture());
            verify(quizAccessService).checkViewable(quiz, USER_ID);
            QuizAttempt saved = captor.getValue();
            assertSame(quiz, saved.getQuiz());
            assertSame(user, saved.getUser());
            assertEquals(3, saved.getTotalQuestions());
            assertNull(saved.getSubmittedAt());
            assertNull(saved.getCorrectCount());

            assertEquals(ATTEMPT_ID, response.getId());
            assertEquals(NOW, response.getStartedAt());
            assertNull(response.getSubmittedAt());
            assertNull(response.getQuestions());
            verify(topicProgressService, never()).recordAttempt(any(), any(), anyInt(), anyInt(), any());
        }

        @Test
        void inProgressAttemptExists_returnsItWithoutSaving() {
            QuizAttempt inProgress = QuizAttempt.builder()
                    .id(ATTEMPT_ID)
                    .quiz(quiz)
                    .user(user)
                    .startedAt(NOW)
                    .totalQuestions(3)
                    .build();
            when(quizRepository.findByIdForShare(QUIZ_ID)).thenReturn(Optional.of(quiz));
            when(questionRepository.countByQuizId(QUIZ_ID)).thenReturn(3L);
            when(quizAttemptRepository.findFirstByQuizIdAndUserIdAndSubmittedAtIsNullOrderByIdDesc(QUIZ_ID, USER_ID))
                    .thenReturn(Optional.of(inProgress));

            AttemptResponse response = quizAttemptService.startAttempt(USER_ID, QUIZ_ID);

            assertEquals(ATTEMPT_ID, response.getId());
            assertEquals(NOW, response.getStartedAt());
            assertEquals(3, response.getTotalQuestions());
            assertNull(response.getSubmittedAt());
            verify(quizAttemptRepository, never()).saveAndFlush(any());
            verify(quizAttemptRepository, never()).save(any());
            verify(userRepository, never()).getReferenceById(any());
        }

        @Test
        void noInProgressAttempt_createsNewOne() {
            when(quizRepository.findByIdForShare(QUIZ_ID)).thenReturn(Optional.of(quiz));
            when(questionRepository.countByQuizId(QUIZ_ID)).thenReturn(3L);
            when(quizAttemptRepository.findFirstByQuizIdAndUserIdAndSubmittedAtIsNullOrderByIdDesc(QUIZ_ID, USER_ID))
                    .thenReturn(Optional.empty());
            when(userRepository.getReferenceById(USER_ID)).thenReturn(user);

            quizAttemptService.startAttempt(USER_ID, QUIZ_ID);

            verify(quizAttemptRepository).saveAndFlush(any(QuizAttempt.class));
        }

        @Test
        void quizOfOtherUser_doesNotReturnInProgressAttempt() {
            when(quizRepository.findByIdForShare(QUIZ_ID)).thenReturn(Optional.of(quiz));
            doThrow(new AppException(ErrorCode.QUIZ_NOT_FOUND))
                    .when(quizAccessService)
                    .checkViewable(quiz, USER_ID);

            expectStartError(ErrorCode.QUIZ_NOT_FOUND);
            verify(quizAttemptRepository, never())
                    .findFirstByQuizIdAndUserIdAndSubmittedAtIsNullOrderByIdDesc(any(), any());
        }

        @Test
        void concurrentStart_uniqueIndexViolation_throwsAttemptInProgress() {
            when(quizRepository.findByIdForShare(QUIZ_ID)).thenReturn(Optional.of(quiz));
            when(questionRepository.countByQuizId(QUIZ_ID)).thenReturn(3L);
            when(quizAttemptRepository.findFirstByQuizIdAndUserIdAndSubmittedAtIsNullOrderByIdDesc(QUIZ_ID, USER_ID))
                    .thenReturn(Optional.empty());
            when(userRepository.getReferenceById(USER_ID)).thenReturn(user);
            when(quizAttemptRepository.saveAndFlush(any(QuizAttempt.class)))
                    .thenThrow(new DataIntegrityViolationException("uq_attempts_in_progress"));

            AppException ex = assertThrows(AppException.class, () -> quizAttemptService.startAttempt(USER_ID, QUIZ_ID));
            assertEquals(ErrorCode.ATTEMPT_IN_PROGRESS, ex.getErrorCode());
        }

        @Test
        void quizNotFound() {
            when(quizRepository.findByIdForShare(QUIZ_ID)).thenReturn(Optional.empty());
            expectStartError(ErrorCode.QUIZ_NOT_FOUND);
        }

        @Test
        void notOwner() {
            when(quizRepository.findByIdForShare(QUIZ_ID)).thenReturn(Optional.of(quiz));
            doThrow(new AppException(ErrorCode.QUIZ_NOT_FOUND))
                    .when(quizAccessService)
                    .checkViewable(quiz, USER_ID);
            expectStartError(ErrorCode.QUIZ_NOT_FOUND);
        }

        @ParameterizedTest
        @EnumSource(value = QuizStatus.class, names = "READY", mode = EnumSource.Mode.EXCLUDE)
        void quizNotReady(QuizStatus status) {
            quiz.setStatus(status);
            when(quizRepository.findByIdForShare(QUIZ_ID)).thenReturn(Optional.of(quiz));
            expectStartError(ErrorCode.QUIZ_NOT_READY);
        }

        @Test
        void quizWithoutQuestions() {
            when(quizRepository.findByIdForShare(QUIZ_ID)).thenReturn(Optional.of(quiz));
            when(questionRepository.countByQuizId(QUIZ_ID)).thenReturn(0L);
            expectStartError(ErrorCode.QUIZ_HAS_NO_QUESTIONS);
        }

        void expectStartError(ErrorCode errorCode) {
            AppException ex = assertThrows(AppException.class, () -> quizAttemptService.startAttempt(USER_ID, QUIZ_ID));
            assertEquals(errorCode, ex.getErrorCode());
            verify(quizAttemptRepository, never()).saveAndFlush(any());
        }
    }

    // ===================== submitAttempt =====================

    @Nested
    class Submit {
        QuizAttempt started;

        @BeforeEach
        void initStarted() {
            started = QuizAttempt.builder()
                    .id(ATTEMPT_ID)
                    .quiz(quiz)
                    .user(user)
                    .startedAt(NOW)
                    .totalQuestions(3)
                    .build();
        }

        void givenStartedAttempt() {
            when(quizAttemptRepository.findQuizIdByIdAndUserId(ATTEMPT_ID, USER_ID))
                    .thenReturn(Optional.of(QUIZ_ID));
            when(quizRepository.findByIdForShare(QUIZ_ID)).thenReturn(Optional.of(quiz));
            when(quizAttemptRepository.findByIdForUpdate(ATTEMPT_ID)).thenReturn(Optional.of(started));
        }

        void givenReadyQuiz() {
            givenStartedAttempt();
            when(questionRepository.findDetailsByQuizId(QUIZ_ID)).thenReturn(List.of(q1, q2, q3));
        }

        void givenFlushWorks() {
            // Giả lập flush: Hibernate sinh khoá ghép của attempt_objective_answers (@MapsId)
            org.mockito.Mockito.doAnswer(inv -> {
                        started.getObjectiveAnswers()
                                .forEach(a -> a.setId(new AttemptAnswerId(
                                        ATTEMPT_ID, a.getQuestion().getId())));
                        return null;
                    })
                    .when(quizAttemptRepository)
                    .flush();
            // Passage 7 chứa q1, q2; passage 8 (listening, có transcript) chứa q3
            when(passageService.getPassageResponses(QUIZ_ID, true))
                    .thenReturn(List.of(passage(7L, 1, null, q1, q2), passage(8L, 2, "https://a.mp3", q3)));
        }

        PassageResponse passage(long id, int position, String audioUrl, Question... questions) {
            return PassageResponse.builder()
                    .id(id)
                    .quizId(QUIZ_ID)
                    .position((short) position)
                    .content("Passage " + id)
                    .audioUrl(audioUrl)
                    .questionCount(questions.length)
                    .questions(Arrays.stream(questions)
                            .map(q -> QuestionMapper.toQuestionResponse(q, true))
                            .toList())
                    .build();
        }

        /** Gộp questions[] của mọi passage theo thứ tự. */
        List<AttemptQuestionResponse> flatQuestions(AttemptResponse response) {
            return response.getPassages().stream()
                    .flatMap(p -> p.getQuestions().stream())
                    .toList();
        }

        /** Đề gồm các câu cho trước, nằm trong một passage; flush sinh khoá ghép cho cả hai bảng câu trả lời. */
        void givenQuizWith(Question... questions) {
            givenStartedAttempt();
            when(questionRepository.findDetailsByQuizId(QUIZ_ID)).thenReturn(List.of(questions));
        }

        void givenEssayFlushWorks(Question... questions) {
            org.mockito.Mockito.doAnswer(inv -> {
                        started.getObjectiveAnswers()
                                .forEach(a -> a.setId(new AttemptAnswerId(
                                        ATTEMPT_ID, a.getQuestion().getId())));
                        started.getSubjectiveAnswers()
                                .forEach(a -> a.setId(new AttemptAnswerId(
                                        ATTEMPT_ID, a.getQuestion().getId())));
                        return null;
                    })
                    .when(quizAttemptRepository)
                    .flush();
            when(passageService.getPassageResponses(QUIZ_ID, true))
                    .thenReturn(List.of(passage(7L, 1, null, questions)));
        }

        @Test
        void essay_savedToSubjectiveAnswers_withoutScore() {
            Question essay = question(104L, 1, QuestionType.ESSAY, null);
            givenQuizWith(essay);
            givenEssayFlushWorks(essay);

            AttemptResponse response =
                    quizAttemptService.submitAttempt(USER_ID, ATTEMPT_ID, request(answer(104L, null, "  My essay ")));

            assertTrue(started.getObjectiveAnswers().isEmpty());
            assertEquals(1, started.getSubjectiveAnswers().size());
            var saved = started.getSubjectiveAnswers().getFirst();
            assertSame(started, saved.getAttempt());
            assertSame(essay, saved.getQuestion());
            assertEquals("My essay", saved.getAnswerText());
            assertEquals(GradingStatus.PENDING, saved.getGradingStatus());
            assertNull(saved.getScore());

            assertNotNull(started.getSubmittedAt());
            assertNull(started.getCorrectCount());
            assertNull(response.getScore());
            assertEquals(1, response.getTotalQuestions());
            AttemptAnswerResponse answer = flatQuestions(response).getFirst().getAnswer();
            assertEquals("My essay", answer.getAnswerText());
            assertEquals(GradingStatus.PENDING, answer.getGradingStatus());
            assertNull(answer.getIsCorrect());
            assertEquals(GradingStatus.PENDING, response.getGradingStatus());
            assertNull(response.getBandScore());
            verify(topicProgressService, never()).recordAttempt(any(), any(), anyInt(), anyInt(), any());
            verify(eventPublisher)
                    .publishEvent(new backend.dev.PLA.dto.ai.EssaySubmittedEvent(ATTEMPT_ID, List.of(104L)));
        }

        @Test
        void essayMixedWithObjective_onlyObjectiveCountsForProgress() {
            Question essay = question(104L, 2, QuestionType.ESSAY, null);
            givenQuizWith(q1, essay);
            givenEssayFlushWorks(q1, essay);

            quizAttemptService.submitAttempt(
                    USER_ID,
                    ATTEMPT_ID,
                    request(answer(q1.getId(), o12.getId(), null), answer(104L, null, "My essay")));

            assertEquals(1, started.getObjectiveAnswers().size());
            assertEquals(1, started.getSubjectiveAnswers().size());
            assertEquals(1, started.getCorrectCount());
            assertEquals(2, started.getTotalQuestions());
            verify(topicProgressService).recordAttempt(USER_ID, quiz, 1, 1, started.getSubmittedAt());
        }

        @Test
        void blankEssay_isNotSaved() {
            Question essay = question(104L, 1, QuestionType.ESSAY, null);
            givenQuizWith(essay);
            givenEssayFlushWorks(essay);

            AttemptResponse response =
                    quizAttemptService.submitAttempt(USER_ID, ATTEMPT_ID, request(answer(104L, null, "   ")));

            assertTrue(started.getSubjectiveAnswers().isEmpty());
            assertNull(flatQuestions(response).getFirst().getAnswer());
            verify(eventPublisher, never()).publishEvent(any(Object.class));
        }

        @Test
        void essayWithOption_throwsTypeMismatch() {
            givenQuizWith(question(104L, 1, QuestionType.ESSAY, null));

            AppException e = assertThrows(
                    AppException.class,
                    () -> quizAttemptService.submitAttempt(
                            USER_ID, ATTEMPT_ID, request(answer(104L, 11L, "My essay"))));
            assertEquals(ErrorCode.ATTEMPT_ANSWER_TYPE_MISMATCH, e.getErrorCode());
        }

        @Test
        void fillBlankOver255_throwsTextSize() {
            givenQuizWith(q2);

            AppException e = assertThrows(
                    AppException.class,
                    () -> quizAttemptService.submitAttempt(
                            USER_ID, ATTEMPT_ID, request(answer(q2.getId(), null, "a".repeat(256)))));
            assertEquals(ErrorCode.ATTEMPT_ANSWER_TEXT_SIZE, e.getErrorCode());
        }

        @Test
        void gradesAllTypes_savesAndReturnsSortedAnswers() {
            givenReadyQuiz();
            givenFlushWorks();
            Instant before = Instant.now();

            // Gửi lộn thứ tự: response phải sắp theo position
            AttemptResponse response = quizAttemptService.submitAttempt(
                    USER_ID,
                    ATTEMPT_ID,
                    request(
                            answer(q3.getId(), null, null),
                            answer(q2.getId(), null, "  Goes   ON "),
                            answer(q1.getId(), o12.getId(), null)));

            verify(quizAttemptRepository).flush();
            verify(quizAttemptRepository, never()).save(any());
            verify(quizAccessService).checkViewable(quiz, USER_ID);

            assertEquals(3, started.getTotalQuestions());
            assertEquals(2, started.getCorrectCount());
            // started_at giữ nguyên lúc bắt đầu, submitted_at là giờ lúc nộp
            assertEquals(NOW, started.getStartedAt());
            assertNotNull(started.getSubmittedAt());
            assertFalse(started.getSubmittedAt().isBefore(before.truncatedTo(ChronoUnit.MICROS)));
            started.getObjectiveAnswers().forEach(a -> assertSame(started, a.getAttempt()));

            assertEquals(ATTEMPT_ID, response.getId());
            assertEquals(2, response.getCorrectCount());
            assertEquals(3, response.getTotalQuestions());
            assertEquals(NOW, response.getStartedAt());
            assertEquals(started.getSubmittedAt(), response.getSubmittedAt());
            assertEquals("Quiz A", response.getQuiz().getName());

            // Không còn questions[] phẳng: passages[] (kèm transcript) bọc questions[] = { question, answer }
            verify(passageService).getPassageResponses(QUIZ_ID, true);
            assertNull(response.getQuestions());
            List<AttemptPassageResponse> passages = response.getPassages();
            assertEquals(
                    List.of(7L, 8L),
                    passages.stream().map(AttemptPassageResponse::getId).toList());
            assertEquals(2, passages.get(0).getQuestions().size());
            assertEquals(1, passages.get(1).getQuestions().size());
            assertEquals("Passage 8", passages.get(1).getContent());
            assertEquals("https://a.mp3", passages.get(1).getAudioUrl());

            List<AttemptQuestionResponse> questions = flatQuestions(response);
            assertEquals(
                    List.of(101L, 102L, 103L),
                    questions.stream().map(q -> q.getQuestion().getId()).toList());
            QuestionResponse first = questions.get(0).getQuestion();
            assertEquals(
                    List.of(11L, 12L),
                    first.getOptions().stream().map(OptionResponse::getId).toList());
            assertTrue(first.getOptions().get(1).getIsCorrect());
            assertEquals("goes on", questions.get(1).getQuestion().getCorrectText());

            List<AttemptAnswerResponse> answers =
                    questions.stream().map(AttemptQuestionResponse::getAnswer).toList();
            answers.forEach(a -> assertEquals(ATTEMPT_ID, a.getAttemptId()));
            assertEquals(12L, answers.get(0).getSelectedOptionId());
            assertTrue(answers.get(0).getIsCorrect());
            // answerText lưu bản đã trim, còn so đáp án thì chuẩn hoá hoa thường + khoảng trắng
            assertEquals("Goes   ON", answers.get(1).getAnswerText());
            assertTrue(answers.get(1).getIsCorrect());
            assertNull(answers.get(2).getSelectedOptionId());
            assertNull(answers.get(2).getAnswerText());
            assertFalse(answers.get(2).getIsCorrect());
        }

        @Test
        void totalQuestionsTakenFromCurrentQuiz() {
            // Lúc bắt đầu đề có 5 câu, lúc nộp còn 3
            started.setTotalQuestions(5);
            givenReadyQuiz();
            givenFlushWorks();

            AttemptResponse response = quizAttemptService.submitAttempt(
                    USER_ID, ATTEMPT_ID, request(answer(q1.getId(), o12.getId(), null)));

            assertEquals(3, response.getTotalQuestions());
        }

        @Test
        void updatesTopicProgress_afterSavingAttempt() {
            givenReadyQuiz();
            givenFlushWorks();

            quizAttemptService.submitAttempt(
                    USER_ID,
                    ATTEMPT_ID,
                    request(answer(q1.getId(), o12.getId(), null), answer(q2.getId(), null, "goes on")));

            // Gọi sau khi đã lưu attempt, với user nộp bài, số câu đúng / tổng số câu và giờ nộp
            var order = inOrder(quizAttemptRepository, topicProgressService);
            order.verify(quizAttemptRepository).flush();
            order.verify(topicProgressService).recordAttempt(USER_ID, quiz, 2, 3, started.getSubmittedAt());
        }

        @Test
        void locksQuizBeforeAttempt() {
            givenReadyQuiz();
            givenFlushWorks();

            quizAttemptService.submitAttempt(USER_ID, ATTEMPT_ID, request(answer(q1.getId(), o12.getId(), null)));

            // Cùng thứ tự khoá với luồng xoá quiz (quiz trước, lượt làm sau) để tránh deadlock
            var order = inOrder(quizRepository, quizAttemptRepository);
            order.verify(quizRepository).findByIdForShare(QUIZ_ID);
            order.verify(quizAttemptRepository).findByIdForUpdate(ATTEMPT_ID);
        }

        @Test
        void wrongOptionAndWrongText_areIncorrect() {
            givenReadyQuiz();
            givenFlushWorks();

            AttemptResponse response = quizAttemptService.submitAttempt(
                    USER_ID,
                    ATTEMPT_ID,
                    request(answer(q1.getId(), o11.getId(), null), answer(q2.getId(), null, "go on")));

            assertEquals(0, response.getCorrectCount());
            assertEquals(3, response.getTotalQuestions());
            assertEquals(3, flatQuestions(response).size());
            assertFalse(flatQuestions(response).get(0).getAnswer().getIsCorrect());
            assertFalse(flatQuestions(response).get(1).getAnswer().getIsCorrect());
            // q3 không gửi lên → answer = null
            assertNull(flatQuestions(response).get(2).getAnswer());
        }

        @Test
        void blankAnswerText_isTreatedAsSkipped() {
            givenReadyQuiz();
            givenFlushWorks();

            // "   " trên câu SINGLE_CHOICE không bị coi là gửi answerText (không lỗi mismatch)
            AttemptResponse response = quizAttemptService.submitAttempt(
                    USER_ID, ATTEMPT_ID, request(answer(q1.getId(), null, "   "), answer(q2.getId(), null, "  ")));

            assertEquals(0, response.getCorrectCount());
            flatQuestions(response).stream()
                    .map(AttemptQuestionResponse::getAnswer)
                    .limit(2)
                    .forEach(a -> {
                        assertNull(a.getAnswerText());
                        assertFalse(a.getIsCorrect());
                    });
            assertNull(flatQuestions(response).get(2).getAnswer());
        }

        @Test
        void fillBlankWithoutCorrectText_isIncorrect() {
            q2.setCorrectText(null);
            givenReadyQuiz();
            givenFlushWorks();

            AttemptResponse response =
                    quizAttemptService.submitAttempt(USER_ID, ATTEMPT_ID, request(answer(q2.getId(), null, "goes on")));

            assertEquals(0, response.getCorrectCount());
        }

        @Test
        void attemptNotFoundOrOfOtherUser() {
            when(quizAttemptRepository.findQuizIdByIdAndUserId(ATTEMPT_ID, USER_ID))
                    .thenReturn(Optional.empty());

            expectError(ErrorCode.ATTEMPT_NOT_FOUND, request(answer(q1.getId(), o12.getId(), null)));
            verify(quizRepository, never()).findByIdForShare(any());
        }

        @Test
        void quizDeletedMeanwhile() {
            when(quizAttemptRepository.findQuizIdByIdAndUserId(ATTEMPT_ID, USER_ID))
                    .thenReturn(Optional.of(QUIZ_ID));
            when(quizRepository.findByIdForShare(QUIZ_ID)).thenReturn(Optional.empty());

            expectError(ErrorCode.ATTEMPT_NOT_FOUND, request(answer(q1.getId(), o12.getId(), null)));
        }

        @Test
        void alreadySubmitted() {
            started.setSubmittedAt(NOW);
            started.setCorrectCount(1);
            givenStartedAttempt();

            expectError(ErrorCode.ATTEMPT_ALREADY_SUBMITTED, request(answer(q1.getId(), o11.getId(), null)));
            assertEquals(NOW, started.getSubmittedAt());
            assertEquals(1, started.getCorrectCount());
            verify(questionRepository, never()).findDetailsByQuizId(any());
        }

        @Test
        void notOwner() {
            givenStartedAttempt();
            doThrow(new AppException(ErrorCode.QUIZ_NOT_FOUND))
                    .when(quizAccessService)
                    .checkViewable(quiz, USER_ID);

            expectError(ErrorCode.QUIZ_NOT_FOUND, request(answer(q1.getId(), o12.getId(), null)));
        }

        @ParameterizedTest
        @EnumSource(value = QuizStatus.class, names = "READY", mode = EnumSource.Mode.EXCLUDE)
        void quizNotReady(QuizStatus status) {
            quiz.setStatus(status);
            givenStartedAttempt();

            expectError(ErrorCode.QUIZ_NOT_READY, request(answer(q1.getId(), o12.getId(), null)));
            verify(questionRepository, never()).findDetailsByQuizId(any());
        }

        @Test
        void quizWithoutQuestions() {
            givenStartedAttempt();
            when(questionRepository.findDetailsByQuizId(QUIZ_ID)).thenReturn(List.of());

            expectError(ErrorCode.QUIZ_HAS_NO_QUESTIONS, request(answer(q1.getId(), o12.getId(), null)));
        }

        @Test
        void questionNotInQuiz() {
            givenReadyQuiz();
            expectError(ErrorCode.ATTEMPT_QUESTION_NOT_IN_QUIZ, request(answer(999L, null, "goes")));
        }

        @Test
        void duplicatedQuestion() {
            givenReadyQuiz();
            expectError(
                    ErrorCode.ATTEMPT_QUESTION_DUPLICATED,
                    request(answer(q1.getId(), o12.getId(), null), answer(q1.getId(), o11.getId(), null)));
        }

        @Test
        void optionOfOtherQuestion() {
            givenReadyQuiz();
            expectError(ErrorCode.ATTEMPT_OPTION_NOT_IN_QUESTION, request(answer(q1.getId(), o31.getId(), null)));
        }

        @Test
        void optionOnQuestionWithoutOptions() {
            q3.setOptions(null);
            givenReadyQuiz();
            expectError(ErrorCode.ATTEMPT_OPTION_NOT_IN_QUESTION, request(answer(q3.getId(), o31.getId(), null)));
        }

        @Test
        void singleChoiceWithAnswerText() {
            givenReadyQuiz();
            expectError(ErrorCode.ATTEMPT_ANSWER_TYPE_MISMATCH, request(answer(q1.getId(), null, "goes")));
        }

        @Test
        void fillBlankWithOptionId() {
            givenReadyQuiz();
            expectError(ErrorCode.ATTEMPT_ANSWER_TYPE_MISMATCH, request(answer(q2.getId(), o12.getId(), null)));
        }

        @Test
        void errorAfterValidAnswers_savesNothing() {
            givenReadyQuiz();
            // Câu đầu hợp lệ, câu sau lỗi: cả lượt bị huỷ
            expectError(
                    ErrorCode.ATTEMPT_QUESTION_NOT_IN_QUIZ,
                    request(answer(q1.getId(), o12.getId(), null), answer(999L, null, null)));
        }

        void expectError(ErrorCode errorCode, AttemptRequest request) {
            AppException ex = assertThrows(
                    AppException.class, () -> quizAttemptService.submitAttempt(USER_ID, ATTEMPT_ID, request));
            assertEquals(errorCode, ex.getErrorCode());
            verify(quizAttemptRepository, never()).flush();
            verify(topicProgressService, never()).recordAttempt(any(), any(), anyInt(), anyInt(), any());
        }
    }

    // ===================== getMyAttempts =====================

    @Nested
    class MyAttempts {
        @Test
        void pagesNewestFirst_withoutAnswers() {
            QuizAttempt attempt = attempt(5L);
            when(quizAttemptRepository.findByUserIdAndSubmittedAtIsNotNull(any(), any()))
                    .thenAnswer(inv -> new PageImpl<>(List.of(attempt), inv.getArgument(1), 3));

            PageResponse<AttemptResponse> page = quizAttemptService.getMyAttempts(
                    USER_ID, AttemptSearchRequest.builder().page(1).size(2).build());

            ArgumentCaptor<Pageable> pageable = ArgumentCaptor.forClass(Pageable.class);
            verify(quizAttemptRepository)
                    .findByUserIdAndSubmittedAtIsNotNull(org.mockito.ArgumentMatchers.eq(USER_ID), pageable.capture());
            assertEquals(1, pageable.getValue().getPageNumber());
            assertEquals(2, pageable.getValue().getPageSize());
            assertEquals(
                    Sort.by(Sort.Direction.DESC, "submittedAt").and(Sort.by(Sort.Direction.DESC, "id")),
                    pageable.getValue().getSort());

            assertEquals(1, page.getPage());
            assertEquals(2, page.getSize());
            assertEquals(3, page.getTotalElements());
            assertEquals(2, page.getTotalPages());
            assertEquals(1, page.getContent().size());
            assertEquals(5L, page.getContent().get(0).getId());
            assertEquals("READING", page.getContent().get(0).getSkill().getCode());
            assertEquals(5.0, page.getContent().get(0).getScore());
            assertNull(page.getContent().get(0).getQuestions());
        }

        @Test
        void empty() {
            Page<QuizAttempt> empty = new PageImpl<>(List.of(), PageRequest.of(0, 20), 0);
            when(quizAttemptRepository.findByUserIdAndSubmittedAtIsNotNull(any(), any()))
                    .thenReturn(empty);

            PageResponse<AttemptResponse> page = quizAttemptService.getMyAttempts(USER_ID, new AttemptSearchRequest());

            assertTrue(page.getContent().isEmpty());
            assertEquals(0, page.getTotalElements());
        }
    }

    // ===================== getRecentAttempts =====================

    @Nested
    class RecentAttempts {
        @BeforeEach
        void fixClock() {
            // Hôm nay theo giờ VN là 27/11/2026 (06:30 sáng)
            when(clock.instant()).thenReturn(TestClocks.VN_MORNING.instant());
            when(clock.getZone()).thenReturn(TestClocks.VN_ZONE);
        }

        Instant capturedFrom() {
            ArgumentCaptor<Instant> from = ArgumentCaptor.forClass(Instant.class);
            verify(quizAttemptRepository)
                    .findByUserIdAndSubmittedAtGreaterThanEqualOrderBySubmittedAtDescIdDesc(
                            org.mockito.ArgumentMatchers.eq(USER_ID), from.capture());
            return from.getValue();
        }

        @Test
        void days30_fromStartOfDayTodayMinus29_newestFirst_withoutAnswers() {
            QuizAttempt attempt = attempt(5L);
            when(quizAttemptRepository.findByUserIdAndSubmittedAtGreaterThanEqualOrderBySubmittedAtDescIdDesc(
                            any(), any()))
                    .thenReturn(List.of(attempt));

            List<AttemptResponse> result = quizAttemptService.getRecentAttempts(
                    USER_ID, RecentAttemptRequest.builder().days(30).build());

            // 0h ngày 29/10/2026 giờ VN (27/11 - 29 ngày) = 17h ngày 28/10 UTC
            assertEquals(Instant.parse("2026-10-28T17:00:00Z"), capturedFrom());

            assertEquals(1, result.size());
            assertEquals(5L, result.get(0).getId());
            assertEquals("READING", result.get(0).getSkill().getCode());
            assertEquals("Reading", result.get(0).getSkill().getName());
            assertEquals(5.0, result.get(0).getScore());
            assertNull(result.get(0).getQuestions());
        }

        @Test
        void days1_isTodayFromMidnight() {
            when(quizAttemptRepository.findByUserIdAndSubmittedAtGreaterThanEqualOrderBySubmittedAtDescIdDesc(
                            any(), any()))
                    .thenReturn(List.of());

            quizAttemptService.getRecentAttempts(
                    USER_ID, RecentAttemptRequest.builder().days(1).build());

            // 0h ngày 27/11 giờ VN, dù lúc đó UTC vẫn là ngày 26/11
            assertEquals(Instant.parse("2026-11-26T17:00:00Z"), capturedFrom());
        }

        @Test
        void defaultIs90Days() {
            when(quizAttemptRepository.findByUserIdAndSubmittedAtGreaterThanEqualOrderBySubmittedAtDescIdDesc(
                            any(), any()))
                    .thenReturn(List.of());

            List<AttemptResponse> result = quizAttemptService.getRecentAttempts(USER_ID, new RecentAttemptRequest());

            // 0h ngày 30/08/2026 giờ VN (27/11 - 89 ngày)
            assertEquals(Instant.parse("2026-08-29T17:00:00Z"), capturedFrom());
            assertTrue(result.isEmpty());
        }
    }

    // ===================== getQuizAttempts =====================

    @Nested
    class QuizAttempts {
        QuizResponse quizResponse;

        @BeforeEach
        void initQuizResponse() {
            quizResponse = QuizResponse.builder()
                    .id(QUIZ_ID)
                    .passages(List.of(PassageResponse.builder()
                            .questions(List.of(
                                    QuestionResponse.builder().id(101L).build(),
                                    QuestionResponse.builder().id(102L).build()))
                            .build()))
                    .build();
        }

        @Test
        void groupsAnswersByAttempt() {
            when(quizService.getQuizDetail(QUIZ_ID)).thenReturn(quizResponse);
            when(quizAttemptRepository.findByQuizIdAndUserIdAndSubmittedAtIsNotNullOrderBySubmittedAtDescIdDesc(
                            QUIZ_ID, USER_ID))
                    .thenReturn(List.of(attempt(9L), attempt(8L)));
            when(attemptObjectiveAnswerRepository.findByAttemptIds(anyCollection()))
                    .thenReturn(List.of(
                            savedAnswer(9L, 101L, 12L, null, true),
                            savedAnswer(8L, 101L, 11L, null, false),
                            savedAnswer(9L, 102L, null, "goes on", true)));

            QuizAttemptHistoryResponse response = quizAttemptService.getQuizAttempts(USER_ID, QUIZ_ID);

            verify(attemptObjectiveAnswerRepository).findByAttemptIds(List.of(9L, 8L));
            assertSame(quizResponse, response.getQuiz());
            assertEquals(2, response.getAttempts().size());

            AttemptResponse newest = response.getAttempts().get(0);
            assertEquals(9L, newest.getId());
            assertEquals(2, newest.getQuestions().size());
            assertEquals(12L, newest.getQuestions().get(0).getAnswer().getSelectedOptionId());
            assertEquals("goes on", newest.getQuestions().get(1).getAnswer().getAnswerText());

            AttemptResponse older = response.getAttempts().get(1);
            assertEquals(8L, older.getId());
            assertFalse(older.getQuestions().get(0).getAnswer().getIsCorrect());
            assertNull(older.getQuestions().get(1).getAnswer());
        }

        @Test
        void includesEssayOfEachAttempt() {
            when(quizService.getQuizDetail(QUIZ_ID)).thenReturn(quizResponse);
            when(quizAttemptRepository.findByQuizIdAndUserIdAndSubmittedAtIsNotNullOrderBySubmittedAtDescIdDesc(
                            QUIZ_ID, USER_ID))
                    .thenReturn(List.of(attempt(9L), attempt(8L)));
            when(attemptSubjectiveAnswerRepository.findByAttemptIds(List.of(9L, 8L)))
                    .thenReturn(List.of(savedEssay(9L, 102L, "Essay 9"), savedEssay(8L, 102L, "Essay 8")));

            QuizAttemptHistoryResponse response = quizAttemptService.getQuizAttempts(USER_ID, QUIZ_ID);

            for (AttemptResponse attempt : response.getAttempts()) {
                AttemptAnswerResponse answer = attempt.getQuestions().get(1).getAnswer();
                assertEquals("Essay " + attempt.getId(), answer.getAnswerText());
                assertEquals(GradingStatus.PENDING, answer.getGradingStatus());
                assertNull(answer.getIsCorrect());
            }
        }

        @Test
        void noAttempts_throwsQuizNoAttempts_withoutLoadingAnswers() {
            when(quizAttemptRepository.findByQuizIdAndUserIdAndSubmittedAtIsNotNullOrderBySubmittedAtDescIdDesc(
                            QUIZ_ID, USER_ID))
                    .thenReturn(List.of());

            AppException ex =
                    assertThrows(AppException.class, () -> quizAttemptService.getQuizAttempts(USER_ID, QUIZ_ID));
            assertEquals(ErrorCode.QUIZ_NO_ATTEMPTS, ex.getErrorCode());
            // Không trả đề kèm đáp án, không đọc câu trả lời
            verify(quizService, never()).getQuizDetail(any());
            verify(attemptObjectiveAnswerRepository, never()).findByAttemptIds(anyCollection());
            verify(attemptSubjectiveAnswerRepository, never()).findByAttemptIds(anyCollection());
        }

        @Test
        void quizErrorsArePropagated() {
            // 404 do QuizAccessService ném (quiz không tồn tại hoặc của user khác): không lấy đề kèm đáp án, không đọc
            // lượt làm
            when(quizAccessService.findViewableQuiz(USER_ID, QUIZ_ID))
                    .thenThrow(new AppException(ErrorCode.QUIZ_NOT_FOUND));

            AppException ex =
                    assertThrows(AppException.class, () -> quizAttemptService.getQuizAttempts(USER_ID, QUIZ_ID));
            assertEquals(ErrorCode.QUIZ_NOT_FOUND, ex.getErrorCode());
            verify(quizAttemptRepository, never())
                    .findByQuizIdAndUserIdAndSubmittedAtIsNotNullOrderBySubmittedAtDescIdDesc(any(), any());
        }
    }

    // ===================== getAttempt =====================

    @Nested
    class GetAttempt {
        @Test
        void mergesObjectiveAndEssayAnswers() {
            when(quizAttemptRepository.findByIdAndUserId(9L, USER_ID)).thenReturn(Optional.of(attempt(9L)));
            when(passageService.getPassageResponses(QUIZ_ID, true))
                    .thenReturn(List.of(PassageResponse.builder()
                            .id(7L)
                            .questions(List.of(
                                    QuestionResponse.builder().id(101L).build(),
                                    QuestionResponse.builder().id(104L).build()))
                            .build()));
            when(attemptObjectiveAnswerRepository.findByAttemptIds(List.of(9L)))
                    .thenReturn(List.of(savedAnswer(9L, 101L, 12L, null, true)));
            when(attemptSubjectiveAnswerRepository.findByAttemptIds(List.of(9L)))
                    .thenReturn(List.of(savedEssay(9L, 104L, "My essay")));

            AttemptResponse response = quizAttemptService.getAttempt(USER_ID, 9L);

            List<AttemptQuestionResponse> questions =
                    response.getPassages().getFirst().getQuestions();
            assertTrue(questions.get(0).getAnswer().getIsCorrect());
            assertNull(questions.get(0).getAnswer().getGradingStatus());
            assertEquals("My essay", questions.get(1).getAnswer().getAnswerText());
            assertEquals(GradingStatus.PENDING, questions.get(1).getAnswer().getGradingStatus());
        }
    }

    // ===================== Helpers =====================

    static AttemptSubjectiveAnswer savedEssay(long attemptId, long questionId, String text) {
        return AttemptSubjectiveAnswer.builder()
                .id(new AttemptAnswerId(attemptId, questionId))
                .answerText(text)
                .build();
    }

    Question question(long id, int position, QuestionType type, String correctText, Option... options) {
        Question question = Question.builder()
                .id(id)
                .quiz(quiz)
                .position((short) position)
                .type(type)
                .content("Question " + id)
                .correctText(correctText)
                .options(Arrays.asList(options))
                .build();
        for (int i = 0; i < options.length; i++) {
            options[i].setQuestion(question);
            options[i].setPosition((short) (i + 1));
        }
        return question;
    }

    static AttemptAnswerRequest answer(Long questionId, Long optionId, String answerText) {
        return AttemptAnswerRequest.builder()
                .questionId(questionId)
                .optionId(optionId)
                .answerText(answerText)
                .build();
    }

    static AttemptRequest request(AttemptAnswerRequest... answers) {
        return AttemptRequest.builder().answers(List.of(answers)).build();
    }

    QuizAttempt attempt(long id) {
        return QuizAttempt.builder()
                .id(id)
                .quiz(quiz)
                .user(user)
                .startedAt(NOW)
                .submittedAt(NOW)
                .correctCount(1)
                .totalQuestions(2)
                .build();
    }

    static AttemptObjectiveAnswer savedAnswer(
            long attemptId, long questionId, Long optionId, String text, boolean correct) {
        return AttemptObjectiveAnswer.builder()
                .id(new AttemptAnswerId(attemptId, questionId))
                .selectedOption(
                        optionId == null ? null : Option.builder().id(optionId).build())
                .answerText(text)
                .isCorrect(correct)
                .build();
    }
}
