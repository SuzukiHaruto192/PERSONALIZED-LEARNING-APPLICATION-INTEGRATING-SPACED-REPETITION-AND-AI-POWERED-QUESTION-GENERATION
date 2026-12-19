using Frontend.DTO.Quiz;

namespace Frontend.ViewModel.MyQuizzes
{
    // Một dòng trong danh sách "Quiz của tôi"
    class QuizItemViewModel : BaseViewModel
    {
        public QuizDto Quiz { get; }

        public QuizItemViewModel(QuizDto quiz) => Quiz = quiz;

        public long Id => Quiz.Id;
        public string Title => string.IsNullOrWhiteSpace(Quiz.Title) ? "(Chưa đặt tên)" : Quiz.Title;
        public string SkillName => Quiz.Skill?.Name ?? "";
        public string SkillCode => Quiz.Skill?.Code ?? "";

        public string SkillIcon => SkillCode switch
        {
            "LISTENING" => "🎧",
            "READING" => "📖",
            "GRAMMAR" => "✏",
            _ => "📝"
        };

        public string TopicText => Quiz.Topic?.Name ?? Quiz.CustomTopic ?? "Không rõ chủ đề";
        public string? FormatName => Quiz.Format?.Name;
        public bool HasFormat => !string.IsNullOrWhiteSpace(FormatName);

        public string DifficultyText => Quiz.Difficulty is short d ? $"Độ khó {d}/5" : "";
        public string QuestionText => $"{Quiz.QuestionCount} câu";
        public string CreatedText => Quiz.CreatedAt is DateTimeOffset t
            ? t.ToLocalTime().ToString("HH:mm · dd/MM/yyyy")
            : "";

        public string Status => Quiz.Status;
        public bool IsReady => Status == QuizDto.Ready;
        public bool IsGenerating => Status == QuizDto.Generating;
        public bool IsFailed => Status == QuizDto.Failed;

        public string StatusText => Status switch
        {
            QuizDto.Ready => "Sẵn sàng",
            QuizDto.Generating => "AI đang tạo…",
            QuizDto.Failed => "Tạo lỗi",
            _ => Status
        };

        // Đang tạo thì backend không cho xoá
        public bool CanDelete => !IsGenerating;

        private bool _isBusy;
        public bool IsBusy { get => _isBusy; set => SetProperty(ref _isBusy, value); }
    }
}
