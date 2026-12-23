namespace Frontend.Model
{
    // Một lịch học (ví dụ "IELTS 7.0 trong 3 tháng") gồm nhiều việc cần làm theo từng tuần.
    // Dữ liệu lấy từ backend (/api/v1/study-plans), xem DTO/StudyPlans/StudyPlanMapper.
    public class StudyPlan
    {
        public long Id { get; set; }
        public string Title { get; set; } = "";
        public string Description { get; set; } = "";
        public DateOnly EndDate { get; set; }
        public bool IsActive { get; set; } = true;          // "Đang áp dụng"
        public List<StudyTask> Tasks { get; } = new();

        // Những việc đã tick xong, theo từng ngày cụ thể
        public HashSet<TaskCompletion> Completions { get; } = new();
    }

    // Một việc cần làm vào các thứ đã chọn của một tuần
    public class StudyTask
    {
        public long Id { get; set; }
        public string Title { get; set; } = "";
        public int DurationMinutes { get; set; }
        public HashSet<DayOfWeek> Days { get; } = new();

        // Các ngày học thật sự đã lưu ở backend (study_task_days)
        public HashSet<DateOnly> Dates { get; } = new();
    }

    public readonly record struct TaskCompletion(long TaskId, DateOnly Date);
}
