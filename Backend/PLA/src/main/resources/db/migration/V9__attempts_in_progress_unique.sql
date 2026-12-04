-- V9: mỗi user chỉ có tối đa một lượt đang làm (submitted_at IS NULL) cho mỗi quiz.
-- Service đã trả lại lượt dở dang khi bấm "bắt đầu" lần nữa; index này chặn nốt trường hợp 2 request bắt đầu cùng lúc.
-- Lượt đã nộp không bị giới hạn. Nếu DB đã có lượt dở dang trùng, migration sẽ lỗi; tìm các cặp trùng để xử lý trước:
--   SELECT quiz_id, user_id, COUNT(*) FROM quiz_attempts WHERE submitted_at IS NULL GROUP BY quiz_id, user_id HAVING COUNT(*) > 1;

CREATE UNIQUE INDEX uq_attempts_in_progress
    ON quiz_attempts (quiz_id, user_id)
    WHERE submitted_at IS NULL;
