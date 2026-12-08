-- V13: dữ liệu danh mục topic tình huống (topic_groups.type = 'SITUATION') cho skill READING và LISTENING, gắn qua
-- skill_topics. Mỗi topic có cờ for_reading / for_listening: đa số dùng cho cả hai skill; chủ đề hợp với văn viết
-- (bài báo, khoa học) chỉ gắn READING, chủ đề hợp với nghe (thông báo, chỉ đường) chỉ gắn LISTENING.
-- Idempotent: group trùng (type, name) và topic trùng slug được bỏ qua, nên chạy an toàn trên DB đã có sẵn dữ liệu.
-- name_en được ưu tiên đưa vào prompt sinh quiz; keywords gợi ý từ vựng; cefr_level là trình độ thường gặp.

CREATE TEMP TABLE seed_situation_groups (
    name       VARCHAR(100) NOT NULL,
    sort_order INTEGER      NOT NULL
) ON COMMIT DROP;

INSERT INTO seed_situation_groups (name, sort_order)
VALUES ('Đời sống hằng ngày', 1),
       ('Du lịch & Di chuyển', 2),
       ('Mua sắm & Dịch vụ', 3),
       ('Công việc & Học tập', 4),
       ('Sức khỏe & Thể thao', 5),
       ('Giải trí & Công nghệ', 6),
       ('Xã hội & Môi trường', 7);

INSERT INTO topic_groups (type, name, sort_order)
SELECT 'SITUATION', g.name, g.sort_order
FROM seed_situation_groups g
WHERE NOT EXISTS (SELECT 1 FROM topic_groups tg WHERE tg.type = 'SITUATION' AND tg.name = g.name);

CREATE TEMP TABLE seed_situation_topics (
    group_name    VARCHAR(100) NOT NULL,
    slug          VARCHAR(100) NOT NULL,
    name_vi       VARCHAR(100) NOT NULL,
    name_en       VARCHAR(100) NOT NULL,
    keywords      VARCHAR(255) NOT NULL,
    cefr_level    VARCHAR(2)   NOT NULL,
    description   TEXT         NOT NULL,
    sort_order    INTEGER      NOT NULL,
    for_reading   BOOLEAN      NOT NULL,
    for_listening BOOLEAN      NOT NULL
) ON COMMIT DROP;

INSERT INTO seed_situation_topics (group_name, slug, name_vi, name_en, keywords, cefr_level, description, sort_order,
                                   for_reading, for_listening)
VALUES
    -- ===== Đời sống hằng ngày =====
    ('Đời sống hằng ngày', 'daily-routine', 'Sinh hoạt hằng ngày', 'Daily Routine',
     'get up, have breakfast, commute, chores, go to bed, weekday, weekend', 'A1',
     'Thói quen và các việc làm thường ngày từ sáng đến tối.', 1, TRUE, TRUE),
    ('Đời sống hằng ngày', 'family-friends', 'Gia đình và bạn bè', 'Family and Friends',
     'parents, siblings, relatives, best friend, get along, relationship', 'A1',
     'Giới thiệu thành viên gia đình, bạn bè và các mối quan hệ.', 2, TRUE, TRUE),
    ('Đời sống hằng ngày', 'home-housing', 'Nhà ở', 'Home and Housing',
     'apartment, rent, landlord, furniture, neighborhood, move house', 'A2',
     'Mô tả nhà cửa, thuê nhà, chuyển nhà và khu dân cư.', 3, TRUE, TRUE),
    ('Đời sống hằng ngày', 'food-cooking', 'Ẩm thực và nấu ăn', 'Food and Cooking',
     'recipe, ingredients, dish, taste, cook, bake, healthy eating', 'A2',
     'Món ăn, công thức nấu ăn, thói quen ăn uống.', 4, TRUE, TRUE),
    ('Đời sống hằng ngày', 'weather-seasons', 'Thời tiết và các mùa', 'Weather and Seasons',
     'forecast, temperature, sunny, rainy, storm, season, climate', 'A1',
     'Mô tả thời tiết, dự báo thời tiết và các mùa trong năm.', 5, TRUE, TRUE),
    ('Đời sống hằng ngày', 'phone-calls-messages', 'Gọi điện và nhắn tin', 'Phone Calls and Messages',
     'call back, leave a message, text, voicemail, hold on, speak to', 'A2',
     'Gọi điện, để lại lời nhắn, nhắn tin hẹn gặp.', 6, TRUE, TRUE),

    -- ===== Du lịch & Di chuyển =====
    ('Du lịch & Di chuyển', 'airport-flights', 'Sân bay và chuyến bay', 'Airport and Flights',
     'check-in, boarding pass, gate, delay, luggage, security, departure', 'A2',
     'Làm thủ tục, lên máy bay, chuyến bay bị hoãn, hành lý.', 1, TRUE, TRUE),
    ('Du lịch & Di chuyển', 'hotel-accommodation', 'Khách sạn và lưu trú', 'Hotel and Accommodation',
     'reservation, check in, check out, room service, reception, hostel', 'A2',
     'Đặt phòng, nhận phòng, trả phòng và các dịch vụ khách sạn.', 2, TRUE, TRUE),
    ('Du lịch & Di chuyển', 'public-transport', 'Phương tiện công cộng', 'Public Transport',
     'bus, train, subway, ticket, timetable, platform, transfer', 'A2',
     'Đi xe buýt, tàu điện, mua vé và xem lịch trình.', 3, TRUE, TRUE),
    ('Du lịch & Di chuyển', 'asking-directions', 'Hỏi và chỉ đường', 'Asking for Directions',
     'turn left, go straight, opposite, next to, crossroads, map', 'A1',
     'Hỏi đường, chỉ đường và mô tả vị trí địa điểm.', 4, FALSE, TRUE),
    ('Du lịch & Di chuyển', 'sightseeing-tours', 'Tham quan và tour du lịch', 'Sightseeing and Tours',
     'tour guide, landmark, museum, itinerary, souvenir, attraction', 'B1',
     'Tham quan địa danh, đi tour, lịch trình du lịch.', 5, TRUE, TRUE),
    ('Du lịch & Di chuyển', 'travel-announcements', 'Thông báo nơi công cộng', 'Travel Announcements',
     'attention please, platform change, cancelled, boarding now, final call', 'B1',
     'Thông báo ở nhà ga, sân bay, trên tàu xe.', 6, FALSE, TRUE),

    -- ===== Mua sắm & Dịch vụ =====
    ('Mua sắm & Dịch vụ', 'shopping-clothes', 'Mua sắm quần áo', 'Shopping for Clothes',
     'size, try on, fitting room, discount, receipt, refund, exchange', 'A1',
     'Chọn đồ, thử đồ, hỏi giá, đổi trả hàng.', 1, TRUE, TRUE),
    ('Mua sắm & Dịch vụ', 'restaurant-ordering', 'Gọi món ở nhà hàng', 'Ordering at a Restaurant',
     'menu, order, waiter, bill, tip, reservation, vegetarian', 'A2',
     'Đặt bàn, gọi món, thanh toán ở nhà hàng, quán cà phê.', 2, TRUE, TRUE),
    ('Mua sắm & Dịch vụ', 'online-shopping', 'Mua sắm trực tuyến', 'Online Shopping',
     'cart, checkout, delivery, tracking number, review, return policy', 'B1',
     'Đặt hàng online, giao hàng, đánh giá sản phẩm, chính sách đổi trả.', 3, TRUE, TRUE),
    ('Mua sắm & Dịch vụ', 'banking-money', 'Ngân hàng và tiền bạc', 'Banking and Money',
     'account, deposit, withdraw, transfer, budget, savings, credit card', 'B1',
     'Giao dịch ngân hàng, quản lý chi tiêu, tiết kiệm.', 4, TRUE, TRUE),
    ('Mua sắm & Dịch vụ', 'customer-service', 'Chăm sóc khách hàng', 'Customer Service',
     'complaint, apologize, replacement, warranty, support, request', 'B1',
     'Khiếu nại, yêu cầu hỗ trợ, bảo hành và cách phản hồi khách hàng.', 5, TRUE, TRUE),

    -- ===== Công việc & Học tập =====
    ('Công việc & Học tập', 'school-life', 'Đời sống học đường', 'School Life',
     'classroom, homework, exam, subject, teacher, timetable, club', 'A2',
     'Môn học, bài tập, kỳ thi và hoạt động ở trường.', 1, TRUE, TRUE),
    ('Công việc & Học tập', 'university-study', 'Học đại học', 'University and Study',
     'lecture, assignment, deadline, campus, tutor, scholarship, course', 'B1',
     'Bài giảng, bài tập lớn, học bổng và cuộc sống sinh viên.', 2, TRUE, TRUE),
    ('Công việc & Học tập', 'job-interview', 'Phỏng vấn xin việc', 'Job Interview',
     'CV, experience, strengths, salary, candidate, apply for, position', 'B1',
     'Chuẩn bị hồ sơ, trả lời phỏng vấn, thương lượng lương.', 3, TRUE, TRUE),
    ('Công việc & Học tập', 'office-workplace', 'Công sở và đồng nghiệp', 'Office and Workplace',
     'colleague, manager, meeting, schedule, task, overtime, teamwork', 'B1',
     'Công việc văn phòng, làm việc nhóm, giao tiếp với đồng nghiệp.', 4, TRUE, TRUE),
    ('Công việc & Học tập', 'business-emails', 'Email công việc', 'Business Emails',
     'regarding, attached, follow up, look forward to, confirm, request', 'B1',
     'Viết và đọc email công việc: xác nhận, yêu cầu, phản hồi.', 5, TRUE, FALSE),
    ('Công việc & Học tập', 'meetings-presentations', 'Họp và thuyết trình', 'Meetings and Presentations',
     'agenda, minutes, proposal, slide, summarize, point of view', 'B2',
     'Tham gia cuộc họp, trình bày ý kiến, thuyết trình.', 6, TRUE, TRUE),

    -- ===== Sức khỏe & Thể thao =====
    ('Sức khỏe & Thể thao', 'health-doctor', 'Đi khám bệnh', 'At the Doctor',
     'symptom, appointment, prescription, fever, headache, pharmacy', 'A2',
     'Đặt lịch khám, mô tả triệu chứng, mua thuốc.', 1, TRUE, TRUE),
    ('Sức khỏe & Thể thao', 'healthy-lifestyle', 'Lối sống lành mạnh', 'Healthy Lifestyle',
     'diet, exercise, sleep, stress, balance, nutrition, habit', 'B1',
     'Ăn uống, tập luyện, ngủ nghỉ và giảm căng thẳng.', 2, TRUE, TRUE),
    ('Sức khỏe & Thể thao', 'sports-fitness', 'Thể thao và rèn luyện', 'Sports and Fitness',
     'team, match, score, gym, training, championship, coach', 'A2',
     'Các môn thể thao, trận đấu, tập gym.', 3, TRUE, TRUE),
    ('Sức khỏe & Thể thao', 'mental-health', 'Sức khỏe tinh thần', 'Mental Health',
     'anxiety, well-being, burnout, mindfulness, support, counseling', 'B2',
     'Áp lực, kiệt sức, chăm sóc sức khỏe tinh thần.', 4, TRUE, TRUE),

    -- ===== Giải trí & Công nghệ =====
    ('Giải trí & Công nghệ', 'hobbies-free-time', 'Sở thích và thời gian rảnh', 'Hobbies and Free Time',
     'hobby, collect, painting, reading, gaming, spare time, interest', 'A1',
     'Sở thích cá nhân và các hoạt động lúc rảnh rỗi.', 1, TRUE, TRUE),
    ('Giải trí & Công nghệ', 'movies-music', 'Phim ảnh và âm nhạc', 'Movies and Music',
     'film, actor, genre, concert, album, review, soundtrack', 'A2',
     'Thể loại phim, nhạc, buổi hòa nhạc và đánh giá phim.', 2, TRUE, TRUE),
    ('Giải trí & Công nghệ', 'events-festivals', 'Sự kiện và lễ hội', 'Events and Festivals',
     'celebrate, tradition, festival, invitation, ceremony, Lunar New Year', 'A2',
     'Lễ hội truyền thống, tiệc tùng, lời mời tham dự sự kiện.', 3, TRUE, TRUE),
    ('Giải trí & Công nghệ', 'technology-gadgets', 'Công nghệ và thiết bị', 'Technology and Gadgets',
     'smartphone, app, update, battery, device, install, user', 'B1',
     'Điện thoại, ứng dụng, thiết bị điện tử trong đời sống.', 4, TRUE, TRUE),
    ('Giải trí & Công nghệ', 'social-media', 'Mạng xã hội', 'Social Media',
     'post, share, follower, influencer, privacy, online, viral', 'B1',
     'Sử dụng mạng xã hội, quyền riêng tư và ảnh hưởng của nó.', 5, TRUE, TRUE),
    ('Giải trí & Công nghệ', 'science-innovation', 'Khoa học và phát minh', 'Science and Innovation',
     'research, discovery, experiment, invention, artificial intelligence, data', 'B2',
     'Khám phá khoa học, phát minh mới, trí tuệ nhân tạo.', 6, TRUE, FALSE),

    -- ===== Xã hội & Môi trường =====
    ('Xã hội & Môi trường', 'environment-climate', 'Môi trường và khí hậu', 'Environment and Climate',
     'pollution, recycle, climate change, renewable energy, plastic, protect', 'B1',
     'Ô nhiễm, biến đổi khí hậu, bảo vệ môi trường.', 1, TRUE, TRUE),
    ('Xã hội & Môi trường', 'city-countryside', 'Thành thị và nông thôn', 'City and Countryside',
     'urban, rural, traffic, peaceful, crowded, cost of living', 'A2',
     'So sánh cuộc sống ở thành phố và nông thôn.', 2, TRUE, TRUE),
    ('Xã hội & Môi trường', 'culture-traditions', 'Văn hóa và phong tục', 'Culture and Traditions',
     'custom, heritage, belief, etiquette, cultural difference, generation', 'B1',
     'Phong tục tập quán, khác biệt văn hóa giữa các quốc gia.', 3, TRUE, TRUE),
    ('Xã hội & Môi trường', 'news-current-events', 'Tin tức thời sự', 'News and Current Events',
     'headline, report, according to, government, economy, survey', 'B2',
     'Đọc hiểu bản tin, bài báo về các vấn đề xã hội.', 4, TRUE, FALSE),
    ('Xã hội & Môi trường', 'volunteering-community', 'Tình nguyện và cộng đồng', 'Volunteering and Community',
     'volunteer, charity, donate, fundraising, local community, help', 'B1',
     'Hoạt động tình nguyện, từ thiện và đóng góp cho cộng đồng.', 5, TRUE, TRUE);

-- Nếu DB đã lỡ có 2 group cùng tên thì chỉ gắn vào group có id nhỏ nhất (DISTINCT ON) để không chèn trùng slug
INSERT INTO topics (group_id, slug, name_vi, name_en, keywords, cefr_level, description, sort_order)
SELECT DISTINCT ON (t.slug) tg.id, t.slug, t.name_vi, t.name_en, t.keywords, t.cefr_level, t.description, t.sort_order
FROM seed_situation_topics t
JOIN topic_groups tg ON tg.type = 'SITUATION' AND tg.name = t.group_name
ORDER BY t.slug, tg.id
ON CONFLICT (slug) DO NOTHING;

-- Gắn topic vào READING / LISTENING theo cờ (chỉ topic thuộc group SITUATION, kể cả slug đã có từ trước)
INSERT INTO skill_topics (skill_id, topic_id)
SELECT s.id, tp.id
FROM seed_situation_topics t
JOIN topics tp ON tp.slug = t.slug
JOIN topic_groups tg ON tg.id = tp.group_id AND tg.type = 'SITUATION'
JOIN skills s ON (s.code = 'READING' AND t.for_reading) OR (s.code = 'LISTENING' AND t.for_listening)
ON CONFLICT (skill_id, topic_id) DO NOTHING;
