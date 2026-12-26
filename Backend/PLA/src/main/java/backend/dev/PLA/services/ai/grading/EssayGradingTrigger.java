package backend.dev.PLA.services.ai.grading;

import backend.dev.PLA.dto.ai.EssaySubmittedEvent;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/** Giao bài viết cho worker SAU khi transaction nộp bài commit, nếu không worker (luồng khác) chưa thấy bài. */
@Slf4j
@Component
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class EssayGradingTrigger {
    EssayGradingWorker worker;
    EssayGradingService gradingService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onEssaySubmitted(EssaySubmittedEvent event) {
        for (Long questionId : event.questionIds()) {
            try {
                worker.grade(event.attemptId(), questionId);
            } catch (TaskRejectedException e) {
                // Bài đã nộp thành công, chỉ phần chấm chưa chạy được: để user bấm chấm lại
                log.warn("Pool AI đã đầy, chưa chấm được bài viết lượt {} câu {}", event.attemptId(), questionId);
                gradingService.markFailed(event.attemptId(), questionId);
            }
        }
    }
}
