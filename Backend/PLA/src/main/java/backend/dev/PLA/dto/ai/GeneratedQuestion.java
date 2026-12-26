package backend.dev.PLA.dto.ai;

import static backend.dev.PLA.services.ai.AiQuizRules.CORRECT_TEXT_MAX_LENGTH;
import static backend.dev.PLA.services.ai.AiQuizRules.MAX_OPTIONS;
import static backend.dev.PLA.services.ai.AiQuizRules.MIN_OPTIONS;

import backend.dev.PLA.enums.QuestionType;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.util.List;
import lombok.*;
import lombok.experimental.FieldDefaults;

/** Một câu hỏi do LLM sinh. Giới hạn trong description lấy từ AiQuizRules để luôn khớp với validator. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@JsonIgnoreProperties(ignoreUnknown = true)
public class GeneratedQuestion {
    @JsonPropertyDescription("SINGLE_CHOICE hoặc FILL_BLANK; đề Writing dùng ESSAY")
    QuestionType type;

    @JsonPropertyDescription(
            "Nội dung câu hỏi bằng tiếng Anh. FILL_BLANK đánh dấu chỗ trống bằng ___; ESSAY là đề bài viết")
    String content;

    @JsonPropertyDescription("Chỉ dùng cho FILL_BLANK: đáp án đúng duy nhất, tối đa " + CORRECT_TEXT_MAX_LENGTH
            + " ký tự. SINGLE_CHOICE và ESSAY để null")
    String correctText;

    @JsonPropertyDescription("Giải thích chi tiết bằng tiếng Việt, bắt buộc có: (1) vì sao đáp án đúng là đúng;"
            + " (2) SINGLE_CHOICE: vì sao TỪNG đáp án nhiễu sai, nêu rõ từng đáp án; FILL_BLANK: các cách điền sai"
            + " thường gặp và vì sao sai; (3) quy tắc ngữ pháp hoặc nghĩa / cách dùng từ vựng liên quan, kèm ví dụ"
            + " ngắn nếu cần. Nhắc tới đáp án bằng nguyên nội dung của nó (vd: \"goes\" sai vì...), không dùng"
            + " A/B/C hay số thứ tự vì thứ tự đáp án bị xáo khi hiển thị. ESSAY: thay bằng phân tích đề, dàn ý gợi ý, từ"
            + " vựng nên dùng và lỗi thường gặp")
    String explanation;

    @JsonPropertyDescription("Chỉ dùng cho SINGLE_CHOICE: " + MIN_OPTIONS + "-" + MAX_OPTIONS
            + " đáp án, đúng 1 đáp án isCorrect=true. FILL_BLANK và ESSAY để []")
    List<GeneratedOption> options;
}
