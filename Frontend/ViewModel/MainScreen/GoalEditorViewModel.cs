using Frontend.DTO;
using Frontend.DTO.User;
using System.Globalization;
using System.Windows.Input;

namespace Frontend.ViewModel
{
    // Hộp thoại đặt / sửa mục tiêu ở Màn hình chính
    class GoalEditorViewModel : BaseViewModel
    {
        private bool _hasTriedSave;
        private readonly DateTime? _originalDate;

        public string DialogTitle { get; }
        public string SaveText => IsSaving ? "Đang lưu…" : "Lưu mục tiêu";
        // Điểm hiện tại để người dùng chọn mục tiêu cho sát
        public string CurrentScoreHint { get; }

        public ICommand SaveCommand { get; }
        public ICommand CancelCommand { get; }
        public ICommand ClearDateCommand { get; }

        private string _scoreText;
        public string ScoreText
        {
            get => _scoreText;
            set { if (SetProperty(ref _scoreText, value) && _hasTriedSave) ValidateScore(); }
        }

        public DateTime MinDate { get; }

        private DateTime? _targetDate;
        public DateTime? TargetDate
        {
            get => _targetDate;
            set
            {
                if (!SetProperty(ref _targetDate, value)) return;
                OnPropertyChanged(nameof(HasDate));
                if (_hasTriedSave) ValidateDate();
            }
        }
        public bool HasDate => TargetDate != null;

        private bool _isSaving;
        public bool IsSaving
        {
            get => _isSaving;
            private set { if (SetProperty(ref _isSaving, value)) OnPropertyChanged(nameof(SaveText)); }
        }

        private string _scoreError = "";
        public string ScoreError { get => _scoreError; private set => SetProperty(ref _scoreError, value); }

        private string _dateError = "";
        public string DateError { get => _dateError; private set => SetProperty(ref _dateError, value); }

        private string _saveError = "";
        public string SaveError { get => _saveError; private set => SetProperty(ref _saveError, value); }

        // onSave gọi API, xong thì tự đóng hộp thoại; lỗi thì báo lại qua ShowServerError
        public GoalEditorViewModel(UserResponse user, Func<GoalRequest, Task> onSave, Action onCancel)
        {
            DialogTitle = user.TargetScore == null ? "Đặt mục tiêu" : "Sửa mục tiêu";
            CurrentScoreHint = user.CurrentScore is decimal current
                ? $"Điểm hiện tại của bạn là {FormatScore(current)}/10."
                : "Bạn chưa làm bài nào nên chưa có điểm hiện tại.";
            _scoreText = user.TargetScore is decimal target ? FormatScore(target) : "";
            _originalDate = _targetDate = user.TargetDate?.ToDateTime(TimeOnly.MinValue);
            // Hạn cũ đã qua vẫn phải nằm trong khoảng chọn được để giữ nguyên
            MinDate = _originalDate < DateTime.Today ? _originalDate.Value : DateTime.Today;

            SaveCommand = new RelayCommand(async _ =>
            {
                _hasTriedSave = true;
                SaveError = "";
                if (!(ValidateScore() & ValidateDate())) return;

                TryParseScore(ScoreText, out decimal score);
                IsSaving = true;
                try
                {
                    await onSave(new GoalRequest
                    {
                        TargetScore = score,
                        TargetDate = TargetDate is DateTime date ? DateOnly.FromDateTime(date) : null
                    });
                }
                finally
                {
                    IsSaving = false;
                    CommandManager.InvalidateRequerySuggested();
                }
            }, _ => !IsSaving);
            CancelCommand = new RelayCommand(_ => onCancel(), _ => !IsSaving);
            ClearDateCommand = new RelayCommand(_ => TargetDate = null);
        }

        public void ShowServerError<T>(APIResponse<T> result)
        {
            ScoreError = result.GetFieldError("targetScore");
            DateError = result.Code == ErrorCodes.TargetDateInPast ? result.Message : result.GetFieldError("targetDate");
            SaveError = ScoreError != "" || DateError != "" ? ""
                : string.IsNullOrWhiteSpace(result.Message) ? "Không lưu được mục tiêu." : result.Message;
        }

        private bool ValidateScore()
        {
            if (ScoreText.Trim() == "") ScoreError = "Vui lòng nhập điểm mục tiêu";
            else if (!TryParseScore(ScoreText, out decimal score)) ScoreError = "Điểm phải là một số, ví dụ 8.5";
            else if (score <= 0 || score > 10) ScoreError = "Điểm mục tiêu phải lớn hơn 0 và tối đa 10";
            else if (decimal.Round(score, 2) != score) ScoreError = "Điểm chỉ được có tối đa 2 chữ số thập phân";
            else ScoreError = "";
            return ScoreError == "";
        }

        private bool ValidateDate()
        {
            bool valid = TargetDate == null || TargetDate.Value.Date == _originalDate || TargetDate.Value.Date >= DateTime.Today;
            DateError = valid ? "" : "Hạn đạt mục tiêu không được trước hôm nay";
            return valid;
        }

        // Chấp nhận cả "6.5" và "6,5"
        private static bool TryParseScore(string text, out decimal score)
            => decimal.TryParse(text.Trim().Replace(',', '.'), NumberStyles.AllowDecimalPoint | NumberStyles.AllowLeadingSign,
                                CultureInfo.InvariantCulture, out score);

        public static string FormatScore(decimal score) => score.ToString("0.0#", CultureInfo.InvariantCulture);
    }
}
