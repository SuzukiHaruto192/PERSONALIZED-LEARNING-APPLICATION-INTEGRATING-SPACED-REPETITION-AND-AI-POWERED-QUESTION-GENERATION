namespace Frontend.DTO.Quiz
{
    // Các API làm bài với AI
    static class QuizApi
    {
        public static Task<APIResponse<List<SkillDto>>> GetSkillsAsync()
            => APIClient.GetAsync<List<SkillDto>>("/api/v1/skills");

        // Dạng bài của một kỹ năng, kèm id thật trong DB (Grammar trả mảng rỗng)
        public static Task<APIResponse<List<FormatDto>>> GetFormatsAsync(short skillId)
            => APIClient.GetAsync<List<FormatDto>>($"/api/v1/skills/{skillId}/formats");

        // Đề do mình tạo, mới nhất trước
        public static Task<APIResponse<PageDto<QuizDto>>> GetMyQuizzesAsync(int size)
            => APIClient.GetAsync<PageDto<QuizDto>>($"/api/v1/quizzes?page=0&size={size}&sort=createdAt,desc");

        // Lưu tạm đáp án của lượt đang làm (ghi đè toàn bộ nháp cũ)
        public static Task<APIResponse<AttemptDto>> SaveDraftAsync(long attemptId, SubmitAttemptRequest request)
            => APIClient.PutAsync<AttemptDto>($"/api/v1/quizzes/attempts/{attemptId}/draft", request);

        // Trả ngay quiz ở trạng thái GENERATING (HTTP 202)
        public static Task<APIResponse<QuizDto>> CreateQuizAsync(CreateQuizRequest request)
            => APIClient.PostAsync<QuizDto>("/api/v1/quizzes", request);

        public static Task<APIResponse<QuizDto>> GetQuizAsync(long id)
            => APIClient.GetAsync<QuizDto>($"/api/v1/quizzes/{id}");

        // Quiz đang sinh dở của mình (dùng khi tạo mới bị báo 1137)
        public static Task<APIResponse<PageDto<QuizDto>>> GetGeneratingQuizzesAsync()
            => APIClient.GetAsync<PageDto<QuizDto>>("/api/v1/quizzes?status=GENERATING&size=1");

        // Đã có lượt dở dang thì backend trả lại lượt đó
        public static Task<APIResponse<AttemptDto>> StartAttemptAsync(long quizId)
            => APIClient.PostAsync<AttemptDto>($"/api/v1/quizzes/{quizId}/attempts", new { });

        public static Task<APIResponse<AttemptDto>> SubmitAttemptAsync(long attemptId, SubmitAttemptRequest request)
            => APIClient.PostAsync<AttemptDto>($"/api/v1/quizzes/attempts/{attemptId}/submit", request);

        // Các lượt đã nộp trong N ngày gần nhất (1 - 90), mới nhất trước
        public static Task<APIResponse<List<AttemptDto>>> GetRecentAttemptsAsync(int days)
            => APIClient.GetAsync<List<AttemptDto>>($"/api/v1/quizzes/attempts/recent?days={days}");

        // Các lượt đã bắt đầu nhưng chưa nộp (kèm nháp), mới bắt đầu trước
        public static Task<APIResponse<List<AttemptDto>>> GetInProgressAttemptsAsync()
            => APIClient.GetAsync<List<AttemptDto>>("/api/v1/quizzes/attempts/in-progress");

        // Tất cả lượt đã nộp, phân trang
        public static Task<APIResponse<PageDto<AttemptDto>>> GetAttemptsAsync(int page, int size)
            => APIClient.GetAsync<PageDto<AttemptDto>>($"/api/v1/quizzes/attempts?page={page}&size={size}");

        // Đề kèm đáp án + mọi lượt làm của mình (để xem lại chi tiết)
        public static Task<APIResponse<QuizAttemptHistoryDto>> GetQuizAttemptsAsync(long quizId)
            => APIClient.GetAsync<QuizAttemptHistoryDto>($"/api/v1/quizzes/{quizId}/attempts");

        public static Task<APIResponse<PageDto<DueTopicDto>>> GetDueTopicsAsync()
            => APIClient.GetAsync<PageDto<DueTopicDto>>("/api/v1/progress/due?size=3");

        // Số ngày tối đa giữa startDate và endDate mà backend chấp nhận (@CheckDateSchedule maxDays)
        public const int MaxScheduleRangeDays = 8;

        // Chủ đề có lịch ôn trong [start, end] (tính cả hai đầu), ngày sớm trước
        public static Task<APIResponse<List<WeekScheduleDto>>> GetWeekScheduleAsync(DateOnly start, DateOnly end)
            => APIClient.GetAsync<List<WeekScheduleDto>>(
                $"/api/v1/progress/schedule?startDate={start:yyyy-MM-dd}&endDate={end:yyyy-MM-dd}");
    }
}
