-- V19: thời điểm yêu cầu chấm bài viết (lúc nộp bài hoặc lúc bấm chấm lại).
-- Job dùng cột này để đánh FAILED bài kẹt ở PENDING (app tắt khi đang chấm); không dùng submitted_at vì bài được
-- chấm lại có thể đã nộp từ lâu. Bài PENDING có sẵn nhận giờ chạy migration, quá hạn sẽ thành FAILED để user chấm lại.
ALTER TABLE attempt_subjective_answers
    ADD COLUMN grading_requested_at TIMESTAMPTZ NOT NULL DEFAULT now();

CREATE INDEX idx_subjective_pending ON attempt_subjective_answers (grading_requested_at)
    WHERE grading_status = 'PENDING';
