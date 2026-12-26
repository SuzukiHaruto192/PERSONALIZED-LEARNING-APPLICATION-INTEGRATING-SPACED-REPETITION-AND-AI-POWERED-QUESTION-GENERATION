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
        public string ScoreText => !HasScore ? _model.NoScoreText : _model.Score.ToString("0.0", CultureInfo.InvariantCulture);
        public string CorrectText => _model.CorrectText;

        // Nhãn kỹ năng và màu tương ứng
        public string TypeBackground => SkillColors.Background(_model.Type.ToString());
        public string TypeForeground => SkillColors.Foreground(_model.Type.ToString());
        // Màu chuyển của ô điểm (chữ trắng): từ 8 (band: từ 7) xanh lá, từ 5 cam, dưới 5 đỏ; chưa có điểm thì xám
        public string ScoreGradient => !HasScore ? "#7486A3,#46556E"
            : _model.Score >= (_model.IsBand ? 7 : 8) ? "#2C9A5F,#145A34"
            : _model.Score >= 5 ? "#D9730A,#974206"
            : "#DB3030,#8E1616";
        // "Hôm nay · 8/10 câu", đề Writing đã chấm: "Hôm nay · band IELTS"
        public string WhenAndCorrectText
        {
            get
            {
                DateTime day = _model.CompletedAt.ToLocalTime().Date;
                string when = day == DateTime.Today ? "Hôm nay"
                    : day == DateTime.Today.AddDays(-1) ? "Hôm qua"
                    : day.ToString("dd/MM/yyyy", CultureInfo.InvariantCulture);
                string detail = HasScore && _model.IsBand ? "band IELTS" : CorrectText;
                return detail == "" ? when : $"{when} · {detail}";
            }
        }
        // Đề không đặt tên thì hiện chủ đề
        public string DisplayTitle => HasQuizTitle ? QuizTitle : TopicText;
        #endregion

        public ICommand OpenDetailCommand { get; }
    }
}
