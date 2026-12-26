package backend.dev.PLA.dto.ai;

import java.util.List;

/** Có bài viết cần chấm (vừa nộp hoặc yêu cầu chấm lại). Xử lý sau khi transaction commit: EssayGradingTrigger. */
public record EssaySubmittedEvent(Long attemptId, List<Long> questionIds) {}
