-- V17: hạn đạt mục tiêu, ngày học và điểm hiện tại lấy từ kết quả làm bài thật.
-- 1. target_date: hạn đạt điểm mục tiêu, NULL = không đặt hạn. target_set_at: ngày đặt / sửa mục tiêu gần nhất,
--    NULL với mục tiêu đặt trước bản này (không biết ngày).
-- 2. user_study_days: mỗi ngày user có nộp bài hoặc ôn flashcard là 1 dòng. Cần bảng riêng vì flashcard_detail chỉ giữ
--    lần ôn gần nhất. Ngày có việc hoàn thành trong lịch học không lưu ở đây, đọc thẳng từ study_task_days.
-- 3. current_score: từ nay server tự cập nhật khi nộp bài (trung bình 10 bài gần nhất, thang 10).
-- Đổi giờ sang ngày theo giờ Việt Nam, giống giá trị mặc định của app.timezone.

ALTER TABLE users
    ADD COLUMN target_date   DATE,
    ADD COLUMN target_set_at DATE;

CREATE TABLE user_study_days (
    user_id    BIGINT NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    study_date DATE   NOT NULL,
    PRIMARY KEY (user_id, study_date)
);

-- Dữ liệu đã có: ngày nộp bài, ngày ôn lần đầu và lần gần nhất của từng thẻ
INSERT INTO user_study_days (user_id, study_date)
SELECT user_id, (submitted_at AT TIME ZONE 'Asia/Ho_Chi_Minh')::date
FROM quiz_attempts
WHERE submitted_at IS NOT NULL
UNION
SELECT d.user_id, f.first_review
FROM flashcard_detail f JOIN flashcard_decks d ON d.id = f.deck_id
WHERE f.first_review IS NOT NULL
UNION
SELECT d.user_id, f.last_review
FROM flashcard_detail f JOIN flashcard_decks d ON d.id = f.deck_id
WHERE f.last_review IS NOT NULL;

-- Tính điểm hiện tại cho user đã có bài nộp; user chưa làm bài nào giữ nguyên
UPDATE users u
SET current_score = recent.score
FROM (
    SELECT user_id, ROUND(AVG(correct_count * 10.0 / total_questions), 2) AS score
    FROM (
        SELECT user_id, correct_count, total_questions,
               ROW_NUMBER() OVER (PARTITION BY user_id ORDER BY submitted_at DESC, id DESC) AS rn
        FROM quiz_attempts
        WHERE submitted_at IS NOT NULL AND correct_count IS NOT NULL AND total_questions > 0
    ) ranked
    WHERE rn <= 10
    GROUP BY user_id
) recent
WHERE recent.user_id = u.id;
