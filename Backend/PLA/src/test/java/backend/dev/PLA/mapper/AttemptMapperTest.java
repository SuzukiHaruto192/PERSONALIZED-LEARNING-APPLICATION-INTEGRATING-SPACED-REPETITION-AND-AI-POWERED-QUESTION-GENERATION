package backend.dev.PLA.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import backend.dev.PLA.dto.response.quiz.AttemptAnswerResponse;
import backend.dev.PLA.dto.response.quiz.AttemptPassageResponse;
import backend.dev.PLA.dto.response.quiz.AttemptQuestionResponse;
import backend.dev.PLA.dto.response.quiz.AttemptResponse;
import backend.dev.PLA.dto.response.quiz.PassageResponse;
import backend.dev.PLA.dto.response.quiz.QuestionResponse;
import backend.dev.PLA.entities.quiz.AttemptAnswerId;
import backend.dev.PLA.entities.quiz.AttemptObjectiveAnswer;
import backend.dev.PLA.entities.quiz.Option;
import backend.dev.PLA.entities.quiz.Quiz;
import backend.dev.PLA.entities.quiz.QuizAttempt;
import backend.dev.PLA.entities.quiz.Skill;
import backend.dev.PLA.entities.quiz.Topic;
import backend.dev.PLA.services.quiz.TopicProgressService;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class AttemptMapperTest {

    private final Skill reading =
            Skill.builder().id((short) 2).code("READING").name("Reading").build();
    private final Topic dailyRoutine =
            Topic.builder().id(5L).nameVi("Thói quen hằng ngày").build();
    private final Quiz quiz = Quiz.builder()
            .id(1L)
            .title("Quiz A")
            .skill(reading)
            .topic(dailyRoutine)
            .build();
    private final Instant now = Instant.parse("2026-11-18T08:00:00Z");
    private final QuizAttempt attempt = QuizAttempt.builder()
            .id(3L)
            .quiz(quiz)
            .startedAt(now)
            .submittedAt(now)
            .correctCount(1)
            .totalQuestions(3)
            .build();

    private AttemptObjectiveAnswer answer(
            long attemptId, long questionId, Long optionId, String text, boolean correct) {
        return AttemptObjectiveAnswer.builder()
                .id(new AttemptAnswerId(attemptId, questionId))
                .selectedOption(
                        optionId == null ? null : Option.builder().id(optionId).build())
                .answerText(text)
                .isCorrect(correct)
                .build();
    }

    @Test
    void toAttemptResponse_mapsSummaryWithoutQuestions() {
        AttemptResponse response = AttemptMapper.toAttemptResponse(attempt);

        assertEquals(3L, response.getId());
        assertEquals(1L, response.getQuiz().getId());
        assertEquals("Quiz A", response.getQuiz().getName());
        assertEquals(2L, response.getSkill().getId());
        assertEquals("READING", response.getSkill().getCode());
        assertEquals("Reading", response.getSkill().getName());
        assertEquals(5L, response.getTopic().getId());
        assertEquals("Thói quen hằng ngày", response.getTopic().getName());
        assertNull(response.getCustomTopic());
        assertEquals(now, response.getStartedAt());
        assertEquals(now, response.getSubmittedAt());
        assertEquals(1, response.getCorrectCount());
        assertEquals(3, response.getTotalQuestions());
        assertEquals(3.3, response.getScore());
        assertNull(response.getQuestions());
    }

    @Test
    void toAttemptResponse_score_isOn10PointScale() {
        attempt.setCorrectCount(3);
        assertEquals(10.0, AttemptMapper.toAttemptResponse(attempt).getScore());
        // 6.666... làm tròn HALF_UP 1 chữ số
        attempt.setCorrectCount(2);
        assertEquals(6.7, AttemptMapper.toAttemptResponse(attempt).getScore());
        // 2/8 = 2.5, 1/8 = 1.25 -> 1.3 (HALF_UP)
        attempt.setTotalQuestions(8);
        assertEquals(2.5, AttemptMapper.toAttemptResponse(attempt).getScore());
        attempt.setCorrectCount(1);
        assertEquals(1.3, AttemptMapper.toAttemptResponse(attempt).getScore());
        attempt.setTotalQuestions(3);
        attempt.setCorrectCount(0);
        assertEquals(0.0, AttemptMapper.toAttemptResponse(attempt).getScore());
    }

    @Test
    void toAttemptResponse_score_matchesTopicProgressScore() {
        for (int total = 1; total <= 12; total++) {
            for (int correct = 0; correct <= total; correct++) {
                attempt.setCorrectCount(correct);
                attempt.setTotalQuestions(total);
                assertEquals(
                        TopicProgressService.calculateScore(correct, total).doubleValue(),
                        AttemptMapper.toAttemptResponse(attempt).getScore());
            }
        }
    }

    @Test
    void toAttemptResponse_unsubmitted_scoreIsNull() {
        attempt.setSubmittedAt(null);
        attempt.setCorrectCount(null);
        assertNull(AttemptMapper.toAttemptResponse(attempt).getScore());
    }

    @Test
    void toAttemptResponse_zeroOrNullTotal_scoreIsNull() {
        attempt.setTotalQuestions(0);
        assertNull(AttemptMapper.toAttemptResponse(attempt).getScore());
        attempt.setTotalQuestions(null);
        assertNull(AttemptMapper.toAttemptResponse(attempt).getScore());
    }

    @Test
    void toAttemptResponse_customTopic_topicIsNull() {
        quiz.setTopic(null);
        quiz.setCustomTopic("Du lịch Đà Lạt");

        AttemptResponse response = AttemptMapper.toAttemptResponse(attempt);

        assertNull(response.getTopic());
        assertEquals("Du lịch Đà Lạt", response.getCustomTopic());
    }

    @Test
    void toAttemptResponse_quizWithoutSkill_skillIsNull() {
        quiz.setSkill(null);
        assertNull(AttemptMapper.toAttemptResponse(attempt).getSkill());
    }

    @Test
    void toAttemptAnswerResponse_mapsIdsAndOption() {
        AttemptAnswerResponse withOption = AttemptMapper.toAttemptAnswerResponse(answer(3, 15, 31L, null, true));
        assertEquals(3L, withOption.getAttemptId());
        assertEquals(15L, withOption.getQuestionId());
        assertEquals(31L, withOption.getSelectedOptionId());
        assertNull(withOption.getAnswerText());
        assertTrue(withOption.getIsCorrect());

        AttemptAnswerResponse skipped = AttemptMapper.toAttemptAnswerResponse(answer(3, 17, null, null, false));
        assertNull(skipped.getSelectedOptionId());
        assertFalse(skipped.getIsCorrect());
    }

    @Test
    void toAttemptHistoryResponse_pairsEveryQuestionWithItsAnswer() {
        QuestionResponse q15 = QuestionResponse.builder().id(15L).build();
        QuestionResponse q16 = QuestionResponse.builder().id(16L).build();
        QuestionResponse q17 = QuestionResponse.builder().id(17L).build();

        AttemptResponse response = AttemptMapper.toAttemptHistoryResponse(
                attempt,
                List.of(q15, q16, q17),
                List.of(
                        answer(3, 16, null, "goes", true),
                        answer(3, 15, 31L, null, false),
                        // Câu trả lời của lượt khác phải bị bỏ qua
                        answer(99, 17, 40L, null, true)),
                List.of());

        List<AttemptQuestionResponse> questions = response.getQuestions();
        assertEquals(3, questions.size());
        assertSame(q15, questions.get(0).getQuestion());
        assertEquals(31L, questions.get(0).getAnswer().getSelectedOptionId());
        assertSame(q16, questions.get(1).getQuestion());
        assertEquals("goes", questions.get(1).getAnswer().getAnswerText());
        assertSame(q17, questions.get(2).getQuestion());
        assertNull(questions.get(2).getAnswer());
    }

    @Test
    void toAttemptHistoryResponse_noAnswers_allAnswersNull() {
        AttemptResponse response = AttemptMapper.toAttemptHistoryResponse(
                attempt, List.of(QuestionResponse.builder().id(15L).build()), List.of(), List.of());

        assertEquals(1, response.getQuestions().size());
        assertNull(response.getQuestions().get(0).getAnswer());
    }

    @Test
    void toAttemptDetailResponse_nestsQuestionsWithAnswersInPassages() {
        QuestionResponse q15 = QuestionResponse.builder().id(15L).build();
        QuestionResponse q16 = QuestionResponse.builder().id(16L).build();
        QuestionResponse q17 = QuestionResponse.builder().id(17L).build();
        PassageResponse reading = PassageResponse.builder()
                .id(7L)
                .quizId(1L)
                .position((short) 1)
                .content("Passage")
                .questionCount(2)
                .questions(List.of(q15, q16))
                .build();
        PassageResponse listening = PassageResponse.builder()
                .id(8L)
                .quizId(1L)
                .position((short) 2)
                .content("Transcript")
                .audioUrl("https://example.com/a.mp3")
                .questionCount(1)
                .questions(List.of(q17))
                .build();

        AttemptResponse response = AttemptMapper.toAttemptDetailResponse(
                attempt,
                List.of(reading, listening),
                List.of(
                        answer(3, 16, null, "goes", true),
                        answer(3, 15, 31L, null, false),
                        // Câu trả lời của lượt khác phải bị bỏ qua
                        answer(99, 17, 40L, null, true)),
                List.of());

        assertNull(response.getQuestions());
        assertEquals(3L, response.getId());
        List<AttemptPassageResponse> passages = response.getPassages();
        assertEquals(2, passages.size());

        AttemptPassageResponse first = passages.get(0);
        assertEquals(7L, first.getId());
        assertEquals((short) 1, first.getPosition());
        assertEquals("Passage", first.getContent());
        assertNull(first.getAudioUrl());
        assertEquals(2, first.getQuestionCount());
        assertEquals(2, first.getQuestions().size());
        assertSame(q15, first.getQuestions().get(0).getQuestion());
        assertEquals(31L, first.getQuestions().get(0).getAnswer().getSelectedOptionId());
        assertSame(q16, first.getQuestions().get(1).getQuestion());
        assertEquals("goes", first.getQuestions().get(1).getAnswer().getAnswerText());

        AttemptPassageResponse second = passages.get(1);
        assertEquals(8L, second.getId());
        assertEquals("Transcript", second.getContent());
        assertEquals("https://example.com/a.mp3", second.getAudioUrl());
        assertSame(q17, second.getQuestions().get(0).getQuestion());
        assertNull(second.getQuestions().get(0).getAnswer());
    }

    @Test
    void toAttemptDetailResponse_passageWithoutQuestions_emptyList() {
        PassageResponse empty =
                PassageResponse.builder().id(7L).position((short) 1).build();

        AttemptResponse response = AttemptMapper.toAttemptDetailResponse(attempt, List.of(empty), List.of(), List.of());

        assertEquals(1, response.getPassages().size());
        assertTrue(response.getPassages().get(0).getQuestions().isEmpty());
    }
}
