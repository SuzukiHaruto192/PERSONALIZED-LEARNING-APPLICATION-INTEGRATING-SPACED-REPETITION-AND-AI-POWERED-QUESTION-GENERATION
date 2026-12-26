using System.Globalization;

namespace Frontend.DTO.StudyPlans
{
    // Các API lịch học của tôi (ScheduleController, /api/v1/study-plans)
    static class StudyPlanApi
    {
        private const string BaseUrl = "/api/v1/study-plans";

        // Mọi lịch học của tôi, mới tạo đứng trước; không kèm việc cần làm (xem GetPlanDetailAsync)
        public static Task<APIResponse<List<StudyPlanDto>>> GetPlansAsync()
            => APIClient.GetAsync<List<StudyPlanDto>>(BaseUrl);

        // endDate không được trước hôm nay (1156)
        public static Task<APIResponse<StudyPlanDto>> CreatePlanAsync(StudyPlanRequest request)
            => APIClient.PostAsync<StudyPlanDto>(BaseUrl, request);

        // Ghi đè tên, mô tả, ngày kết thúc, trạng thái áp dụng; không rút ngắn được khi còn việc sau endDate mới (1161)
        public static Task<APIResponse<StudyPlanDto>> UpdatePlanAsync(long planId, StudyPlanRequest request)
            => APIClient.PutAsync<StudyPlanDto>($"{BaseUrl}/{planId}", request);

        // Xoá lịch học kèm mọi việc và ngày học (204)
        public static Task<APIResponse<object>> DeletePlanAsync(long planId)
            => APIClient.DeleteAsync($"{BaseUrl}/{planId}");

        // Lịch học + các việc cần làm, mỗi việc kèm các ngày học và trạng thái hoàn thành
        public static Task<APIResponse<StudyPlanDetailDto>> GetPlanDetailAsync(long planId)
            => APIClient.GetAsync<StudyPlanDetailDto>($"{BaseUrl}/{planId}");

        // Mỗi ngày trong SavedDates thành một buổi học; không ngày nào được sau endDate của lịch (1159)
        public static Task<APIResponse<StudyTaskDto>> CreateTaskAsync(long planId, StudyTaskRequest request)
            => APIClient.PostAsync<StudyTaskDto>($"{BaseUrl}/{planId}/tasks", request);

        // Ghi đè việc: SavedDates là TOÀN BỘ ngày học sau khi sửa, ngày không gửi lên sẽ bị xoá;
        // ngày giữ lại thì vẫn giữ trạng thái hoàn thành
        public static Task<APIResponse<StudyTaskDto>> UpdateTaskAsync(long planId, long taskId, StudyTaskRequest request)
            => APIClient.PutAsync<StudyTaskDto>($"{BaseUrl}/{planId}/tasks/{taskId}", request);

        // Xoá hẳn việc kèm mọi ngày học (204)
        public static Task<APIResponse<object>> DeleteTaskAsync(long planId, long taskId)
            => APIClient.DeleteAsync($"{BaseUrl}/{planId}/tasks/{taskId}");

        // ĐẢO trạng thái hoàn thành của một ngày học, trả về trạng thái mới.
        // Gọi hai lần là về như cũ: khoá ô tick trong lúc chờ và hiển thị theo IsCompleted trả về.
        public static Task<APIResponse<StudyTaskDayDto>> ToggleDayAsync(long taskId, DateOnly date)
            => APIClient.PatchAsync<StudyTaskDayDto>(
                $"{BaseUrl}/tasks/{taskId}/days/{ToPath(date)}/toggle", new { });

        // Xoá việc trong đúng một ngày (204); xoá ngày cuối cùng thì backend xoá luôn việc đó
        public static Task<APIResponse<object>> DeleteTaskDayAsync(long planId, long taskId, DateOnly date)
            => APIClient.DeleteAsync($"{BaseUrl}/{planId}/tasks/{taskId}/days/{ToPath(date)}");

        private static string ToPath(DateOnly date) => date.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture);
    }
}
