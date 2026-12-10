-- V15: flashcard có phiên âm và nghĩa của câu ví dụ; phiên học giới hạn số thẻ mới mỗi ngày.
-- 1. phonetic: phiên âm IPA (Unicode, vd /ˈæp.əl/), không bắt buộc.
-- 2. example_meaning: nghĩa tiếng Việt của câu ví dụ, không bắt buộc.
-- 3. first_review: ngày ôn lần đầu của cặp (deck, thẻ) ở trạng thái NEW; dùng để đếm số thẻ mới
--    đã học hôm nay (giới hạn app.flashcard.new-cards-per-day). Học lại từ đầu (reset) đưa về NULL.

ALTER TABLE flashcard
    ADD COLUMN phonetic        VARCHAR(100),
    ADD COLUMN example_meaning TEXT;

ALTER TABLE flashcard_detail
    ADD COLUMN first_review DATE;

-- Phiên học lấy thẻ mới theo thứ tự thêm vào deck
CREATE INDEX idx_fc_detail_new ON flashcard_detail (deck_id, added_at) WHERE fsrs_state = 'NEW';
