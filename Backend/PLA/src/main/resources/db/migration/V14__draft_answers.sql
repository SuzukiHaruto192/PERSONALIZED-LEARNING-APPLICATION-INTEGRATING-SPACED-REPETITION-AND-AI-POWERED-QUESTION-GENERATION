-- Lưu tạm đáp án người dùng đang làm dở (chưa nộp) để khôi phục khi quay lại.
-- Dạng JSON: [{ "questionId": 15, "optionId": 31, "answerText": null }, ...]; NULL = chưa có nháp.
-- Bị xoá (set NULL) khi nộp bài.
ALTER TABLE quiz_attempts
    ADD COLUMN draft_answers JSONB;
