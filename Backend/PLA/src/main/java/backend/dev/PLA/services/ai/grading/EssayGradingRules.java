package backend.dev.PLA.services.ai.grading;

import backend.dev.PLA.dto.ai.EssayFeedback;
import backend.dev.PLA.dto.ai.EssayFeedback.Criterion;
import backend.dev.PLA.services.ai.AiQuizRules;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Luật chấm bài viết không phụ thuộc LLM: đếm từ, tính band tổng, kiểm tra kết quả LLM trả về. */
public final class EssayGradingRules {
    public static final BigDecimal MAX_BAND = BigDecimal.valueOf(9);
    static final int MAX_CORRECTIONS = 8;

    private static final BigDecimal TWO = BigDecimal.valueOf(2);
    // Đếm theo khoảng trắng như IELTS: "don't" là một từ, dấu gạch đứng riêng không tính. Cùng luật với frontend.
    private static final Pattern WORD = Pattern.compile("\\S*[\\p{L}\\p{N}]\\S*");
    private static final Pattern MIN_WORDS =
            Pattern.compile("at\\s+least\\s+(\\d{1,4})\\s+words", Pattern.CASE_INSENSITIVE);

    private EssayGradingRules() {}

    public static int countWords(String text) {
        return text == null ? 0 : (int) WORD.matcher(text).results().count();
    }

    /** Số từ tối thiểu ghi trong chỉ dẫn, 0 nếu không ghi. */
    public static int minWords(String instruction) {
        Matcher m = MIN_WORDS.matcher(instruction == null ? "" : instruction);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    /** Band tổng = trung bình 4 tiêu chí, làm tròn tới 0.5 gần nhất, .25 và .75 làm tròn lên như IELTS. */
    public static BigDecimal overallBand(EssayFeedback f) {
        BigDecimal sum = BigDecimal.ZERO;
        for (Criterion c : criteria(f).values()) {
            sum = sum.add(c.getBand());
        }
        return averageBand(sum, 4);
    }

    /** sum / count, làm tròn tới 0.5 gần nhất (HALF_UP). */
    public static BigDecimal averageBand(BigDecimal sum, int count) {
        return sum.multiply(TWO)
                .divide(BigDecimal.valueOf(count), 0, RoundingMode.HALF_UP)
                .divide(TWO, 1, RoundingMode.UNNECESSARY);
    }

    /** Lỗi của kết quả LLM, gửi lại để LLM sửa; rỗng = hợp lệ. */
    static List<String> validate(EssayFeedback f) {
        List<String> errors = new ArrayList<>();
        if (f == null) {
            errors.add("JSON rỗng (null).");
            return errors;
        }
        criteria(f).forEach((name, c) -> {
            if (c == null || c.getBand() == null) {
                errors.add(name + ".band không được thiếu.");
                return;
            }
            BigDecimal band = c.getBand();
            boolean whole = band.stripTrailingZeros().scale() <= 0;
            if (!whole || band.signum() < 0 || band.compareTo(MAX_BAND) > 0) {
                errors.add(name + ".band phải là số nguyên từ 0 đến 9, đang là " + band.toPlainString() + ".");
            }
            if (AiQuizRules.isBlank(c.getComment())) errors.add(name + ".comment không được rỗng.");
        });
        if (AiQuizRules.isBlank(f.getOverallComment())) errors.add("overallComment không được rỗng.");
        return errors;
    }

    /**
     * Bỏ các mục rỗng và những lỗi mà original không có thật trong bài (LLM bịa hoặc diễn đạt lại): thà thiếu một lỗi
     * còn hơn chỉ cho người học câu họ không viết.
     */
    static void clean(EssayFeedback f, String essay) {
        f.setStrengths(nonBlank(f.getStrengths()));
        f.setImprovements(nonBlank(f.getImprovements()));
        String haystack = comparable(essay);
        f.setCorrections(AiQuizRules.nullToEmpty(f.getCorrections()).stream()
                .filter(c -> c != null
                        && !AiQuizRules.isBlank(c.getOriginal())
                        && !AiQuizRules.isBlank(c.getCorrected())
                        && !c.getOriginal().strip().equals(c.getCorrected().strip())
                        && haystack.contains(comparable(c.getOriginal())))
                .limit(MAX_CORRECTIONS)
                .toList());
    }

    private static Map<String, Criterion> criteria(EssayFeedback f) {
        Map<String, Criterion> map = new LinkedHashMap<>();
        map.put("taskResponse", f.getTaskResponse());
        map.put("coherenceCohesion", f.getCoherenceCohesion());
        map.put("lexicalResource", f.getLexicalResource());
        map.put("grammaticalRange", f.getGrammaticalRange());
        return map;
    }

    private static List<String> nonBlank(List<String> list) {
        return AiQuizRules.nullToEmpty(list).stream()
                .filter(s -> !AiQuizRules.isBlank(s))
                .toList();
    }

    // Dấu nháy cong và < > đã đổi khi đưa vào prompt không được làm hỏng phép so
    private static String comparable(String s) {
        return AiQuizRules.normalize(s.replace('’', '\'')
                .replace('‘', '\'')
                .replace('“', '"')
                .replace('”', '"')
                .replace('‹', '<')
                .replace('›', '>'));
    }
}
