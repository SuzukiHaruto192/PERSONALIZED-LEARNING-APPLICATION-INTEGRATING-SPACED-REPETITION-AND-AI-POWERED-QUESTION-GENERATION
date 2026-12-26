namespace Frontend.DTO.User
{
    // Các API về người dùng hiện tại dùng cho Màn hình chính
    static class UserApi
    {
        public static Task<APIResponse<UserResponse>> GetMeAsync()
            => APIClient.GetAsync<UserResponse>("/api/v1/users/me");

        // Ghi đè cả điểm và hạn; hạn mới không được trước hôm nay (1164)
        public static Task<APIResponse<UserResponse>> UpdateGoalAsync(GoalRequest request)
            => APIClient.PutAsync<UserResponse>("/api/v1/users/me/goal", request);

        public static Task<APIResponse<StudyStatsDto>> GetStatsAsync()
            => APIClient.GetAsync<StudyStatsDto>("/api/v1/users/me/stats");
    }

    public class GoalRequest
    {
        public decimal TargetScore { get; set; }            // 0 - 10
        public DateOnly? TargetDate { get; set; }           // null = không đặt hạn
    }

    public class StudyStatsDto
    {
        public long StudyDays { get; set; }                 // ngày có nộp bài, ôn thẻ hoặc xong việc trong lịch học
        public long AiSessions { get; set; }                // bài đã nộp của các đề do AI tạo
    }
}
