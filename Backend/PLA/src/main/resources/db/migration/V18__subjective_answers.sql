-- V18: thêm phần lưu bài làm chấm theo band (Writing, sau này Speaking).
-- 1. questions.type: thêm ESSAY (câu tự luận, không có đáp án cố định).
-- 2. attempt_answers đổi tên thành attempt_objective_answers: câu có đáp án cố định, code tự so.
-- 3. attempt_subjective_answers: câu không có đáp án cố định, chấm theo band kèm nhận xét.

-- ===================== QUESTIONS =====================
ALTER TABLE questions DROP CONSTRAINT questions_type_check;
ALTER TABLE questions
    ADD CONSTRAINT questions_type_check CHECK (type IN ('SINGLE_CHOICE', 'FILL_BLANK', 'ESSAY'));

-- ===================== CÂU CÓ ĐÁP ÁN CỐ ĐỊNH =====================
ALTER TABLE attempt_answers RENAME TO attempt_objective_answers;

-- ===================== CÂU CHẤM THEO BAND =====================
CREATE TABLE attempt_subjective_answers (
                                            attempt_id     BIGINT      NOT NULL REFERENCES quiz_attempts (id) ON DELETE CASCADE,
                                            question_id    BIGINT      NOT NULL REFERENCES questions (id) ON DELETE CASCADE,
                                            answer_text    TEXT,                    -- Writing: bài viết; Speaking: transcript
                                            audio_url      VARCHAR(500),            -- chỉ dùng cho Speaking
                                            score          NUMERIC(3, 1),           -- band 0 - 9, NULL khi chưa chấm
                                            feedback       JSONB,                   -- điểm từng tiêu chí + nhận xét
                                            grading_status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
                                            graded_at      TIMESTAMPTZ,
                                            PRIMARY KEY (attempt_id, question_id),
                                            CONSTRAINT chk_subjective_content CHECK (answer_text IS NOT NULL OR audio_url IS NOT NULL),
                                            CONSTRAINT chk_subjective_score CHECK (score BETWEEN 0 AND 9),
                                            CONSTRAINT chk_subjective_status CHECK (grading_status IN ('PENDING', 'GRADED', 'FAILED'))
);

--dữ liệu danh mục cho skill WRITING: dạng bài, nhóm chủ đề nghị luận và liên kết skill_topics.
-- Idempotent: chạy an toàn trên DB đã có sẵn một phần dữ liệu.

-- ===================== SKILL =====================
INSERT INTO skills (code, name)
VALUES ('WRITING', 'Writing')
    ON CONFLICT (code) DO NOTHING;

-- ===================== DẠNG BÀI =====================
INSERT INTO quiz_formats (skill_id, code, name, sort_order)
SELECT s.id, f.code, f.name, f.sort_order
FROM (VALUES ('PARAGRAPH', 'Đoạn văn ngắn', 1),
             ('EMAIL', 'Email / Thư', 2),
             ('OPINION_ESSAY', 'Bài luận nêu ý kiến', 3),
             ('DISCUSSION_ESSAY', 'Bài luận thảo luận hai quan điểm', 4),
             ('ADVANTAGE_DISADVANTAGE', 'Bài luận ưu điểm và nhược điểm', 5),
             ('PROBLEM_SOLUTION', 'Bài luận vấn đề và giải pháp', 6)) AS f(code, name, sort_order)
         JOIN skills s ON s.code = 'WRITING'
    ON CONFLICT (skill_id, code) DO NOTHING;

-- ===================== CHỦ ĐỀ NGHỊ LUẬN (MỚI) =====================
INSERT INTO topic_groups (type, name, sort_order)
SELECT 'SITUATION', 'Chủ đề nghị luận', 8
    WHERE NOT EXISTS (SELECT 1 FROM topic_groups WHERE type = 'SITUATION' AND name = 'Chủ đề nghị luận');

INSERT INTO topics (group_id, slug, name_vi, name_en, keywords, cefr_level, description, sort_order)
SELECT g.id, t.slug, t.name_vi, t.name_en, t.keywords, t.cefr_level, t.description, t.sort_order
FROM (VALUES
          ('education-system', 'Giáo dục', 'Education System',
           'curriculum, compulsory, tuition fees, academic performance, online learning, discipline', 'B2',
           'Phương pháp dạy học, học phí, thi cử và vai trò của nhà trường.', 1),
          ('work-life-balance', 'Cân bằng công việc và cuộc sống', 'Work-Life Balance',
           'working hours, remote work, job satisfaction, productivity, flexible, career', 'B1',
           'Giờ làm việc, làm việc từ xa và sự hài lòng trong công việc.', 2),
          ('advertising-consumerism', 'Quảng cáo và tiêu dùng', 'Advertising and Consumerism',
           'advertisement, consumer, brand, persuade, overconsumption, target audience', 'B2',
           'Ảnh hưởng của quảng cáo và thói quen mua sắm.', 3),
          ('globalization', 'Toàn cầu hóa', 'Globalization',
           'international trade, multinational, cultural identity, migration, interconnected', 'B2',
           'Tác động của toàn cầu hóa đến kinh tế, văn hóa và ngôn ngữ.', 4),
          ('government-spending', 'Chi tiêu của chính phủ', 'Government Spending',
           'taxpayer, public services, infrastructure, funding, allocate, priority', 'B2',
           'Nhà nước nên ưu tiên ngân sách cho lĩnh vực nào.', 5),
          ('crime-punishment', 'Tội phạm và hình phạt', 'Crime and Punishment',
           'offender, prison, deterrent, rehabilitation, law enforcement, community service', 'B2',
           'Nguyên nhân phạm tội, hình phạt và cách phòng ngừa.', 6),
          ('gender-equality', 'Bình đẳng giới', 'Gender Equality',
           'equal opportunity, stereotype, gender roles, discrimination, workforce, parenting', 'B2',
           'Vai trò giới trong gia đình, giáo dục và công việc.', 7),
          ('ageing-population', 'Già hóa dân số', 'Ageing Population',
           'life expectancy, elderly, pension, birth rate, healthcare, retirement', 'B2',
           'Nguyên nhân, hệ quả của già hóa dân số và cách ứng phó.', 8)
     ) AS t(slug, name_vi, name_en, keywords, cefr_level, description, sort_order)
         CROSS JOIN (SELECT MIN(id) AS id FROM topic_groups WHERE type = 'SITUATION' AND name = 'Chủ đề nghị luận') g
    ON CONFLICT (slug) DO NOTHING;

-- ===================== GẮN CHỦ ĐỀ VÀO WRITING =====================
-- Dùng lại các chủ đề tình huống đã có, trừ những chủ đề chỉ hợp với nghe / nói
INSERT INTO skill_topics (skill_id, topic_id)
SELECT s.id, tp.id
FROM topics tp
         JOIN topic_groups tg ON tg.id = tp.group_id AND tg.type = 'SITUATION'
         JOIN skills s ON s.code = 'WRITING'
WHERE tp.slug NOT IN ('asking-directions', 'travel-announcements', 'phone-calls-messages',
                      'airport-flights', 'restaurant-ordering')
    ON CONFLICT (skill_id, topic_id) DO NOTHING;