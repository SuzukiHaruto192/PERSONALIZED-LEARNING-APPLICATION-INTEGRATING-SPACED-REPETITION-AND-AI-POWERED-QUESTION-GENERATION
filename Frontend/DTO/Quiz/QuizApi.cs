namespace Frontend.DTO.Quiz
{
    // Các API làm bài với AI
    static class QuizApi
    {
        public static Task<APIResponse<List<SkillDto>>> GetSkillsAsync()
            => APIClient.GetAsync<List<SkillDto>>("/api/v1/skills");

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

        // Tất cả lượt đã nộp, phân trang
        public static Task<APIResponse<PageDto<AttemptDto>>> GetAttemptsAsync(int page, int size)
            => APIClient.GetAsync<PageDto<AttemptDto>>($"/api/v1/quizzes/attempts?page={page}&size={size}");

        // Đề kèm đáp án + mọi lượt làm của mình (để xem lại chi tiết)
        public static Task<APIResponse<QuizAttemptHistoryDto>> GetQuizAttemptsAsync(long quizId)
            => APIClient.GetAsync<QuizAttemptHistoryDto>($"/api/v1/quizzes/{quizId}/attempts");

        public static Task<APIResponse<PageDto<DueTopicDto>>> GetDueTopicsAsync()
            => APIClient.GetAsync<PageDto<DueTopicDto>>("/api/v1/progress/due?size=3");
    }
}
