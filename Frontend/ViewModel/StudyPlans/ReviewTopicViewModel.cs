using Frontend.DTO.Quiz;

namespace Frontend.ViewModel.StudyPlans
{
    // Một chủ đề cần ôn trong lưới tuần. Ngày ôn do hệ thống tính từ kết quả làm bài nên chỉ xem và luyện,
    // không tick / xóa được và không tính vào tiến độ của lịch học.
    class ReviewTopicViewModel
    {
        public long? SkillId { get; }
        public long TopicId { get; }
        public string TopicName { get; }
        public string DetailText { get; }       // "Reading · B1"

        public bool IsOverdue { get; }
        public string OverdueText { get; }
        public string PracticeText { get; }

        // date: cột ngày hiện chủ đề này (chủ đề quá hạn nằm ở cột hôm nay)
        public ReviewTopicViewModel(DueTopicDto due, TopicDto topic, DateOnly date)
        {
            SkillId = due.Skill?.Id;
            TopicId = topic.Id;
            TopicName = string.IsNullOrWhiteSpace(topic.NameVi) ? topic.NameEn : topic.NameVi;

            string? level = topic.CefrLevel ?? topic.Level;
            DetailText = string.Join(" · ", new[] { due.Skill?.Name, level }.Where(s => !string.IsNullOrWhiteSpace(s)));

            IsOverdue = due.OverdueDays > 0;
            OverdueText = IsOverdue ? $"Quá hạn {due.OverdueDays} ngày" : "";
            PracticeText = date <= StudyDays.Today ? "Luyện ngay" : "Luyện trước";
        }
    }
}
