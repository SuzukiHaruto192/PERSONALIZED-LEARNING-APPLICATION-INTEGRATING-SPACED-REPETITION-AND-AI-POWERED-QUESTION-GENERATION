package backend.dev.PLA.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import backend.dev.PLA.dto.request.Quiz.QuizRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class QuizRequestValidationTest {
    private final Validator validator =
            Validation.buildDefaultValidatorFactory().getValidator();

    private QuizRequest.QuizRequestBuilder valid() {
        return QuizRequest.builder()
                .title("Daily routine")
                .skillId((short) 1)
                .topicId(12L)
                .questionCount(20)
                .difficulty((short) 3);
    }

    private Set<String> createMessages(QuizRequest request) {
        return validator.validate(request).stream()
                .map(ConstraintViolation::getMessage)
                .collect(Collectors.toSet());
    }

    @ParameterizedTest
    @ValueSource(ints = {20, 30, 40})
    void questionCountInRange_isValid(int count) {
        assertTrue(createMessages(valid().questionCount(count).build()).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 19, 41})
    void questionCountOutOfRange_isInvalid(int count) {
        assertEquals(
                Set.of("QUIZ_QUESTION_COUNT_OUT_OF_RANGE"),
                createMessages(valid().questionCount(count).build()));
    }

    @Test
    void missingQuestionCount_isInvalid() {
        assertEquals(
                Set.of("QUIZ_QUESTION_COUNT_BLANK"),
                createMessages(valid().questionCount(null).build()));
    }

    @ParameterizedTest
    @ValueSource(shorts = {1, 3, 5})
    void difficultyInRange_isValid(short difficulty) {
        assertTrue(createMessages(valid().difficulty(difficulty).build()).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(shorts = {0, 6, -1})
    void difficultyOutOfRange_isInvalid(short difficulty) {
        assertEquals(
                Set.of("QUIZ_DIFFICULTY_OUT_OF_RANGE"),
                createMessages(valid().difficulty(difficulty).build()));
    }

    @Test
    void missingDifficulty_isInvalid() {
        assertEquals(
                Set.of("QUIZ_DIFFICULTY_BLANK"),
                createMessages(valid().difficulty(null).build()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"aaaaa", "1234", "sdfghjkl", "http://x.com"})
    void gibberishCustomTopic_isInvalid(String customTopic) {
        assertEquals(
                Set.of("CUSTOM_TOPIC_INVALID"),
                createMessages(valid().topicId(null).customTopic(customTopic).build()));
    }

    @Test
    void customTopicOver200_reportsOnlySizeError() {
        assertEquals(
                Set.of("CUSTOM_TOPIC_SIZE"),
                createMessages(
                        valid().topicId(null).customTopic("a".repeat(201)).build()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"Du lịch Đà Lạt", "IELTS Writing Task 2"})
    void meaningfulCustomTopic_isValid(String customTopic) {
        assertTrue(createMessages(valid().topicId(null).customTopic(customTopic).build())
                .isEmpty());
    }
}
