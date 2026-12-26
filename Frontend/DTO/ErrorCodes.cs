namespace Frontend.DTO
{
    static class ErrorCodes
    {
        #region LoginError
        //Auth and User Business Error
        public const int Success = 1000;
        public const int Unauthenticated = 1001;    //Token sai hoặc hết hạn
        public const int AccessDenied = 1002;       //Từ chối thực hiện
        public const int UserNotFound = 1004;
        public const int BadCredentials = 1005;     // Sai tên đăng nhập hoặc mật khẩu
        public const int InvalidInput = 1006;       // Dữ liệu đầu vào không hợp lệ (kèm errors theo từng trường)
        
        // Duplicate Errors
        public const int EmailExisted = 1018;
        public const int PhoneExisted = 1019;
        public const int UserExisted = 1003;
        #endregion

        #region Làm bài với AI
        public const int QuizNotFound = 1067;
        public const int QuizSkillInvalid = 1071;
        public const int QuizSkillTopicMismatch = 1072;
        public const int QuizFormatInvalid = 1073;
        public const int QuizNotReady = 1103;
        public const int QuizHasNoQuestions = 1104;
        public const int AttemptAlreadySubmitted = 1134;
        public const int AttemptInProgress = 1135;
        public const int AiServiceBusy = 1136;
        public const int QuizGenerationInProgress = 1137;
        #endregion

        #region Flashcard
        public const int FlashcardDetailExisted = 1028;     // thẻ đã có trong bộ này
        public const int FlashcardNotFound = 1031;
        public const int DeckExisted = 1045;                // trùng tên bộ thẻ
        public const int DeckNotFound = 1046;
        public const int PassageNotFound = 1079;
        public const int FlashcardDetailNotFound = 1120;
        public const int FlashcardContentExisted = 1121;    // đã có thẻ khác cùng nội dung
        #endregion

        #region Lịch học
        public const int StudyPlanNotFound = 1153;          // không có hoặc của người khác
        public const int StudyPlanEndDateInPast = 1156;
        public const int StudyTaskDateAfterPlanEnd = 1159;  // có ngày học sau ngày kết thúc lịch
        public const int StudyTaskDayNotFound = 1160;       // ngày này không phải ngày học của việc
        public const int StudyTaskNotFound = 1162;          // việc không thuộc lịch hoặc đã bị xoá
        public const int StudyPlanEndDateBeforeTasks = 1161;    // rút ngắn lịch khi còn việc sau ngày kết thúc mới
        #endregion

        #region Mục tiêu
        public const int TargetDateInPast = 1164;
        #endregion

        #region Đổi mật khẩu
        public const int OldPasswordRequired = 1100;
        public const int OldPasswordIncorrect = 1101;
        public const int NewPasswordSameAsOld = 1102;
        #endregion




        public const int Uncategorized = 9999;      // Lỗi không xác định
        public const int NetworkError = -1;   // do APIClient tự tạo khi lỗi mạng
    }
}
