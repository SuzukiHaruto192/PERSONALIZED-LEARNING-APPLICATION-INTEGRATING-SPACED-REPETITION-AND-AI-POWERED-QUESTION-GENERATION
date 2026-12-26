package backend.dev.PLA.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import backend.dev.PLA.dto.ai.GeneratedQuiz;
import backend.dev.PLA.enums.QuestionType;
import backend.dev.PLA.exceptions.AiOutputInvalidException;
import backend.dev.PLA.services.ai.AiQuizRules;
import backend.dev.PLA.services.ai.generation.QuizOutputValidator;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.ai.converter.BeanOutputConverter;

class QuizOutputValidatorTest {
    private static final int QUESTION_COUNT = 20;

    QuizOutputValidator validator = new QuizOutputValidator(new BeanOutputConverter<>(GeneratedQuiz.class));

    /** Giải thích đủ dài (≥ EXPLANATION_MIN_LENGTH) dùng chung cho các câu hợp lệ. */
    private static final String EXPLANATION =
            "Chủ ngữ số ít ngôi thứ ba nên động từ thêm s; dạng nguyên mẫu và dạng V-ing đều sai vì không hợp thì hiện tại đơn.";

    private static final String SINGLE_OK = """
            {"type":"SINGLE_CHOICE","content":"He ___ to school.","explanation":"Chủ ngữ số ít ngôi thứ ba nên động từ thêm s; dạng nguyên mẫu và dạng V-ing đều sai vì không hợp thì hiện tại đơn.","options":[
              {"content":"go","isCorrect":false},{"content":"goes","isCorrect":true},
              {"content":"going","isCorrect":false}]}""";
    private static final String FILL_OK = """
            {"type":"FILL_BLANK","content":"She ___ tea.","correctText":"likes","explanation":"Chủ ngữ số ít ngôi thứ ba nên động từ thêm s; dạng nguyên mẫu và dạng V-ing đều sai vì không hợp thì hiện tại đơn.",
             "options":[]}""";

    private static String passage(List<String> questions) {
        return "{\"content\":\"Tom gets up at 6.\",\"questions\":[" + String.join(",", questions) + "]}";
    }

    /** Quiz gồm các passage cho trước. */
    private static String quiz(String... passages) {
        return "{\"passages\":[" + String.join(",", passages) + "]}";
    }

    /** n câu cùng mẫu, đánh số sau ___ để nội dung không trùng nhau. */
    private static List<String> repeat(String q, int n) {
        return IntStream.range(0, n)
                .mapToObj(i -> q.replaceFirst("___", "___ (" + i + ")"))
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private List<String> errorsOf(String json) {
        try {
            validator.validate(json, QUESTION_COUNT, false);
        } catch (AiOutputInvalidException e) {
            return e.getErrors();
        }
        throw new AssertionError("Phải ném AiOutputInvalidException");
    }

    @Test
    void validQuiz_returnsParsedObject() {
        GeneratedQuiz quiz =
                validator.validate(quiz(passage(repeat(SINGLE_OK, QUESTION_COUNT))), QUESTION_COUNT, false);
        assertThat(quiz.getPassages().get(0).getQuestions()).hasSize(QUESTION_COUNT);
        assertThat(quiz.getPassages().get(0).getQuestions().get(0).getOptions()).hasSize(3);
    }

    @Test
    void questionCountFollowsRequestedCount() {
        assertThat(validator
                        .validate(quiz(passage(repeat(SINGLE_OK, 40))), 40, false)
                        .getPassages()
                        .get(0)
                        .getQuestions())
                .hasSize(40);
        assertThatThrownBy(() -> validator.validate(quiz(passage(repeat(SINGLE_OK, 20))), 40, false))
                .isInstanceOf(AiOutputInvalidException.class);
    }

    @Test
    void questionCountSummedAcrossPassages() {
        GeneratedQuiz quiz = validator.validate(
                quiz(passage(repeat(SINGLE_OK, QUESTION_COUNT - 1)), passage(repeat(FILL_OK, 1))),
                QUESTION_COUNT,
                false);
        assertThat(quiz.getPassages()).hasSize(2);
    }

    @Test
    void notJson_throwsWithParseError() {
        assertThatThrownBy(() -> validator.validate("hello", QUESTION_COUNT, false))
                .isInstanceOf(AiOutputInvalidException.class)
                .hasMessageContaining("Không parse được JSON");
    }

    @Test
    void blankContent_throws() {
        assertThat(errorsOf("  ")).anyMatch(e -> e.contains("rỗng"));
    }

    @Test
    void noPassage_throws() {
        assertThat(errorsOf(quiz())).anyMatch(e -> e.contains("passages phải có ít nhất 1 đoạn văn"));
    }

    @Test
    void passageWithoutQuestions_throws() {
        assertThat(errorsOf(quiz(passage(repeat(FILL_OK, QUESTION_COUNT)), passage(List.of()))))
                .containsExactly("passages[1] phải có ít nhất 1 câu hỏi.");
    }

    @Test
    void wrongQuestionCount_throws() {
        assertThat(errorsOf(quiz(passage(repeat(FILL_OK, 5)))))
                .containsExactly("Tổng số câu hỏi là 5, yêu cầu đúng " + QUESTION_COUNT + ".");
    }

    @Test
    void singleChoiceWithTwoCorrectAnswers_throws() {
        String bad = """
                {"type":"SINGLE_CHOICE","content":"Q","explanation":"Chủ ngữ số ít ngôi thứ ba nên động từ thêm s; dạng nguyên mẫu và dạng V-ing đều sai vì không hợp thì hiện tại đơn.","options":[
                  {"content":"a","isCorrect":true},{"content":"b","isCorrect":true},
                  {"content":"c","isCorrect":false}]}""";
        List<String> questions = repeat(FILL_OK, QUESTION_COUNT - 1);
        questions.add(bad);
        assertThat(errorsOf(quiz(passage(questions))))
                .containsExactly("passages[0].questions[" + (QUESTION_COUNT - 1)
                        + "]: phải có đúng 1 đáp án isCorrect=true, đang có 2.");
    }

    @Test
    void essay_isRejectedEvenWithValidOptions() {
        List<String> questions = repeat(FILL_OK, QUESTION_COUNT - 1);
        questions.add(SINGLE_OK.replace("SINGLE_CHOICE", "ESSAY"));
        assertThat(errorsOf(quiz(passage(questions))))
                .containsExactly("passages[0].questions[" + (QUESTION_COUNT - 1)
                        + "].type phải là SINGLE_CHOICE hoặc FILL_BLANK.");
    }

    private static final String ESSAY_OK =
            "{\"type\":\"ESSAY\",\"content\":\"To what extent do you agree or disagree?\",\"explanation\":\""
                    + EXPLANATION + "\",\"options\":[]}";

    @Test
    void writing_acceptsEssay() {
        GeneratedQuiz quiz = validator.validate(quiz(passage(List.of(ESSAY_OK))), 1, true);
        assertThat(quiz.getPassages().get(0).getQuestions().get(0).getType()).isEqualTo(QuestionType.ESSAY);
    }

    @Test
    void writing_rejectsOtherTypes_andEssayWithAnswers() {
        String withAnswers = ESSAY_OK.replace(
                "\"options\":[]", "\"correctText\":\"x\",\"options\":[{\"content\":\"a\",\"isCorrect\":true}]");
        assertThatThrownBy(() -> validator.validate(quiz(passage(List.of(FILL_OK, withAnswers))), 2, true))
                .isInstanceOfSatisfying(
                        AiOutputInvalidException.class,
                        e -> assertThat(e.getErrors())
                                .containsExactly(
                                        "passages[0].questions[0].type phải là ESSAY.",
                                        "passages[0].questions[1]: ESSAY phải để correctText=null.",
                                        "passages[0].questions[1]: ESSAY phải có options=[]."));
    }

    @Test
    void singleChoiceTooFewOptionsAndDuplicate_throws() {
        String bad = """
                {"type":"SINGLE_CHOICE","content":"Q","options":[
                  {"content":"Go","isCorrect":true},{"content":"go ","isCorrect":false}]}""";
        List<String> questions = repeat(SINGLE_OK, QUESTION_COUNT - 1);
        questions.add(bad);
        assertThat(errorsOf(quiz(passage(questions))))
                .anyMatch(e -> e.contains("phải có 3-4 đáp án"))
                .anyMatch(e -> e.contains("trùng nội dung"));
    }

    @Test
    void fillBlankWithoutCorrectText_throws() {
        List<String> questions = repeat(FILL_OK, QUESTION_COUNT - 1);
        questions.add("{\"type\":\"FILL_BLANK\",\"content\":\"Q ___\",\"explanation\":\"" + EXPLANATION
                + "\",\"options\":[]}");
        assertThat(errorsOf(quiz(passage(questions))))
                .containsExactly(
                        "passages[0].questions[" + (QUESTION_COUNT - 1) + "]: FILL_BLANK phải có correctText.");
    }

    @Test
    void fillBlankWithoutBlankMarker_throws() {
        List<String> questions = repeat(FILL_OK, QUESTION_COUNT - 1);
        questions.add("{\"type\":\"FILL_BLANK\",\"content\":\"She likes tea.\",\"correctText\":\"likes\","
                + "\"explanation\":\"" + EXPLANATION + "\",\"options\":[]}");
        assertThat(errorsOf(quiz(passage(questions))))
                .containsExactly("passages[0].questions[" + (QUESTION_COUNT - 1)
                        + "]: FILL_BLANK phải đánh dấu chỗ trống bằng ___ trong content.");
    }

    @Test
    void duplicateQuestionInSamePassage_throws() {
        List<String> questions = repeat(FILL_OK, QUESTION_COUNT - 1);
        // trùng câu đầu, chỉ khác hoa thường và khoảng trắng (cả tab / xuống dòng)
        questions.add("{\"type\":\"FILL_BLANK\",\"content\":\"  she ___\\t(0) \\n  TEA. \",\"correctText\":\"likes\","
                + "\"explanation\":\"" + EXPLANATION + "\",\"options\":[]}");
        assertThat(errorsOf(quiz(passage(questions))))
                .containsExactly("passages[0].questions[" + (QUESTION_COUNT - 1)
                        + "] trùng nội dung với passages[0].questions[0].");
    }

    @Test
    void duplicateQuestionAcrossPassages_throws() {
        // passage 2 lặp lại câu đầu của passage 1
        assertThat(errorsOf(quiz(passage(repeat(SINGLE_OK, QUESTION_COUNT - 1)), passage(repeat(SINGLE_OK, 1)))))
                .containsExactly("passages[1].questions[0] trùng nội dung với passages[0].questions[0].");
    }

    @Test
    void missingOrTooShortExplanation_throws() {
        List<String> questions = repeat(FILL_OK, QUESTION_COUNT - 2);
        // thiếu explanation
        questions.add("{\"type\":\"FILL_BLANK\",\"content\":\"A ___\",\"correctText\":\"x\",\"options\":[]}");
        // câu cụt, chỉ nêu đáp án (khoảng trắng hai đầu không được tính)
        questions.add("{\"type\":\"FILL_BLANK\",\"content\":\"B ___\",\"correctText\":\"x\","
                + "\"explanation\":\"   Đáp án đúng là goes.   \",\"options\":[]}");
        String suffix = ".explanation thiếu hoặc quá ngắn (tối thiểu " + AiQuizRules.EXPLANATION_MIN_LENGTH
                + " ký tự): phải giải thích vì sao đáp án đúng, vì sao từng đáp án sai và quy tắc ngữ pháp / từ vựng"
                + " liên quan.";
        assertThat(errorsOf(quiz(passage(questions))))
                .containsExactly(
                        "passages[0].questions[" + (QUESTION_COUNT - 2) + "]" + suffix,
                        "passages[0].questions[" + (QUESTION_COUNT - 1) + "]" + suffix);
    }

    @Test
    void detailedExplanation_passes() {
        String detailed = "\"goes\" đúng vì chủ ngữ He là ngôi thứ ba số ít ở thì hiện tại đơn nên động từ thêm"
                + " -es; \"go\" sai vì là dạng nguyên mẫu; \"going\" sai vì thiếu trợ động từ be.";
        List<String> questions = repeat(SINGLE_OK, QUESTION_COUNT - 1);
        questions.add("{\"type\":\"SINGLE_CHOICE\",\"content\":\"She ___ to work.\",\"explanation\":"
                + new tools.jackson.databind.json.JsonMapper().writeValueAsString(detailed)
                + ",\"options\":[{\"content\":\"go\",\"isCorrect\":false},"
                + "{\"content\":\"goes\",\"isCorrect\":true},{\"content\":\"going\",\"isCorrect\":false}]}");

        GeneratedQuiz quiz = validator.validate(quiz(passage(questions)), QUESTION_COUNT, false);

        assertThat(quiz.getPassages()
                        .get(0)
                        .getQuestions()
                        .get(QUESTION_COUNT - 1)
                        .getExplanation())
                .isEqualTo(detailed);
    }
}
