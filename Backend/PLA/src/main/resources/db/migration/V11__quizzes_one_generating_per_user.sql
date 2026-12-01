-- V11: mỗi user chỉ có tối đa một quiz đang chờ AI sinh (status = 'GENERATING').
-- Service đã kiểm tra trước khi tạo quiz; index này chặn nốt trường hợp 2 request tạo quiz cùng lúc.
-- Quiz READY / FAILED và quiz hệ thống (created_by IS NULL) không bị giới hạn.

-- Dữ liệu cũ: nếu một user có nhiều quiz GENERATING, giữ quiz mới nhất, các quiz còn lại chuyển FAILED
UPDATE quizzes q
SET status = 'FAILED'
WHERE q.status = 'GENERATING'
  AND q.created_by IS NOT NULL
  AND EXISTS (SELECT 1
              FROM quizzes newer
              WHERE newer.created_by = q.created_by
                AND newer.status = 'GENERATING'
                AND newer.id > q.id);

CREATE UNIQUE INDEX uq_quizzes_one_generating
    ON quizzes (created_by)
    WHERE status = 'GENERATING';
