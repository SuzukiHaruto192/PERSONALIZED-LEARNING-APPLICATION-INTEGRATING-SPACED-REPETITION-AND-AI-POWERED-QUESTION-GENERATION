using Frontend.Model;
using System.Globalization;
using System.Windows.Input;

namespace Frontend.ViewModel
{
    class TestResultItemViewModel : BaseViewModel
    {
        private readonly TestResult _model;

        public TestResultItemViewModel(TestResult model, Action<TestResult>? openDetail = null)
        {
            _model = model;
            OpenDetailCommand = new RelayCommand(_ => openDetail?.Invoke(_model), _ => openDetail != null && _model.QuizId != 0);
        }

        #region Properties
        public TestResult Model => _model;
        public TestType Type => _model.Type;
        public string Topic => _model.Topic;
        public string QuizTitle => _model.QuizTitle;
        public bool HasQuizTitle => !string.IsNullOrWhiteSpace(_model.QuizTitle);
        public string TopicText => string.IsNullOrWhiteSpace(_model.Topic) ? "Chủ đề tự do" : _model.Topic;
        public string CompletedAt => _model.CompletedAt.ToLocalTime().ToString("dd/MM/yyyy");
        public string CompletedAtFull => _model.CompletedAt.ToLocalTime().ToString("HH:mm · dd/MM/yyyy");
        public string DurationSeconds => _model.DurationSeconds < 0
            ? "—"
            : TimeSpan.FromSeconds(_model.DurationSeconds).ToString(@"hh\:mm\:ss");
        public double Score => _model.Score;
        public bool HasScore => _model.HasScore;
        public string ScoreUnit => !HasScore ? "" : _model.IsBand ? " band" : " /10";
        public string ScoreText => !HasScore ? _model.NoScoreText : _model.Score.ToString("0.0", CultureInfo.InvariantCulture);
        public string CorrectText => _model.CorrectText;
        public bool HasCorrectText => CorrectText != "";

        // Nhãn kỹ năng và màu tương ứng
        public string TypeIcon => _model.Type switch { TestType.Listening => "🎧", TestType.Reading => "📖", TestType.Writing => "📝", _ => "✍" };
        public string TypeBackground => _model.Type switch { TestType.Listening => "#E6EEFB", TestType.Reading => "#E3F6EA", TestType.Writing => "#FFF4DC", _ => "#F0E9FB" };
        public string TypeForeground => _model.Type switch { TestType.Listening => "#0B3A82", TestType.Reading => "#1E7B45", TestType.Writing => "#8A5A00", _ => "#5B3A9E" };
        // Màu điểm: từ 8 xanh lá, từ 5 xanh dương, dưới 5 đỏ (band: 7 và 5)
        public string ScoreForeground => !HasScore ? "#8A5A00" : _model.Score >= (_model.IsBand ? 7 : 8) ? "#1E7B45" : _model.Score >= 5 ? "#0B3A82" : "#B3261E";
        #endregion

        public ICommand OpenDetailCommand { get; }
    }
}
