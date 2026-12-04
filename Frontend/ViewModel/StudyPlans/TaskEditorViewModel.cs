using Frontend.Model;
using System.Collections.ObjectModel;
using System.Windows.Input;

namespace Frontend.ViewModel.StudyPlans
{
    // Nút tròn T2 … CN trong hộp thoại
    class DayToggleViewModel : BaseViewModel
    {
        private readonly Action _onChanged;

        public DayOfWeek Day { get; }
        public string ShortName => StudyDays.ShortName(Day);
        public string LongName => StudyDays.LongName(Day);

        public DayToggleViewModel(DayOfWeek day, bool isSelected, Action onChanged)
        {
            Day = day;
            _isSelected = isSelected;
            _onChanged = onChanged;
        }

        private bool _isSelected;
        public bool IsSelected
        {
            get => _isSelected;
            set { if (SetProperty(ref _isSelected, value)) _onChanged(); }
        }
    }

    // Hộp thoại thêm / chỉnh sửa việc cần làm
    class TaskEditorViewModel : BaseViewModel
    {
        private bool _hasTriedSave;

        public bool IsNew { get; }
        public string PlanTitle { get; }
        public string DialogTitle => IsNew ? "Thêm việc cần làm" : "Chỉnh sửa việc cần làm";
        public string SaveText => IsNew ? "Thêm việc" : "Lưu thay đổi";

        public ObservableCollection<DayToggleViewModel> Days { get; } = new();

        // Các mức thời lượng hay dùng
        public int[] QuickDurations { get; } = { 15, 30, 45, 60, 90 };

        public ICommand SaveCommand { get; }
        public ICommand CancelCommand { get; }
        public ICommand DeleteCommand { get; }
        public ICommand SelectEveryDayCommand { get; }
        public ICommand SelectWeekdaysCommand { get; }
        public ICommand SelectWeekendCommand { get; }
        public ICommand SetDurationCommand { get; }

        private string _title = "";
        public string Title
        {
            get => _title;
            set { if (SetProperty(ref _title, value) && _hasTriedSave) ValidateTitle(); }
        }

        private string _durationText = "30";
        public string DurationText
        {
            get => _durationText;
            set { if (SetProperty(ref _durationText, value) && _hasTriedSave) ValidateDuration(); }
        }

        public string DaysSummary => StudyDays.DescribeDays(SelectedDays);
        public IEnumerable<DayOfWeek> SelectedDays => Days.Where(d => d.IsSelected).Select(d => d.Day);
        public int DurationMinutes => int.TryParse(DurationText.Trim(), out int minutes) ? minutes : 0;

        #region Lỗi
        private string _titleError = "";
        public string TitleError { get => _titleError; set => SetProperty(ref _titleError, value); }

        private string _durationError = "";
        public string DurationError { get => _durationError; set => SetProperty(ref _durationError, value); }

        private string _daysError = "";
        public string DaysError { get => _daysError; set => SetProperty(ref _daysError, value); }
        #endregion

        public TaskEditorViewModel(string planTitle, StudyTask? existing, DayOfWeek? defaultDay,
                                   Action<TaskEditorViewModel> onSave, Action onCancel, Action? onDelete)
        {
            IsNew = existing == null;
            PlanTitle = planTitle;

            if (existing != null)
            {
                _title = existing.Title;
                _durationText = existing.DurationMinutes.ToString();
            }

            foreach (var day in StudyDays.WeekOrder)
            {
                bool selected = existing != null ? existing.Days.Contains(day) : day == defaultDay;
                Days.Add(new DayToggleViewModel(day, selected, OnDaysChanged));
            }

            SaveCommand = new RelayCommand(_ =>
            {
                _hasTriedSave = true;
                if (ValidateTitle() & ValidateDuration() & ValidateDays()) onSave(this);
            });
            CancelCommand = new RelayCommand(_ => onCancel());
            DeleteCommand = new RelayCommand(_ => onDelete?.Invoke(), _ => onDelete != null);

            SelectEveryDayCommand = new RelayCommand(_ => SelectDays(d => true));
            SelectWeekdaysCommand = new RelayCommand(_ => SelectDays(d => d != DayOfWeek.Saturday && d != DayOfWeek.Sunday));
            SelectWeekendCommand = new RelayCommand(_ => SelectDays(d => d == DayOfWeek.Saturday || d == DayOfWeek.Sunday));
            SetDurationCommand = new RelayCommand(p => DurationText = p?.ToString() ?? DurationText);
        }

        private void SelectDays(Func<DayOfWeek, bool> predicate)
        {
            foreach (var day in Days) day.IsSelected = predicate(day.Day);
        }

        private void OnDaysChanged()
        {
            OnPropertyChanged(nameof(DaysSummary));
            if (_hasTriedSave) ValidateDays();
        }

        private bool ValidateTitle()
        {
            string value = Title.Trim();
            if (value == "") TitleError = "Vui lòng nhập tên việc cần làm";
            else if (value.Length > 100) TitleError = "Tên việc tối đa 100 ký tự";
            else TitleError = "";
            return TitleError == "";
        }

        private bool ValidateDuration()
        {
            if (!int.TryParse(DurationText.Trim(), out int minutes)) DurationError = "Thời lượng phải là số phút, ví dụ 30";
            else if (minutes < 5 || minutes > 600) DurationError = "Thời lượng từ 5 đến 600 phút";
            else DurationError = "";
            return DurationError == "";
        }

        private bool ValidateDays()
        {
            DaysError = Days.Any(d => d.IsSelected) ? "" : "Chọn ít nhất một ngày trong tuần";
            return DaysError == "";
        }
    }
}
