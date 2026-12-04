-- V8: mỗi số điện thoại chỉ thuộc về một tài khoản (giống email).
-- Trước đây phone_number không có UNIQUE nên 2 tài khoản có thể dùng chung số; service ném PHONE_EXISTED khi trùng,
-- ràng buộc này chặn nốt trường hợp 2 request đăng ký / cập nhật cùng lúc. NULL không bị coi là trùng.
-- Nếu DB đã có số trùng, migration sẽ lỗi; tìm các số trùng để xử lý thủ công trước khi chạy lại:
--   SELECT phone_number, COUNT(*) FROM users WHERE phone_number IS NOT NULL GROUP BY phone_number HAVING COUNT(*) > 1;

ALTER TABLE users
    ADD CONSTRAINT uq_users_phone_number UNIQUE (phone_number);
