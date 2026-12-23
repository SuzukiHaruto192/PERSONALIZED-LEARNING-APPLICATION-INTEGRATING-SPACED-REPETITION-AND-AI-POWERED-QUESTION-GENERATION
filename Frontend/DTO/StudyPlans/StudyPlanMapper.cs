using Frontend.Model;

namespace Frontend.DTO.StudyPlans
{
    // Đổi thứ trong tuần giữa C# (Chủ nhật = 0) và backend (Thứ 2 = 1 ... Chủ nhật = 7), sinh các ngày học,
    // đổi DTO của backend sang Model dùng cho màn hình
    static class StudyPlanMapper
    {
        public static int ToApiDay(DayOfWeek day) => day == DayOfWeek.Sunday ? 7 : (int)day;

        public static DayOfWeek FromApiDay(int day) => (DayOfWeek)(day % 7);

        public static StudyPlan ToModel(StudyPlanDto plan) => new()
        {
            Id = plan.Id,
            Title = plan.Title,
            Description = plan.Description ?? "",
            EndDate = plan.EndDate,
            IsActive = plan.IsActive
        };

        public static StudyPlan ToModel(StudyPlanDto plan, IEnumerable<StudyTaskDto> tasks)
        {
            StudyPlan model = ToModel(plan);
            foreach (var task in tasks) AddTask(model, task);
            return model;
        }

        // Cập nhật thông tin lịch sau khi sửa, giữ nguyên các việc và trạng thái đã tick
        public static void ApplyPlan(StudyPlan model, StudyPlanDto plan)
        {
            model.Title = plan.Title;
            model.Description = plan.Description ?? "";
            model.EndDate = plan.EndDate;
            model.IsActive = plan.IsActive;
        }

        // Thêm một việc (kèm các ngày học và trạng thái đã tick) vào lịch
        public static void AddTask(StudyPlan plan, StudyTaskDto dto)
        {
            var task = new StudyTask { Id = dto.Id, Title = dto.Title, DurationMinutes = dto.DurationMinutes };
            foreach (int day in dto.DaysOfWeek) task.Days.Add(FromApiDay(day));
            foreach (var day in dto.SavedDates)
            {
                task.Dates.Add(day.Date);
                if (day.IsCompleted) plan.Completions.Add(new TaskCompletion(dto.Id, day.Date));
            }
            plan.Tasks.Add(task);
        }

        // Tạo body thêm việc: SavedDates là mọi ngày rơi vào các thứ đã chọn, từ startDate đến hết endDate.
        // SavedDates rỗng nghĩa là không còn ngày nào khớp trước khi lịch kết thúc: báo người dùng, đừng gửi lên.
        public static StudyTaskRequest ToTaskRequest(
            string title, int durationMinutes, IEnumerable<DayOfWeek> days, DateOnly startDate, DateOnly endDate)
        {
            var selected = days.ToHashSet();
            var request = new StudyTaskRequest
            {
                Title = title.Trim(),
                DurationMinutes = durationMinutes,
                DaysOfWeek = selected.Select(ToApiDay).Order().ToList()
            };

            for (DateOnly date = startDate; date <= endDate; date = date.AddDays(1))
                if (selected.Contains(date.DayOfWeek)) request.SavedDates.Add(date);

            return request;
        }
    }
}
