package backend.dev.PLA.mapper;

import backend.dev.PLA.dto.response.quiz.AttemptAnswerResponse;
import backend.dev.PLA.dto.response.quiz.AttemptQuestionResponse;
import backend.dev.PLA.dto.response.quiz.AttemptResponse;
import backend.dev.PLA.dto.response.quiz.QuestionResponse;
import backend.dev.PLA.dto.response.quiz.RefResponse;
import backend.dev.PLA.dto.response.quiz.SkillRefResponse;
import backend.dev.PLA.entities.quiz.AttemptAnswer;
import backend.dev.PLA.entities.quiz.Quiz;
import backend.dev.PLA.entities.quiz.QuizAttempt;
import backend.dev.PLA.entities.quiz.Skill;
import backend.dev.PLA.entities.quiz.Topic;
import backend.dev.PLA.services.quiz.TopicProgressService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class AttemptMapper {

    public static AttemptResponse toAttemptResponse(QuizAttempt attempt) {
        Quiz quiz = attempt.getQuiz();
        Skill skill = quiz.getSkill();
        Topic topic = quiz.getTopic();
        return AttemptResponse.builder()
                .id(attempt.getId())
                .quiz(new RefResponse(quiz.getId(), quiz.getTitle()))
                .skill(
                        skill == null
                                ? null
                                : new SkillRefResponse(skill.getId().longValue(), skill.getCode(), skill.getName()))
                .topic(topic == null ? null : new RefResponse(topic.getId(), topic.getNameVi()))
                .customTopic(quiz.getCustomTopic())
                .startedAt(attempt.getStartedAt())
                .submittedAt(attempt.getSubmittedAt())
                .score(score(attempt.getCorrectCount(), attempt.getTotalQuestions()))
                .correctCount(attempt.getCorrectCount())
                .totalQuestions(attempt.getTotalQuestions())
                .build();
    }

    /**
     * Điểm thang 10, làm tròn 1 chữ số (HALF_UP), dùng chung công thức với TopicProgressService để khớp với điểm quy
     * ra rating FSRS. null khi lượt chưa nộp hoặc quiz không có câu nào.
     */
    private static Double score(Integer correctCount, Integer totalQuestions) {
        if (correctCount == null || totalQuestions == null || totalQuestions == 0) {
            return null;
        }
        return TopicProgressService.calculateScore(correctCount, totalQuestions).doubleValue();
    }

    /**
     * Response lịch sử: ghép từng câu hỏi (đã sắp theo position, kèm options) với câu trả lời của lượt làm theo
     * questionId. Câu không có câu trả lời thì answer = null.
     */
    public static AttemptResponse toAttemptHistoryResponse(
            QuizAttempt attempt, List<QuestionResponse> questions, List<AttemptAnswer> answers) {
        Map<Long, AttemptAnswerResponse> answerByQuestion = new HashMap<>();
        for (AttemptAnswer answer : answers) {
            if (!Objects.equals(answer.getId().getAttemptId(), attempt.getId())) {
                continue;
            }
            answerByQuestion.put(answer.getId().getQuestionId(), toAttemptAnswerResponse(answer));
        }
        AttemptResponse response = toAttemptResponse(attempt);
        response.setQuestions(questions.stream()
                .map(question -> new AttemptQuestionResponse(question, answerByQuestion.get(question.getId())))
                .toList());
        return response;
    }

    public static AttemptAnswerResponse toAttemptAnswerResponse(AttemptAnswer answer) {
        return AttemptAnswerResponse.builder()
                .attemptId(answer.getId().getAttemptId())
                .questionId(answer.getId().getQuestionId())
                .selectedOptionId(
                        answer.getSelectedOption() == null
                                ? null
                                : answer.getSelectedOption().getId())
                .answerText(answer.getAnswerText())
                .isCorrect(answer.isCorrect())
                .build();
    }
}
