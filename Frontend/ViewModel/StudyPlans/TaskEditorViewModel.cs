using Frontend.DTO;
using Frontend.DTO.StudyPlans;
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

    // Hộp thoại thêm việc cần làm (chỉnh sửa, xóa: chờ backend có API)
    class TaskEditorViewModel : BaseViewModel
    {
        private bool _hasTriedSave;
        private readonly DateOnly _startDate;
        private readonly DateOnly _endDate;

        public string PlanTitle { get; }
        public string DialogTitle => "Thêm việc cần làm";
        public string SaveText => IsSaving ? "Đang lưu…" : "Thêm việc";

        // Chỉ gồm các thứ còn lại của tuần đang xem: thứ 7 thì còn T7, CN; thứ 3 thì còn T3 … CN
        public ObservableCollection<DayToggleViewModel> Days { get; } = new();
        public bool HasWeekdays => Days.Any(d => d.Day != DayOfWeek.Saturday && d.Day != DayOfWeek.Sunday);
        public bool HasWeekend => Days.Any(d => d.Day == DayOfWeek.Saturday || d.Day == DayOfWeek.Sunday);

        public string WeekText
        {
            get
            {
                DateOnly monday = StudyDays.StartOfWeek(_startDate);
                return $"Chỉ thêm cho tuần {StudyDays.FormatDate(monday, "dd/MM")} – {StudyDays.FormatDate(monday.AddDays(6), "dd/MM/yyyy")}, không lặp lại ở tuần khác";
            }
        }

        // Các mức thời lượng hay dùng
        public int[] QuickDurations { get; } = { 15, 30, 45, 60, 90 };

        public ICommand SaveCommand { get; }
        public ICommand CancelCommand { get; }
        public ICommand SelectEveryDayCommand { get; }
        public ICommand SelectWeekdaysCommand { get; }
        public ICommand SelectWeekendCommand { get; }
        public ICommand SetDurationCommand { get; }

        private bool _isSaving;
        public bool IsSaving
        {
            get => _isSaving;
            private set { if (SetProperty(ref _isSaving, value)) OnPropertyChanged(nameof(SaveText)); }
        }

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

        // Lỗi chung khi lưu (mất mạng, lỗi máy chủ, …)
        private string _saveError = "";
        public string SaveError { get => _saveError; private set => SetProperty(ref _saveError, value); }
        #endregion

        // onSave gọi API, xong thì tự đóng hộp thoại; lỗi thì báo lại qua ShowServerError
        // dates: các ngày của tuần đang xem còn thêm việc được, tăng dần, ít nhất một ngày
        public TaskEditorViewModel(string planTitle, IReadOnlyList<DateOnly> dates, DayOfWeek? defaultDay,
                                   Func<StudyTaskRequest, Task> onSave, Action onCancel)
        {
            PlanTitle = planTitle;
            _startDate = dates[0];
            _endDate = dates[^1];

            foreach (var date in dates)
                Days.Add(new DayToggleViewModel(date.DayOfWeek, date.DayOfWeek == defaultDay || dates.Count == 1, OnDaysChanged));

            SaveCommand = new RelayCommand(async _ =>
            {
                _hasTriedSave = true;
                SaveError = "";
                if (!(ValidateTitle() & ValidateDuration() & ValidateDays())) return;

                IsSaving = true;
                try { await onSave(ToRequest()); }
                finally
                {
                    IsSaving = false;
                    CommandManager.InvalidateRequerySuggested();
                }
            }, _ => !IsSaving);
            CancelCommand = new RelayCommand(_ => onCancel(), _ => !IsSaving);

            SelectEveryDayCommand = new RelayCommand(_ => SelectDays(d => true));
            SelectWeekdaysCommand = new RelayCommand(_ => SelectDays(d => d != DayOfWeek.Saturday && d != DayOfWeek.Sunday));
            SelectWeekendCommand = new RelayCommand(_ => SelectDays(d => d == DayOfWeek.Saturday || d == DayOfWeek.Sunday));
            SetDurationCommand = new RelayCommand(p => DurationText = p?.ToString() ?? DurationText);
        }

        // Các buổi học chỉ nằm trong tuần đang xem
        private StudyTaskRequest ToRequest()
            => StudyPlanMapper.ToTaskRequest(Title, DurationMinutes, SelectedDays, _startDate, _endDate);

        public void ShowServerError<T>(APIResponse<T> result)
        {
            TitleError = result.GetFieldError("title");
            DurationError = result.GetFieldError("durationMinutes");
            DaysError = result.GetFieldError("daysOfWeek");
            if (DaysError == "") DaysError = result.GetFieldError("savedDates");

            bool shownOnField = TitleError != "" || DurationError != "" || DaysError != "";
            SaveError = shownOnField ? "" : StudyPlanViewModel.MessageOf(result, "Không thêm được việc cần làm.");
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
