package backend.dev.PLA.services.ai;

import java.util.List;

/** Hằng số và helper dùng chung giữa prompt, validator và mapper của luồng sinh quiz bằng AI. */
public final class AiQuizRules {
    /** Khoảng số câu hỏi mỗi quiz người dùng được chọn (QuizRequest.questionCount). */
    public static final int MIN_QUESTION_COUNT = 20;

    public static final int MAX_QUESTION_COUNT = 40;
    /** Tổng số lần gọi LLM tối đa (lần đầu + các lần yêu cầu sửa). */
    public static final int MAX_ATTEMPTS = 3;

    public static final int TITLE_MAX_LENGTH = 200;
    public static final int CORRECT_TEXT_MAX_LENGTH = 255;
    public static final int MIN_OPTIONS = 3;
    public static final int MAX_OPTIONS = 4;
    public static final int USER_TEXT_MAX_LENGTH = 500;
    /**
     * Độ dài tối thiểu của explanation (sau strip). Đủ để chặn câu cụt kiểu "Đáp án đúng là goes." khi prompt bắt giải
     * thích đáp án đúng, từng đáp án sai và quy tắc liên quan.
     */
    public static final int EXPLANATION_MIN_LENGTH = 60;
    /** Ký hiệu chỗ trống bắt buộc trong content của câu FILL_BLANK. */
    public static final String BLANK_MARKER = "___";
    /** Số câu của đề Writing: mỗi đề một bài viết, không dùng QuizRequest.questionCount (20-40 câu). */
    public static final int ESSAY_QUESTION_COUNT = 1;

    private AiQuizRules() {}

    /** Reading / Listening bắt buộc có đoạn văn. So theo skill.code (cố định), không theo name (admin có thể sửa). */
    public static boolean needsPassage(String skillCode) {
        return "READING".equalsIgnoreCase(skillCode) || "LISTENING".equalsIgnoreCase(skillCode);
    }

    /** Listening cần audio cho từng đoạn văn (TTS). */
    public static boolean needsAudio(String skillCode) {
        return "LISTENING".equalsIgnoreCase(skillCode);
    }

    /** Writing: mọi câu là ESSAY, không có đáp án cố định. */
    public static boolean isEssay(String skillCode) {
        return "WRITING".equalsIgnoreCase(skillCode);
    }

    /** Số câu AI phải sinh: Writing cố định, kỹ năng khác theo người dùng chọn. */
    public static int questionCountFor(String skillCode, int requested) {
        return isEssay(skillCode) ? ESSAY_QUESTION_COUNT : requested;
    }

    /** Chuẩn hoá để so trùng: bỏ khoảng trắng thừa, không phân biệt hoa thường. */
    static String normalize(String s) {
        return s.trim().replaceAll("\\s+", " ").toLowerCase();
    }

    static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    static <T> List<T> nullToEmpty(List<T> list) {
        return list == null ? List.of() : list;
    }
}
