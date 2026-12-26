package backend.dev.PLA.mapper;

import backend.dev.PLA.dto.ai.EssayFeedback;
import backend.dev.PLA.dto.ai.EssayGrade;
import backend.dev.PLA.dto.response.quiz.AttemptAnswerResponse;
import backend.dev.PLA.dto.response.quiz.AttemptPassageResponse;
import backend.dev.PLA.dto.response.quiz.AttemptQuestionResponse;
import backend.dev.PLA.dto.response.quiz.AttemptResponse;
import backend.dev.PLA.dto.response.quiz.PassageResponse;
import backend.dev.PLA.dto.response.quiz.QuestionResponse;
import backend.dev.PLA.dto.response.quiz.RefResponse;
import backend.dev.PLA.dto.response.quiz.SkillRefResponse;
import backend.dev.PLA.entities.quiz.AttemptObjectiveAnswer;
import backend.dev.PLA.entities.quiz.AttemptSubjectiveAnswer;
import backend.dev.PLA.entities.quiz.Quiz;
import backend.dev.PLA.entities.quiz.QuizAttempt;
import backend.dev.PLA.entities.quiz.Skill;
import backend.dev.PLA.entities.quiz.Topic;
import backend.dev.PLA.enums.GradingStatus;
import backend.dev.PLA.services.ai.grading.EssayGradingRules;
import backend.dev.PLA.services.quiz.TopicProgressService;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import tools.jackson.databind.json.JsonMapper;

public class AttemptMapper {
    // Chỉ đọc JSON nhận xét do chính server ghi
    private static final JsonMapper JSON = new JsonMapper();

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
     * Gán band và trạng thái chấm cho lượt có bài viết: còn bài PENDING → PENDING, có bài FAILED → FAILED, còn lại
     * GRADED kèm band trung bình. Lượt không có bài viết thì giữ null.
     */
    public static void setEssayGrade(AttemptResponse response, List<EssayGrade> grades) {
        if (grades == null || grades.isEmpty()) {
            return;
        }
        GradingStatus status = GradingStatus.GRADED;
        BigDecimal sum = BigDecimal.ZERO;
        for (EssayGrade grade : grades) {
            if (grade.status() == GradingStatus.PENDING) {
                status = GradingStatus.PENDING;
            } else if (grade.status() == GradingStatus.FAILED && status != GradingStatus.PENDING) {
                status = GradingStatus.FAILED;
            }
            sum = grade.score() == null ? sum : sum.add(grade.score());
        }
        response.setGradingStatus(status);
        if (status == GradingStatus.GRADED) {
            response.setBandScore(EssayGradingRules.averageBand(sum, grades.size()));
        }
    }

    private static void setEssayGradeFromAnswers(AttemptResponse response, List<AttemptSubjectiveAnswer> essays) {
        setEssayGrade(
                response,
                essays.stream()
                        .filter(e -> Objects.equals(e.getId().getAttemptId(), response.getId()))
                        .map(e -> new EssayGrade(response.getId(), e.getScore(), e.getGradingStatus()))
                        .toList());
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
            QuizAttempt attempt,
            List<QuestionResponse> questions,
            List<AttemptObjectiveAnswer> answers,
            List<AttemptSubjectiveAnswer> subjectiveAnswers) {
        Map<Long, AttemptAnswerResponse> answerByQuestion = answersByQuestion(attempt, answers, subjectiveAnswers);
        AttemptResponse response = toAttemptResponse(attempt);
        setEssayGradeFromAnswers(response, subjectiveAnswers);
        response.setQuestions(pairWithAnswers(questions, answerByQuestion));
        return response;
    }

    /**
     * Response chi tiết một lượt: câu hỏi lồng trong passage (passage và câu hỏi đã sắp theo position, kèm options),
     * mỗi câu ghép với câu trả lời của lượt làm theo questionId. Câu không có câu trả lời thì answer = null.
     */
    public static AttemptResponse toAttemptDetailResponse(
            QuizAttempt attempt,
            List<PassageResponse> passages,
            List<AttemptObjectiveAnswer> answers,
            List<AttemptSubjectiveAnswer> subjectiveAnswers) {
        Map<Long, AttemptAnswerResponse> answerByQuestion = answersByQuestion(attempt, answers, subjectiveAnswers);
        AttemptResponse response = toAttemptResponse(attempt);
        setEssayGradeFromAnswers(response, subjectiveAnswers);
        response.setPassages(passages.stream()
                .map(passage -> {
                    List<QuestionResponse> questions =
                            passage.getQuestions() == null ? List.of() : passage.getQuestions();
                    return AttemptPassageResponse.builder()
                            .id(passage.getId())
                            .position(passage.getPosition())
                            .content(passage.getContent())
                            .audioUrl(passage.getAudioUrl())
                            .questionCount(passage.getQuestionCount())
                            .questions(pairWithAnswers(questions, answerByQuestion))
                            .build();
                })
                .toList());
        return response;
    }

    // Mỗi câu hỏi chỉ nằm ở một trong hai bảng câu trả lời, tuỳ loại câu
    private static Map<Long, AttemptAnswerResponse> answersByQuestion(
            QuizAttempt attempt,
            List<AttemptObjectiveAnswer> answers,
            List<AttemptSubjectiveAnswer> subjectiveAnswers) {
        Map<Long, AttemptAnswerResponse> answerByQuestion = new HashMap<>();
        for (AttemptObjectiveAnswer answer : answers) {
            if (!Objects.equals(answer.getId().getAttemptId(), attempt.getId())) {
                continue;
            }
            answerByQuestion.put(answer.getId().getQuestionId(), toAttemptAnswerResponse(answer));
        }
        for (AttemptSubjectiveAnswer answer : subjectiveAnswers) {
            if (!Objects.equals(answer.getId().getAttemptId(), attempt.getId())) {
                continue;
            }
            answerByQuestion.put(answer.getId().getQuestionId(), toAttemptAnswerResponse(answer));
        }
        return answerByQuestion;
    }

    private static List<AttemptQuestionResponse> pairWithAnswers(
            List<QuestionResponse> questions, Map<Long, AttemptAnswerResponse> answerByQuestion) {
        return questions.stream()
                .map(question -> new AttemptQuestionResponse(question, answerByQuestion.get(question.getId())))
                .toList();
    }

    public static AttemptAnswerResponse toAttemptAnswerResponse(AttemptSubjectiveAnswer answer) {
        return AttemptAnswerResponse.builder()
                .attemptId(answer.getId().getAttemptId())
                .questionId(answer.getId().getQuestionId())
                .answerText(answer.getAnswerText())
                .gradingStatus(answer.getGradingStatus())
                .score(answer.getScore())
                .feedback(
                        answer.getFeedback() == null ? null : JSON.readValue(answer.getFeedback(), EssayFeedback.class))
                .build();
    }

    public static AttemptAnswerResponse toAttemptAnswerResponse(AttemptObjectiveAnswer answer) {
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
