using Frontend.Model;
using System.Globalization;

namespace Frontend.ViewModel.StudyPlans
{
    // Các hàm dùng chung cho trang Lịch học: tên thứ, định dạng thời lượng, thống kê
    static class StudyDays
    {
        public static readonly DayOfWeek[] WeekOrder =
        {
            DayOfWeek.Monday, DayOfWeek.Tuesday, DayOfWeek.Wednesday, DayOfWeek.Thursday,
            DayOfWeek.Friday, DayOfWeek.Saturday, DayOfWeek.Sunday
        };

        public static DateOnly Today => DateOnly.FromDateTime(DateTime.Today);

        public static string ShortName(DayOfWeek day) => day == DayOfWeek.Sunday ? "CN" : $"T{(int)day + 1}";

        public static string LongName(DayOfWeek day) => day == DayOfWeek.Sunday ? "Chủ nhật" : $"Thứ {(int)day + 1}";

        // Thứ 2 của tuần chứa ngày này
        public static DateOnly StartOfWeek(DateOnly date) => date.AddDays(-(((int)date.DayOfWeek + 6) % 7));

        public static string FormatDate(DateOnly date, string format) => date.ToString(format, CultureInfo.InvariantCulture);

        // 90 → "1 giờ 30 phút"
        public static string FormatMinutes(int minutes)
        {
            if (minutes <= 0) return "0 phút";
            int hours = minutes / 60, rest = minutes % 60;
            if (hours == 0) return $"{rest} phút";
            return rest == 0 ? $"{hours} giờ" : $"{hours} giờ {rest} phút";
        }

        // {T2, T4, T6} → "T2, T4, T6"; đủ 7 ngày → "Hằng ngày"
        public static string DescribeDays(IEnumerable<DayOfWeek> days)
        {
            var set = days.ToHashSet();
            if (set.Count == 0) return "Chưa chọn ngày";
            if (set.Count == 7) return "Hằng ngày";

            bool weekend = set.Contains(DayOfWeek.Saturday) || set.Contains(DayOfWeek.Sunday);
            if (set.Count == 5 && !weekend) return "Ngày thường (T2 – T6)";
            if (set.Count == 2 && set.Contains(DayOfWeek.Saturday) && set.Contains(DayOfWeek.Sunday)) return "Cuối tuần";

            return string.Join(", ", WeekOrder.Where(set.Contains).Select(ShortName));
        }

        // Những ngày trong tuần weekStart còn thêm việc được: từ minDate (thường là hôm nay) đến khi lịch kết thúc
        public static IEnumerable<DateOnly> AddableDates(DateOnly weekStart, DateOnly minDate, DateOnly planEndDate)
            => Enumerable.Range(0, 7).Select(weekStart.AddDays).Where(d => d >= minDate && d <= planEndDate);

        // Theo các ngày học đã lưu ở backend, không suy ra từ thứ: việc mới thêm không hiện ở các ngày trước đó
        public static IEnumerable<StudyTask> TasksOn(StudyPlan plan, DateOnly date)
            => plan.Tasks.Where(t => t.Dates.Contains(date));

        // Số việc xong / tổng số việc / tổng phút của 7 ngày bắt đầu từ weekStart
        public static (int Done, int Total, int Minutes) CountWeek(StudyPlan plan, DateOnly weekStart)
        {
            int done = 0, total = 0, minutes = 0;
            for (int i = 0; i < 7; i++)
            {
                DateOnly date = weekStart.AddDays(i);
                foreach (var task in TasksOn(plan, date))
                {
                    total++;
                    minutes += task.DurationMinutes;
                    if (plan.Completions.Contains(new TaskCompletion(task.Id, date))) done++;
                }
            }
            return (done, total, minutes);
        }

        // Số ngày liên tiếp (tính lùi từ hôm nay) hoàn thành hết việc.
        // Ngày không có việc thì bỏ qua; hôm nay chưa xong thì chưa làm đứt chuỗi.
        public static int CountStreak(StudyPlan plan)
        {
            if (plan.Tasks.Count == 0) return 0;

            int streak = 0;
            DateOnly today = Today;
            for (int i = 0; i < 366; i++)
            {
                DateOnly date = today.AddDays(-i);
                var tasks = TasksOn(plan, date).ToList();
                if (tasks.Count == 0) continue;

                bool allDone = tasks.All(t => plan.Completions.Contains(new TaskCompletion(t.Id, date)));
                if (allDone) streak++;
                else if (date != today) break;
            }
            return streak;
        }
    }
}
