package backend.dev.PLA.services.ai.generation;

import java.text.Normalizer;
import java.util.regex.Pattern;

/**
 * Lớp 1 chặn chủ đề tự nhập (QuizRequest.customTopic) vô nghĩa bằng heuristic, không gọi AI. Dùng chung cho validation
 * của QuizRequest và AIGenerativeService.validateRequest.
 */
public final class CustomTopicRules {
    private static final Pattern REPEATED_CHAR = Pattern.compile("(.)\\1{3,}");
    private static final Pattern URL = Pattern.compile("(?i)https?://|www\\.");
    // Tách thành các cụm chữ cái liên tiếp (bỏ số, dấu câu) để "CSS/HTML" không bị gộp thành một từ dài không nguyên âm
    private static final Pattern NON_LETTERS = Pattern.compile("[^\\p{L}]+");
    private static final Pattern VOWEL = Pattern.compile("[aeiouy]");
    private static final Pattern COMBINING_MARKS = Pattern.compile("\\p{M}+");
    private static final int MIN_LENGTH = 2;
    private static final int MAX_CONSONANT_RUN = 6;

    private CustomTopicRules() {}

    /**
     * Chuỗi (sau trim) bị coi là vô nghĩa khi: ngắn hơn 2 ký tự hoặc không có chữ cái nào; có ký tự lặp ≥ 4 lần liên
     * tiếp; chứa URL; chữ cái chiếm dưới 50% độ dài; hoặc có cụm chữ cái dài ≥ 6 mà không có nguyên âm (kể cả nguyên
     * âm tiếng Việt có dấu, vd "sdfghjkl").
     */
    public static boolean isGibberish(String raw) {
        if (raw == null) return true;
        String s = raw.trim();
        if (s.length() < MIN_LENGTH) return true;

        long letters = s.codePoints().filter(Character::isLetter).count();
        if (letters == 0) return true;
        if (REPEATED_CHAR.matcher(s).find()) return true;
        if (URL.matcher(s).find()) return true;
        if (letters * 2 < s.length()) return true;

        for (String word : NON_LETTERS.split(s)) {
            if (word.length() >= MAX_CONSONANT_RUN
                    && !VOWEL.matcher(stripAccents(word)).find()) {
                return true;
            }
        }
        return false;
    }

    /** Bỏ dấu (ạ → a, ư → u, ơ → o...) để nhận nguyên âm tiếng Việt; đ không phải nguyên âm nên giữ nguyên. */
    private static String stripAccents(String word) {
        String decomposed = Normalizer.normalize(word.toLowerCase(), Normalizer.Form.NFD);
        return COMBINING_MARKS.matcher(decomposed).replaceAll("");
    }
}
