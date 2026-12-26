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

        // Trang "Quiz của tôi": phân trang + lọc theo kỹ năng, trạng thái, từ khoá trong tiêu đề
        public static Task<APIResponse<PageDto<QuizDto>>> SearchMyQuizzesAsync(
            int page, int size, short? skillId, string? status, string? keyword)
        {
            var url = $"/api/v1/quizzes?page={page}&size={size}&sort=createdAt,desc";
            if (skillId != null) url += $"&skillId={skillId}";
            if (!string.IsNullOrEmpty(status)) url += $"&status={status}";
            if (!string.IsNullOrWhiteSpace(keyword)) url += $"&keyword={Uri.EscapeDataString(keyword.Trim())}";
            return APIClient.GetAsync<PageDto<QuizDto>>(url);
        }

        // Xoá đề (backend từ chối nếu đề đã có lượt làm hoặc đang được tạo)
        public static Task<APIResponse<object>> DeleteQuizAsync(long id)
            => APIClient.DeleteAsync($"/api/v1/quizzes/{id}");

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

        // Chi tiết một lượt đã nộp (dùng để chờ AI chấm bài viết)
        public static Task<APIResponse<AttemptDto>> GetAttemptAsync(long attemptId)
            => APIClient.GetAsync<AttemptDto>($"/api/v1/quizzes/attempts/{attemptId}");

        // Chấm lại bài viết chấm lỗi
        public static Task<APIResponse<AttemptDto>> RegradeAttemptAsync(long attemptId)
            => APIClient.PostAsync<AttemptDto>($"/api/v1/quizzes/attempts/{attemptId}/regrade", new { });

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

        public static Task<APIResponse<PageDto<DueTopicDto>>> GetDueTopicsAsync(int size = 3)
            => APIClient.GetAsync<PageDto<DueTopicDto>>($"/api/v1/progress/due?size={size}");

        // Số chủ đề đến hạn tối đa backend trả về trong một trang
        public const int MaxDuePageSize = 100;

        // Số ngày tối đa giữa startDate và endDate mà backend chấp nhận (@CheckDateSchedule maxDays)
        public const int MaxScheduleRangeDays = 8;

        // Chủ đề có lịch ôn trong [start, end] (tính cả hai đầu), ngày sớm trước
        public static Task<APIResponse<List<WeekScheduleDto>>> GetWeekScheduleAsync(DateOnly start, DateOnly end)
            => APIClient.GetAsync<List<WeekScheduleDto>>(
                $"/api/v1/progress/schedule?startDate={start:yyyy-MM-dd}&endDate={end:yyyy-MM-dd}");
    }
}
