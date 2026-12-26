package backend.dev.PLA.dto.ai;

/**
 * Dữ liệu chấm một bài viết, lấy ra khỏi entity trước khi gọi LLM (không giữ transaction trong lúc gọi mạng).
 *
 * @param formatName dạng bài (vd "Bài luận nêu ý kiến"), null nếu đề để AI tự chọn
 * @param instruction chỉ dẫn làm bài (passage.content), vd "Write at least 250 words."
 * @param prompt đề bài
 * @param essay bài viết của người học
 */
public record EssayGradingInput(String formatName, String instruction, String prompt, String essay) {}
