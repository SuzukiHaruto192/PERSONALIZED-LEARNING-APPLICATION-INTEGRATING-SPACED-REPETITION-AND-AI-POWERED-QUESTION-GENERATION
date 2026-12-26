package backend.dev.PLA.dto.ai;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonPropertyDescription;
import java.math.BigDecimal;
import java.util.List;
import lombok.*;
import lombok.experimental.FieldDefaults;

/**
 * Nhận xét bài viết: LLM trả về, lưu nguyên dạng JSON vào attempt_subjective_answers.feedback và trả cho client. Band
 * tổng không nằm ở đây vì do code tính từ 4 tiêu chí (EssayGradingRules.overallBand).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
@JsonIgnoreProperties(ignoreUnknown = true)
public class EssayFeedback {
    @JsonPropertyDescription("Task Response / Task Achievement")
    Criterion taskResponse;

    @JsonPropertyDescription("Coherence and Cohesion")
    Criterion coherenceCohesion;

    @JsonPropertyDescription("Lexical Resource")
    Criterion lexicalResource;

    @JsonPropertyDescription("Grammatical Range and Accuracy")
    Criterion grammaticalRange;

    @JsonPropertyDescription("Nhận xét chung bằng tiếng Việt, 2-4 câu")
    String overallComment;

    @JsonPropertyDescription("1-3 điểm mạnh, tiếng Việt; bài không có gì đáng khen thì []")
    List<String> strengths;

    @JsonPropertyDescription("2-4 việc cụ thể cần làm để tăng band, tiếng Việt")
    List<String> improvements;

    @JsonPropertyDescription("Tối đa 8 lỗi đáng sửa nhất trong bài; không có lỗi thì []")
    List<Correction> corrections;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @FieldDefaults(level = AccessLevel.PRIVATE)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Criterion {
        @JsonPropertyDescription("Band nguyên từ 0 đến 9")
        BigDecimal band;

        @JsonPropertyDescription("Vì sao được band này, tiếng Việt, dẫn chứng từ bài viết")
        String comment;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @FieldDefaults(level = AccessLevel.PRIVATE)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Correction {
        @JsonPropertyDescription("Đoạn sai, chép NGUYÊN VĂN từ bài viết")
        String original;

        @JsonPropertyDescription("Đoạn đã sửa, tiếng Anh")
        String corrected;

        @JsonPropertyDescription("Giải thích ngắn bằng tiếng Việt")
        String explanation;
    }
}
