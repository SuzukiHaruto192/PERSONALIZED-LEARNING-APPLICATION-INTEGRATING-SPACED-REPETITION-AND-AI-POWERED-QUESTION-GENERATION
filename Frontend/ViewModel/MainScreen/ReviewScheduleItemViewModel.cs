using Frontend.DTO.Quiz;
using Frontend.ViewModel.StudyPlans;

namespace Frontend.ViewModel
{
    // Một chủ đề cần ôn trong "Lịch ôn tập 7 ngày tới" (GET /progress/schedule, quá hạn thì từ /progress/due)
    class ReviewScheduleItemViewModel : BaseViewModel
    {
        public DateOnly Date { get; }
        public long? SkillId { get; }
        public long TopicId { get; }

        public string TopicName { get; }
        public string SkillName { get; }
        public string? Level { get; }
        public bool HasLevel => !string.IsNullOrWhiteSpace(Level);

        public bool IsDueToday { get; }         // đến hạn hôm nay hoặc đã quá hạn
        public bool IsOverdue { get; }

        // "Quá hạn 3 ngày", "Hôm nay", "Ngày mai", "Thứ 4 · 17/12"
        public string WhenText { get; }

        public string DetailText => string.Join(" · ", new[] { SkillName, Level }.Where(s => !string.IsNullOrWhiteSpace(s)));
        public string SkillGradient => SkillColors.Gradient(SkillName);
        public string SkillGlyph => SkillColors.Glyph(SkillName);

        // Ô ngày kiểu tờ lịch: "T3" / "29"
        public string DayName => StudyDays.ShortName(Date.DayOfWeek);
        public string DayNumber => Date.Day.ToString();
        // "Reading · Ngày mai", "Listening · Còn 3 ngày"
        public string UpcomingText { get; }

        public ReviewScheduleItemViewModel(DueTopicDto? due, DateOnly date, DateOnly today)
        {
            Date = date;
            SkillId = due?.Skill?.Id;
            TopicId = due?.Topic?.Id ?? 0;

            var topic = due?.Topic;
            TopicName = topic == null ? "" : string.IsNullOrWhiteSpace(topic.NameVi) ? topic.NameEn : topic.NameVi;
            SkillName = due?.Skill?.Name ?? "";
            Level = topic?.CefrLevel ?? topic?.Level;

            int days = Date.DayNumber - today.DayNumber;
            UpcomingText = $"{SkillName} · {(days == 1 ? "Ngày mai" : $"Còn {days} ngày")}";

            IsOverdue = Date < today;
            IsDueToday = Date <= today;
            WhenText = IsOverdue ? $"Quá hạn {today.DayNumber - Date.DayNumber} ngày"
                : Date == today ? "Hôm nay"
                : Date == today.AddDays(1) ? "Ngày mai"
                : $"{StudyDays.LongName(Date.DayOfWeek)} · {StudyDays.FormatDate(Date, "dd/MM")}";
        }
    }
}
