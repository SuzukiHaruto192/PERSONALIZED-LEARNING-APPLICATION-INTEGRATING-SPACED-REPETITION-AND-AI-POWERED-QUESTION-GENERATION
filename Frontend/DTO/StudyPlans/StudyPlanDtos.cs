namespace Frontend.DTO.StudyPlans
{
    // ===== Phản hồi =====

    // GET /study-plans (từng phần tử), POST /study-plans, và phần "plan" của GET /study-plans/{id}
    public class StudyPlanDto
    {
        public long Id { get; set; }
        public string Title { get; set; } = "";
        public string? Description { get; set; }
        public DateOnly EndDate { get; set; }
        public bool IsActive { get; set; }
        public DateTimeOffset? CreatedAt { get; set; }
    }

    // GET /study-plans/{id}
    public class StudyPlanDetailDto
    {
        public StudyPlanDto? Plan { get; set; }
        public List<StudyTaskDto> Tasks { get; set; } = new();      // theo thứ tự tạo
    }

    // POST /study-plans/{id}/tasks
    public class StudyTaskDto
    {
        public long Id { get; set; }
        public long PlanId { get; set; }
        public string Title { get; set; } = "";
        public int DurationMinutes { get; set; }
        public List<int> DaysOfWeek { get; set; } = new();          // 1 = Thứ 2 ... 7 = Chủ nhật, xem StudyPlanMapper
        public List<StudyTaskDayDto> SavedDates { get; set; } = new();  // ngày tăng dần
    }

    // PATCH /study-plans/tasks/{taskId}/days/{date}/toggle
    public class StudyTaskDayDto
    {
        public DateOnly Date { get; set; }
        public bool IsCompleted { get; set; }
    }

    // ===== Yêu cầu =====

    public class StudyPlanRequest
    {
        public string Title { get; set; } = "";                     // tối đa 100 ký tự
        public string? Description { get; set; }                    // tối đa 255 ký tự
        public DateOnly EndDate { get; set; }
        public bool IsActive { get; set; } = true;
    }

    public class StudyTaskRequest
    {
        public string Title { get; set; } = "";                     // tối đa 100 ký tự
        public int DurationMinutes { get; set; }                    // 5 - 600
        public List<int> DaysOfWeek { get; set; } = new();          // 1 = Thứ 2 ... 7 = Chủ nhật
        public List<DateOnly> SavedDates { get; set; } = new();     // ít nhất một ngày
    }
}
