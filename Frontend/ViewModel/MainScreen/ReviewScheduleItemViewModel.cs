using Frontend.DTO.Quiz;
using Frontend.ViewModel.StudyPlans;

namespace Frontend.ViewModel
{
    // Một chủ đề cần ôn trong "Lịch ôn tập 7 ngày tới" (GET /progress/schedule)
    class ReviewScheduleItemViewModel : BaseViewModel
    {
        public DateOnly Date { get; }
        public long? SkillId { get; }
        public long TopicId { get; }

        public string TopicName { get; }
        public string SkillName { get; }
        public string? Level { get; }
        public bool HasLevel => !string.IsNullOrWhiteSpace(Level);

        public bool IsDueToday { get; }

        // "Hôm nay", "Ngày mai", "Thứ 4 · 17/12"
        public string WhenText { get; }

        public ReviewScheduleItemViewModel(WeekScheduleDto dto, DateOnly today)
        {
            Date = dto.NextReviewDate;
            var due = dto.DueTopicProgressResponse;
            SkillId = due?.Skill?.Id;
            TopicId = due?.Topic?.Id ?? 0;

            var topic = due?.Topic;
            TopicName = topic == null ? "" : string.IsNullOrWhiteSpace(topic.NameVi) ? topic.NameEn : topic.NameVi;
            SkillName = due?.Skill?.Name ?? "";
            Level = topic?.CefrLevel ?? topic?.Level;

            IsDueToday = Date <= today;
            WhenText = Date <= today ? "Hôm nay"
                : Date == today.AddDays(1) ? "Ngày mai"
                : $"{StudyDays.LongName(Date.DayOfWeek)} · {StudyDays.FormatDate(Date, "dd/MM")}";
        }
    }
}
