namespace Frontend.Model
{
    // Một lịch học (ví dụ "IELTS 7.0 trong 3 tháng") gồm nhiều việc cần làm lặp lại theo tuần.
    // Backend chưa có API lịch học nên hiện dữ liệu chỉ nằm trong bộ nhớ.
    public class StudyPlan
    {
        public int Id { get; set; }
        public string Title { get; set; } = "";
        public string Description { get; set; } = "";
        public bool IsActive { get; set; } = true;          // "Đang áp dụng"
        public List<StudyTask> Tasks { get; } = new();

        // Những việc đã tick xong, theo từng ngày cụ thể
        public HashSet<TaskCompletion> Completions { get; } = new();
    }

    // Một việc cần làm, lặp lại vào các thứ đã chọn
    public class StudyTask
    {
        public int Id { get; set; }
        public string Title { get; set; } = "";
        public int DurationMinutes { get; set; }
        public HashSet<DayOfWeek> Days { get; } = new();
    }

    public readonly record struct TaskCompletion(int TaskId, DateOnly Date);
}
