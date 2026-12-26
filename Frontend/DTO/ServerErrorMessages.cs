namespace Frontend.DTO
{
    // Dịch mã lỗi validation của Backend sang câu tiếng Việt.
    static class ServerErrorMessages
    {
        private static readonly Dictionary<string, string> Messages = new()
        {
            ["USERNAME_BLANK"] = "Tên đăng nhập không được để trống",
            ["USERNAME_INVALID_SIZE"] = "Tên đăng nhập phải từ 6 đến 50 ký tự",
            ["USERNAME_INVALID_PATTERN"] = "Tên đăng nhập chỉ được chứa chữ cái và số",
            ["PASSWORD_BLANK"] = "Mật khẩu không được để trống",
            ["PASSWORD_INVALID_SIZE"] = "Mật khẩu phải từ 6 đến 50 ký tự",
            ["PASSWORD_INVALID_PATTERN"] = "Mật khẩu phải có ít nhất 1 chữ hoa, 1 chữ thường, 1 số và 1 ký tự đặc biệt",
            ["EMAIL_BLANK"] = "Email không được để trống",
            ["EMAIL_INVALID_FORMAT"] = "Định dạng email không hợp lệ",
            ["PHONE_BLANK"] = "Số điện thoại không được để trống",
            ["PHONE_INVALID_SIZE"] = "Số điện thoại phải từ 10 đến 15 ký tự",
            ["PHONE_INVALID_PATTERN"] = "Số điện thoại chỉ được chứa chữ số",
            ["CURRENT_SCORE_MIN"] = "Điểm hiện tại tối thiểu là 0.0",
            ["CURRENT_SCORE_MAX"] = "Điểm hiện tại tối đa là 10.0",
            ["FRONT_CONTENT_BLANK"] = "Vui lòng nhập từ / cụm từ",
            ["FRONT_CONTENT_SIZE"] = "Từ / cụm từ tối đa 255 ký tự",
            ["BACK_CONTENT_BLANK"] = "Vui lòng nhập nghĩa",
            ["BACK_CONTENT_SIZE"] = "Nghĩa tối đa 255 ký tự",
            ["FLASHCARD_EXAMPLE_SIZE"] = "Câu ví dụ tối đa 1000 ký tự",
            ["FLASHCARD_PHONETIC_SIZE"] = "Phiên âm tối đa 100 ký tự",
            ["FLASHCARD_EXAMPLE_MEANING_SIZE"] = "Nghĩa câu ví dụ tối đa 1000 ký tự",
            ["DECK_ID_REQUIRED"] = "Vui lòng chọn bộ thẻ",
            ["DECK_NAME_BLANK"] = "Vui lòng nhập tên bộ thẻ",
            ["DECK_NAME_SIZE"] = "Tên bộ thẻ tối đa 100 ký tự",
            ["DECK_DESCRIPTION_SIZE"] = "Mô tả bộ thẻ tối đa 255 ký tự",
            ["QUIZ_TITLE_BLANK"] = "Vui lòng nhập tên đề",
            ["QUIZ_TITLE_SIZE"] = "Tên đề tối đa 200 ký tự",
            ["CUSTOM_TOPIC_SIZE"] = "Chủ đề tự nhập tối đa 200 ký tự",
            ["QUIZ_TOPIC_EXACTLY_ONE"] = "Hãy chọn một chủ đề có sẵn hoặc tự nhập chủ đề",
            ["QUIZ_DIFFICULTY_BLANK"] = "Vui lòng chọn độ khó",
            ["QUIZ_DIFFICULTY_OUT_OF_RANGE"] = "Độ khó phải từ 1 đến 5",
            ["CUSTOM_TOPIC_INVALID"] = "Chủ đề tự nhập không hợp lệ hoặc không phù hợp để luyện tiếng Anh",
            ["QUIZ_QUESTION_COUNT_BLANK"] = "Vui lòng chọn số câu hỏi",
            ["QUIZ_QUESTION_COUNT_OUT_OF_RANGE"] = "Số câu hỏi phải từ 20 đến 40",
            ["SKILL_BLANK"] = "Vui lòng chọn kỹ năng",
            ["ATTEMPT_ANSWERS_EMPTY"] = "Bạn chưa trả lời câu nào",
            ["ATTEMPT_ANSWER_TEXT_SIZE"] = "Câu trả lời quá dài (câu điền tối đa 255 ký tự, bài viết tối đa 10000 ký tự)",
            ["TARGET_SCORE_BLANK"] = "Vui lòng nhập điểm mục tiêu",
            ["TARGET_SCORE_MIN"] = "Điểm mục tiêu tối thiểu là 0.0",
            ["TARGET_SCORE_MAX"] = "Điểm mục tiêu tối đa là 10.0",
            ["STUDY_PLAN_TITLE_BLANK"] = "Vui lòng nhập tên lịch học",
            ["STUDY_PLAN_TITLE_SIZE"] = "Tên lịch học tối đa 100 ký tự",
            ["STUDY_PLAN_DESCRIPTION_SIZE"] = "Mô tả tối đa 255 ký tự",
            ["STUDY_PLAN_END_DATE_BLANK"] = "Vui lòng chọn ngày kết thúc",
            ["STUDY_TASK_TITLE_BLANK"] = "Vui lòng nhập tên việc cần làm",
            ["STUDY_TASK_TITLE_SIZE"] = "Tên việc tối đa 100 ký tự",
            ["STUDY_TASK_DURATION_BLANK"] = "Vui lòng nhập thời lượng",
            ["STUDY_TASK_DURATION_OUT_OF_RANGE"] = "Thời lượng từ 5 đến 600 phút",
            ["STUDY_TASK_DAYS_BLANK"] = "Chọn ít nhất một ngày trong tuần",
            ["STUDY_TASK_DAY_INVALID"] = "Ngày trong tuần không hợp lệ",
            ["STUDY_TASK_SAVED_DATE_BLANK"] = "Không có ngày học nào khớp với các thứ đã chọn",
        };

        public static string Translate(string value)
            => Messages.TryGetValue(value, out var text) ? text : value;
    }
}
