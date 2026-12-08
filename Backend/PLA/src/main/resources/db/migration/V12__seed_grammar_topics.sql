-- V12: dữ liệu danh mục topic ngữ pháp (topic_groups.type = 'GRAMMAR') và gắn vào skill GRAMMAR qua skill_topics.
-- Idempotent: group trùng (type, name) và topic trùng slug được bỏ qua, nên chạy an toàn trên DB đã có sẵn dữ liệu.
-- name_en được ưu tiên đưa vào prompt sinh quiz; cefr_level là trình độ thường gặp của chủ điểm.

CREATE TEMP TABLE seed_grammar_groups (
    name       VARCHAR(100) NOT NULL,
    sort_order INTEGER      NOT NULL
) ON COMMIT DROP;

INSERT INTO seed_grammar_groups (name, sort_order)
VALUES ('Các thì', 1),
       ('Động từ khuyết thiếu', 2),
       ('Cấu trúc câu', 3),
       ('Từ loại', 4);

INSERT INTO topic_groups (type, name, sort_order)
SELECT 'GRAMMAR', g.name, g.sort_order
FROM seed_grammar_groups g
WHERE NOT EXISTS (SELECT 1 FROM topic_groups tg WHERE tg.type = 'GRAMMAR' AND tg.name = g.name);

CREATE TEMP TABLE seed_grammar_topics (
    group_name  VARCHAR(100) NOT NULL,
    slug        VARCHAR(100) NOT NULL,
    name_vi     VARCHAR(100) NOT NULL,
    name_en     VARCHAR(100) NOT NULL,
    keywords    VARCHAR(255) NOT NULL,
    cefr_level  VARCHAR(2)   NOT NULL,
    description TEXT         NOT NULL,
    sort_order  INTEGER      NOT NULL
) ON COMMIT DROP;

INSERT INTO seed_grammar_topics (group_name, slug, name_vi, name_en, keywords, cefr_level, description, sort_order)
VALUES
    -- ===== Các thì =====
    ('Các thì', 'present-simple', 'Hiện tại đơn', 'Present Simple',
     'habits, routines, facts, always, usually, every day, -s/-es', 'A1',
     'Diễn tả thói quen, sự thật hiển nhiên, lịch trình cố định.', 1),
    ('Các thì', 'present-continuous', 'Hiện tại tiếp diễn', 'Present Continuous',
     'am/is/are + V-ing, now, at the moment, temporary actions', 'A1',
     'Hành động đang xảy ra lúc nói hoặc tạm thời quanh thời điểm hiện tại, kế hoạch đã sắp xếp.', 2),
    ('Các thì', 'present-perfect', 'Hiện tại hoàn thành', 'Present Perfect',
     'have/has + V3, already, yet, ever, never, since, for, just', 'A2',
     'Hành động đã xảy ra nhưng còn liên quan tới hiện tại, kinh nghiệm, hành động kéo dài tới nay.', 3),
    ('Các thì', 'present-perfect-continuous', 'Hiện tại hoàn thành tiếp diễn', 'Present Perfect Continuous',
     'have/has been + V-ing, how long, since, for, all day', 'B1',
     'Nhấn mạnh quá trình của hành động bắt đầu trong quá khứ và còn tiếp diễn hoặc vừa kết thúc.', 4),
    ('Các thì', 'past-simple', 'Quá khứ đơn', 'Past Simple',
     'V2/-ed, irregular verbs, yesterday, ago, last week, did', 'A2',
     'Hành động đã xảy ra và kết thúc tại thời điểm xác định trong quá khứ.', 5),
    ('Các thì', 'past-continuous', 'Quá khứ tiếp diễn', 'Past Continuous',
     'was/were + V-ing, while, when, at that time', 'A2',
     'Hành động đang diễn ra tại một thời điểm trong quá khứ hoặc bị hành động khác xen vào.', 6),
    ('Các thì', 'past-perfect', 'Quá khứ hoàn thành', 'Past Perfect',
     'had + V3, before, after, by the time, already', 'B1',
     'Hành động xảy ra trước một hành động hoặc thời điểm khác trong quá khứ.', 7),
    ('Các thì', 'future-simple', 'Tương lai đơn', 'Future Simple (will)',
     'will + V, predictions, promises, offers, instant decisions', 'A2',
     'Dự đoán, quyết định tức thời, lời hứa, lời đề nghị về tương lai.', 8),
    ('Các thì', 'be-going-to', 'Tương lai gần', 'Be Going To',
     'am/is/are going to + V, plans, intentions, evidence', 'A2',
     'Dự định đã có từ trước hoặc dự đoán dựa trên dấu hiệu ở hiện tại.', 9),
    ('Các thì', 'future-continuous', 'Tương lai tiếp diễn', 'Future Continuous',
     'will be + V-ing, this time tomorrow, at 8 pm tomorrow', 'B1',
     'Hành động sẽ đang diễn ra tại một thời điểm xác định trong tương lai.', 10),
    ('Các thì', 'future-perfect', 'Tương lai hoàn thành', 'Future Perfect',
     'will have + V3, by the time, by next year', 'B2',
     'Hành động sẽ hoàn thành trước một thời điểm trong tương lai.', 11),

    -- ===== Động từ khuyết thiếu =====
    ('Động từ khuyết thiếu', 'modals-ability', 'Khả năng: can, could, be able to', 'Modals of Ability',
     'can, can''t, could, be able to', 'A1',
     'Diễn tả khả năng ở hiện tại, quá khứ và tương lai.', 1),
    ('Động từ khuyết thiếu', 'modals-obligation', 'Bắt buộc: must, have to', 'Modals of Obligation',
     'must, mustn''t, have to, don''t have to, need to', 'A2',
     'Sự bắt buộc, cấm đoán và không cần thiết.', 2),
    ('Động từ khuyết thiếu', 'modals-advice', 'Lời khuyên: should, ought to', 'Modals of Advice',
     'should, shouldn''t, ought to, had better', 'A2',
     'Đưa ra lời khuyên, gợi ý, điều nên hoặc không nên làm.', 3),
    ('Động từ khuyết thiếu', 'modals-possibility', 'Khả năng xảy ra: may, might, could', 'Modals of Possibility',
     'may, might, could, must (deduction), can''t (deduction)', 'B1',
     'Mức độ chắc chắn hoặc suy đoán về sự việc ở hiện tại và tương lai.', 4),
    ('Động từ khuyết thiếu', 'modals-perfect', 'Động từ khuyết thiếu hoàn thành', 'Perfect Modals',
     'should have, must have, might have, could have + V3', 'B2',
     'Suy đoán, tiếc nuối hoặc trách móc về sự việc trong quá khứ.', 5),

    -- ===== Cấu trúc câu =====
    ('Cấu trúc câu', 'passive-voice', 'Câu bị động', 'Passive Voice',
     'be + V3, by, is made, was built, has been done', 'B1',
     'Nhấn mạnh đối tượng chịu tác động của hành động, ở các thì thường gặp.', 1),
    ('Cấu trúc câu', 'conditional-zero-first', 'Câu điều kiện loại 0 và loại 1', 'Zero and First Conditional',
     'if + present, will, unless, real conditions', 'A2',
     'Điều kiện luôn đúng và điều kiện có thể xảy ra ở hiện tại hoặc tương lai.', 2),
    ('Cấu trúc câu', 'conditional-second', 'Câu điều kiện loại 2', 'Second Conditional',
     'if + past simple, would + V, if I were you, unreal present', 'B1',
     'Điều kiện không có thật hoặc khó xảy ra ở hiện tại và tương lai.', 3),
    ('Cấu trúc câu', 'conditional-third', 'Câu điều kiện loại 3', 'Third Conditional',
     'if + past perfect, would have + V3, unreal past', 'B2',
     'Điều kiện không có thật trong quá khứ và kết quả tưởng tượng của nó.', 4),
    ('Cấu trúc câu', 'mixed-conditionals', 'Câu điều kiện hỗn hợp', 'Mixed Conditionals',
     'if + past perfect, would + V now; if + past simple, would have + V3', 'C1',
     'Kết hợp điều kiện và kết quả ở hai mốc thời gian khác nhau.', 5),
    ('Cấu trúc câu', 'relative-clauses', 'Mệnh đề quan hệ', 'Relative Clauses',
     'who, which, that, whose, where, when, defining, non-defining', 'B1',
     'Bổ sung thông tin cho danh từ bằng đại từ và trạng từ quan hệ.', 6),
    ('Cấu trúc câu', 'reported-speech', 'Câu tường thuật', 'Reported Speech',
     'said that, told me, asked if, backshift, reporting verbs', 'B1',
     'Thuật lại lời nói, câu hỏi, mệnh lệnh với lùi thì và đổi đại từ.', 7),
    ('Cấu trúc câu', 'question-tags', 'Câu hỏi đuôi', 'Question Tags',
     'isn''t it, don''t you, aren''t I, won''t you, auxiliary verbs', 'B1',
     'Câu hỏi ngắn cuối câu để xác nhận thông tin.', 8),
    ('Cấu trúc câu', 'wish-clauses', 'Câu ước', 'Wish and If Only',
     'wish + past simple, wish + past perfect, wish + would, if only', 'B2',
     'Diễn tả mong ước trái với thực tế ở hiện tại, quá khứ hoặc phàn nàn.', 9),
    ('Cấu trúc câu', 'causative', 'Thể sai khiến', 'Causative (have/get something done)',
     'have something done, get something done, make, let', 'B2',
     'Nhờ hoặc khiến người khác làm việc gì cho mình.', 10),

    -- ===== Từ loại =====
    ('Từ loại', 'articles', 'Mạo từ a, an, the', 'Articles',
     'a, an, the, zero article', 'A1',
     'Cách dùng mạo từ bất định, xác định và trường hợp không dùng mạo từ.', 1),
    ('Từ loại', 'countable-uncountable-nouns', 'Danh từ đếm được và không đếm được', 'Countable and Uncountable Nouns',
     'plural nouns, uncountable nouns, a piece of, how many, how much', 'A1',
     'Phân biệt danh từ đếm được, không đếm được và cách dùng đi kèm.', 2),
    ('Từ loại', 'quantifiers', 'Lượng từ', 'Quantifiers',
     'some, any, much, many, a lot of, few, a few, little, a little', 'A2',
     'Từ chỉ số lượng đi với danh từ đếm được và không đếm được.', 3),
    ('Từ loại', 'pronouns-possessives', 'Đại từ và tính từ sở hữu', 'Pronouns and Possessives',
     'I/me/my/mine, reflexive pronouns, possessive ''s', 'A1',
     'Đại từ nhân xưng, tính từ sở hữu, đại từ sở hữu và đại từ phản thân.', 4),
    ('Từ loại', 'comparatives-superlatives', 'So sánh hơn và so sánh nhất', 'Comparatives and Superlatives',
     '-er, more, -est, the most, as ... as, than', 'A2',
     'So sánh bằng, so sánh hơn và so sánh nhất của tính từ, trạng từ.', 5),
    ('Từ loại', 'adverbs-of-frequency', 'Trạng từ chỉ tần suất', 'Adverbs of Frequency',
     'always, usually, often, sometimes, rarely, never', 'A1',
     'Trạng từ chỉ mức độ thường xuyên và vị trí của chúng trong câu.', 6),
    ('Từ loại', 'prepositions-of-time', 'Giới từ chỉ thời gian', 'Prepositions of Time',
     'in, on, at, during, for, since, until, by', 'A1',
     'Giới từ đi với giờ, ngày, tháng, năm và khoảng thời gian.', 7),
    ('Từ loại', 'prepositions-of-place', 'Giới từ chỉ nơi chốn', 'Prepositions of Place',
     'in, on, at, under, next to, between, opposite, behind', 'A1',
     'Giới từ chỉ vị trí và nơi chốn.', 8),
    ('Từ loại', 'gerunds-infinitives', 'Danh động từ và động từ nguyên mẫu', 'Gerunds and Infinitives',
     'V-ing, to + V, enjoy doing, want to do, stop/remember/try', 'B1',
     'Động từ theo sau bởi V-ing hoặc to V và sự khác nghĩa giữa hai dạng.', 9),
    ('Từ loại', 'phrasal-verbs', 'Cụm động từ', 'Phrasal Verbs',
     'look after, give up, turn on, find out, get along with', 'B1',
     'Cụm động từ thông dụng gồm động từ và tiểu từ.', 10);

-- Nếu DB đã lỡ có 2 group cùng tên thì chỉ gắn vào group có id nhỏ nhất (DISTINCT ON) để không chèn trùng slug
INSERT INTO topics (group_id, slug, name_vi, name_en, keywords, cefr_level, description, sort_order)
SELECT DISTINCT ON (t.slug) tg.id, t.slug, t.name_vi, t.name_en, t.keywords, t.cefr_level, t.description, t.sort_order
FROM seed_grammar_topics t
JOIN topic_groups tg ON tg.type = 'GRAMMAR' AND tg.name = t.group_name
ORDER BY t.slug, tg.id
ON CONFLICT (slug) DO NOTHING;

-- Gắn các topic ngữ pháp vào skill GRAMMAR (chỉ topic thuộc group GRAMMAR, kể cả slug đã có từ trước)
INSERT INTO skill_topics (skill_id, topic_id)
SELECT s.id, tp.id
FROM seed_grammar_topics t
JOIN topics tp ON tp.slug = t.slug
JOIN topic_groups tg ON tg.id = tp.group_id AND tg.type = 'GRAMMAR'
JOIN skills s ON s.code = 'GRAMMAR'
ON CONFLICT (skill_id, topic_id) DO NOTHING;
