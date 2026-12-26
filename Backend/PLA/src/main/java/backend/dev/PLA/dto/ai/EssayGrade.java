package backend.dev.PLA.dto.ai;

import backend.dev.PLA.enums.GradingStatus;
import java.math.BigDecimal;

/** Kết quả chấm rút gọn của một bài viết, dùng cho danh sách lượt làm (không nạp bài viết và nhận xét). */
public record EssayGrade(Long attemptId, BigDecimal score, GradingStatus status) {}
