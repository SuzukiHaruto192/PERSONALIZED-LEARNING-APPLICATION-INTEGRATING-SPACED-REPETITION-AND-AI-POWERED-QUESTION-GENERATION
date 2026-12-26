using Frontend.ViewModel.StudyPlans;

namespace Frontend.ViewModel
{
    // Một việc trong thẻ "Việc cần làm hôm nay", lấy từ các lịch học đang áp dụng
    class TodayTaskItemViewModel : BaseViewModel
    {
        private readonly Action<TodayTaskItemViewModel> _onToggle;

        public long TaskId { get; }
        public DateOnly Date { get; }
        public string Title { get; }
        public string DetailText { get; }       // "30 phút · IELTS 7.0"

        public TodayTaskItemViewModel(long taskId, DateOnly date, string title, int minutes, string planTitle, bool isDone,
                                      Action<TodayTaskItemViewModel> onToggle)
        {
            TaskId = taskId;
            Date = date;
            Title = title;
            DetailText = $"{StudyDays.FormatMinutes(minutes)} · {planTitle}";
            _isDone = isDone;
            _onToggle = onToggle;
        }

        // MainScreenViewModel gọi API rồi đặt lại bằng SetDone
        private bool _isDone;
        public bool IsDone
        {
            get => _isDone;
            set { if (value != _isDone) _onToggle(this); OnPropertyChanged(); }
        }

        public void SetDone(bool value)
        {
            _isDone = value;
            OnPropertyChanged(nameof(IsDone));
        }

        // API tick đảo trạng thái nên khoá ô trong lúc chờ
        private bool _isSaving;
        public bool IsSaving { get => _isSaving; set => SetProperty(ref _isSaving, value); }
    }
}
