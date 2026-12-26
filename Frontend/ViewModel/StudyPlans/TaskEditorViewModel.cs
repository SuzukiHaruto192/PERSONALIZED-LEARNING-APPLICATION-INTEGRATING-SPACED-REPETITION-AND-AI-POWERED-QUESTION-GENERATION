using Frontend.DTO;
using Frontend.DTO.StudyPlans;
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

    // Hộp thoại thêm / sửa việc cần làm: học trong một tuần, hoặc lặp lại hằng tuần đến khi lịch kết thúc
    class TaskEditorViewModel : BaseViewModel
    {
        private bool _hasTriedSave;
        private readonly StudyPlan _plan;
        private readonly StudyTask? _task;              // null: thêm mới

        private readonly DateOnly _weekStart;           // thứ 2 của tuần đang xem
        private readonly List<DateOnly> _weekDates;     // các ngày của tuần đó còn xếp được
        private readonly DateOnly _repeatStart;         // lặp lại thì xếp từ ngày này đến hết lịch

        // Các thứ đang chọn, nhớ cả thứ đang bị ẩn khi bật / tắt lặp lại
        private readonly HashSet<DayOfWeek> _selected = new();
        private bool _isRebuildingDays;

        // Lúc mở form sửa: không đổi gì về ngày học thì giữ nguyên các ngày đã lưu (kể cả ngày đã xóa lẻ)
        private readonly bool _originalRepeating;
        private readonly HashSet<DayOfWeek> _originalDays = new();

        public bool IsEditing => _task != null;
        public string PlanTitle => _plan.Title;
        public string DialogTitle => IsEditing ? "Sửa việc cần làm" : "Thêm việc cần làm";
        public string SaveText => IsSaving ? "Đang lưu…" : IsEditing ? "Lưu thay đổi" : "Thêm việc";

        // Chỉ gồm các thứ còn ngày để xếp: không lặp lại thì là phần còn lại của tuần đang xem
        public ObservableCollection<DayToggleViewModel> Days { get; } = new();
        public bool HasDays => Days.Count > 0;
        public bool HasWeekdays => Days.Any(d => d.Day != DayOfWeek.Saturday && d.Day != DayOfWeek.Sunday);
        public bool HasWeekend => Days.Any(d => d.Day == DayOfWeek.Saturday || d.Day == DayOfWeek.Sunday);

        #region Lặp lại hằng tuần
        private bool _isRepeating;
        public bool IsRepeating
        {
            get => _isRepeating;
            set
            {
                if (!SetProperty(ref _isRepeating, value)) return;
                RebuildDays();
                if (_hasTriedSave) ValidateDays();
            }
        }

        // Lịch kết thúc ngay trong tuần đang xem thì không có tuần nào để lặp
        public bool CanRepeat => _originalRepeating
            || (_plan.EndDate >= StudyDays.Today && _plan.EndDate > _weekStart.AddDays(6));

        private IEnumerable<DateOnly> RangeDates
        {
            get
            {
                if (!IsRepeating) return _weekDates;
                int count = Math.Max(0, _plan.EndDate.DayNumber - _repeatStart.DayNumber + 1);
                return Enumerable.Range(0, count).Select(_repeatStart.AddDays);
            }
        }

        private IEnumerable<DateOnly> SelectedDates
        {
            get
            {
                var days = SelectedDays.ToHashSet();
                return RangeDates.Where(d => days.Contains(d.DayOfWeek));
            }
        }

        private bool IsScheduleChanged => !IsEditing || IsRepeating != _originalRepeating || !_originalDays.SetEquals(SelectedDays);

        // Sửa ngày học thì các buổi đã qua hoặc đã hoàn thành vẫn được giữ
        private IEnumerable<DateOnly> KeptDates => _task == null
            ? Enumerable.Empty<DateOnly>()
            : _task.Dates.Where(d => d < StudyDays.Today || _plan.Completions.Contains(new TaskCompletion(_task.Id, d)));

        // Dòng giải thích các buổi học sẽ được xếp ở đâu
        public string ScopeText
        {
            get
            {
                if (!IsScheduleChanged) return $"Việc này có {_task!.Dates.Count} buổi. Không đổi ngày học thì các buổi giữ nguyên.";

                string text;
                if (IsRepeating)
                    text = $"Lặp lại hằng tuần từ {StudyDays.FormatDate(_repeatStart, "dd/MM")} đến hết {StudyDays.FormatDate(_plan.EndDate, "dd/MM/yyyy")} · {SelectedDates.Count()} buổi.";
                else if (_weekDates.Count == 0)
                    text = "Tuần đang xem không còn ngày nào để xếp.";
                else
                    text = $"Chỉ học trong tuần {StudyDays.FormatDate(_weekStart, "dd/MM")} – {StudyDays.FormatDate(_weekStart.AddDays(6), "dd/MM/yyyy")}, không lặp lại.";

                if (!IsEditing) return text;
                if (!IsRepeating && _originalRepeating) text += " Các buổi sắp tới ở tuần khác sẽ bị bỏ.";
                return text + " Các buổi đã qua hoặc đã hoàn thành vẫn được giữ.";
            }
        }

        private void RebuildDays()
        {
            var available = RangeDates.Take(7).Select(d => d.DayOfWeek).ToHashSet();
            _isRebuildingDays = true;
            Days.Clear();
            foreach (var day in StudyDays.WeekOrder.Where(available.Contains))
                Days.Add(new DayToggleViewModel(day, _selected.Contains(day), OnDaysChanged));
            _isRebuildingDays = false;

            OnPropertyChanged(nameof(HasDays));
            OnPropertyChanged(nameof(HasWeekdays));
            OnPropertyChanged(nameof(HasWeekend));
            OnPropertyChanged(nameof(DaysSummary));
            OnPropertyChanged(nameof(ScopeText));
        }
        #endregion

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
        // task = null là thêm mới (tuần weekStart phải còn ít nhất một ngày xếp được), khác null là sửa việc đó
        public TaskEditorViewModel(StudyPlan plan, StudyTask? task, DateOnly weekStart, DayOfWeek? defaultDay,
                                   Func<StudyTaskRequest, Task> onSave, Action onCancel)
        {
            _plan = plan;
            _task = task;
            _weekStart = weekStart;
            _weekDates = StudyDays.AddableDates(weekStart, StudyDays.Today, plan.EndDate).ToList();

            if (task == null)
            {
                _repeatStart = _weekDates[0];
                if (_weekDates.Count == 1) _selected.Add(_weekDates[0].DayOfWeek);
                else if (defaultDay != null) _selected.Add(defaultDay.Value);
            }
            else
            {
                _title = task.Title;
                _durationText = task.DurationMinutes.ToString();

                DateOnly first = task.Dates.Min(), last = task.Dates.Max();
                _repeatStart = first > StudyDays.Today ? first : StudyDays.Today;
                // Có buổi ở nhiều tuần thì coi là việc lặp lại
                _isRepeating = _originalRepeating = StudyDays.StartOfWeek(first) != StudyDays.StartOfWeek(last);
                _selected.UnionWith(_isRepeating ? task.Days : _weekDates.Where(task.Dates.Contains).Select(d => d.DayOfWeek));
            }
            RebuildDays();
            _originalDays.UnionWith(SelectedDays);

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

        private StudyTaskRequest ToRequest() => IsScheduleChanged
            ? StudyPlanMapper.ToTaskRequest(Title, DurationMinutes, SelectedDays, KeptDates.Concat(SelectedDates))
            : StudyPlanMapper.ToTaskRequest(Title, DurationMinutes, _task!.Days, _task.Dates);

        public void ShowServerError<T>(APIResponse<T> result)
        {
            TitleError = result.GetFieldError("title");
            DurationError = result.GetFieldError("durationMinutes");
            DaysError = result.GetFieldError("daysOfWeek");
            if (DaysError == "") DaysError = result.GetFieldError("savedDates");

            bool shownOnField = TitleError != "" || DurationError != "" || DaysError != "";
            SaveError = shownOnField ? "" : StudyPlanViewModel.MessageOf(result, "Không lưu được việc cần làm.");
        }

        private void SelectDays(Func<DayOfWeek, bool> predicate)
        {
            foreach (var day in Days) day.IsSelected = predicate(day.Day);
        }

        private void OnDaysChanged()
        {
            if (_isRebuildingDays) return;
            foreach (var day in Days)
            {
                if (day.IsSelected) _selected.Add(day.Day);
                else _selected.Remove(day.Day);
            }
            OnPropertyChanged(nameof(DaysSummary));
            OnPropertyChanged(nameof(ScopeText));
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
            // Sửa mà không đụng tới ngày học thì không cần chọn lại
            DaysError = !IsScheduleChanged || SelectedDays.Any() ? "" : "Chọn ít nhất một ngày trong tuần";
            return DaysError == "";
        }
    }
}
