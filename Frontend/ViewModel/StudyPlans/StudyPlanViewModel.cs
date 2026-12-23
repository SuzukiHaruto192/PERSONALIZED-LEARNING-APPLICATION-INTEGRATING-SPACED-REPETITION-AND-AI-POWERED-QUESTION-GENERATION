using Frontend.DTO;
using Frontend.DTO.StudyPlans;
using Frontend.Model;
using System.Collections.ObjectModel;
using System.Windows;
using System.Windows.Input;

namespace Frontend.ViewModel.StudyPlans
{
    // Trang "Lịch học của tôi": danh sách lịch học bên trái, lưới việc cần làm theo tuần bên phải.
    // Mọi thao tác đều gọi StudyPlanApi, máy chủ nhận rồi mới đổi trên màn hình (riêng ô tick hiện ngay).
    class StudyPlanViewModel : BaseViewModel
    {
        // Việc đang chờ máy chủ (tick hoặc xóa): API tick đảo trạng thái nên không được gửi lần hai khi lần đầu chưa xong
        private readonly HashSet<TaskCompletion> _pendingChanges = new();
        // Lịch đang chờ xóa hoặc đã xóa: khoá nút, và dữ liệu tải từ trước đó không được thêm lịch trở lại
        private readonly HashSet<long> _deletedPlanIds = new();
        // Tăng mỗi khi tick / thêm việc / xóa việc / tạo, sửa, xóa lịch xong: dữ liệu tải từ trước đó đã cũ, không được ghi đè lên
        private int _changeVersion;

        #region Danh sách lịch học
        public ObservableCollection<StudyPlanItemViewModel> Plans { get; } = new();


        private StudyPlanItemViewModel? _selectedPlan;
        public StudyPlanItemViewModel? SelectedPlan
        {
            get => _selectedPlan;
            set
            {
                if (SetProperty(ref _selectedPlan, value))
                {
                    OnPropertyChanged(nameof(HasSelectedPlan));
                    OnPropertyChanged(nameof(ShowPrompt));
                    RebuildWeek();
                }
            }
        }

        public bool HasSelectedPlan => SelectedPlan != null;
        #endregion

        #region Trạng thái tải
        private bool _isLoading;
        public bool IsLoading
        {
            get => _isLoading;
            private set { if (SetProperty(ref _isLoading, value)) NotifyState(); }
        }

        private string _error = "";
        public string Error
        {
            get => _error;
            private set { if (SetProperty(ref _error, value)) NotifyState(); }
        }

        public bool HasError => Error != "";
        public bool IsEmpty => !IsLoading && !HasError && Plans.Count == 0;
        public bool ShowLoading => IsLoading && Plans.Count == 0;
        public bool ShowPrompt => !HasSelectedPlan && !ShowLoading;

        private void NotifyState()
        {
            OnPropertyChanged(nameof(HasError));
            OnPropertyChanged(nameof(IsEmpty));
            OnPropertyChanged(nameof(ShowLoading));
            OnPropertyChanged(nameof(ShowPrompt));
        }
        #endregion

        #region Tuần đang xem
        private DateOnly _weekStart = StudyDays.StartOfWeek(StudyDays.Today);
        public DateOnly WeekStart
        {
            get => _weekStart;
            private set
            {
                if (SetProperty(ref _weekStart, value))
                {
                    OnPropertyChanged(nameof(WeekLabel));
                    OnPropertyChanged(nameof(IsCurrentWeek));
                    RebuildWeek();
                }
            }
        }

        public string WeekLabel =>
            $"{StudyDays.FormatDate(WeekStart, "dd/MM")} – {StudyDays.FormatDate(WeekStart.AddDays(6), "dd/MM/yyyy")}";

        public bool IsCurrentWeek => WeekStart == StudyDays.StartOfWeek(StudyDays.Today);

        public ObservableCollection<DayColumnViewModel> Days { get; } = new();
        #endregion

        #region Thống kê tuần
        private double _weekProgress;
        public double WeekProgress { get => _weekProgress; private set => SetProperty(ref _weekProgress, value); }

        private string _weekProgressText = "0%";
        public string WeekProgressText { get => _weekProgressText; private set => SetProperty(ref _weekProgressText, value); }

        private string _weekDoneText = "";
        public string WeekDoneText { get => _weekDoneText; private set => SetProperty(ref _weekDoneText, value); }

        private string _weekMinutesText = "";
        public string WeekMinutesText { get => _weekMinutesText; private set => SetProperty(ref _weekMinutesText, value); }

        private int _streak;
        public int Streak { get => _streak; private set => SetProperty(ref _streak, value); }

        private bool _hasTasks;
        public bool HasTasks { get => _hasTasks; private set => SetProperty(ref _hasTasks, value); }
        #endregion

        #region Hộp thoại (PlanEditorViewModel / TaskEditorViewModel, null = đóng)
        private object? _dialog;
        public object? Dialog
        {
            get => _dialog;
            private set { if (SetProperty(ref _dialog, value)) OnPropertyChanged(nameof(IsDialogOpen)); }
        }

        public bool IsDialogOpen => Dialog != null;
        #endregion

        #region Commands
        public ICommand CreatePlanCommand { get; }
        public ICommand EditPlanCommand { get; }
        public ICommand DeletePlanCommand { get; }
        public ICommand AddTaskCommand { get; }       // tham số: DayColumnViewModel (chọn sẵn ngày) hoặc null
        public ICommand DeleteTaskCommand { get; }    // tham số: TaskOccurrenceViewModel
        public ICommand ReloadCommand { get; }
        public ICommand PreviousWeekCommand { get; }
        public ICommand NextWeekCommand { get; }
        public ICommand CurrentWeekCommand { get; }
        #endregion

        public StudyPlanViewModel()
        {
            CreatePlanCommand = new RelayCommand(_ => OpenPlanEditor());
            EditPlanCommand = new RelayCommand(_ => OpenPlanEditorForEdit(), _ => CanChangePlan());
            DeletePlanCommand = new RelayCommand(async _ => await DeletePlanAsync(), _ => CanChangePlan());
            AddTaskCommand = new RelayCommand(p => OpenTaskEditor((p as DayColumnViewModel)?.Date.DayOfWeek),
                                              _ => AddableDates().Any());
            DeleteTaskCommand = new RelayCommand(
                async p => { if (p is TaskOccurrenceViewModel occurrence) await DeleteTaskDayAsync(occurrence); },
                p => p is TaskOccurrenceViewModel o && !_pendingChanges.Contains(new TaskCompletion(o.Task.Id, o.Date)));
            ReloadCommand = new RelayCommand(async _ => await LoadAsync(), _ => !IsLoading);
            PreviousWeekCommand = new RelayCommand(_ => WeekStart = WeekStart.AddDays(-7));
            NextWeekCommand = new RelayCommand(_ => WeekStart = WeekStart.AddDays(7));
            CurrentWeekCommand = new RelayCommand(_ => WeekStart = StudyDays.StartOfWeek(StudyDays.Today),
                                                  _ => !IsCurrentWeek);

            Plans.CollectionChanged += (_, _) => NotifyState();
        }

        #region Tải dữ liệu
        // Gọi mỗi lần mở trang: GET /study-plans lấy danh sách, rồi GET /study-plans/{id} cho từng lịch để có việc cần làm
        public async Task LoadAsync()
        {
            if (IsLoading) return;
            IsLoading = true;
            Error = "";
            try
            {
                int version = _changeVersion;
                var list = await StudyPlanApi.GetPlansAsync();
                if (!list.IsSuccess || list.Data == null)
                {
                    Error = MessageOf(list, "Không tải được danh sách lịch học.");
                    return;     // giữ dữ liệu đang có
                }

                var ids = list.Data.Select(p => p.Id).ToList();
                var results = await Task.WhenAll(ids.Select(StudyPlanApi.GetPlanDetailAsync));

                for (int i = 0; i < ids.Count; i++) ApplyDetail(ids[i], results[i], version);
                // Vừa tạo lịch trong lúc tải thì danh sách này đã cũ, đừng xoá nhầm lịch mới
                if (version == _changeVersion) SyncWithServerList(ids);
                SelectedPlan ??= Plans.FirstOrDefault(p => p.IsActive) ?? Plans.FirstOrDefault();
            }
            finally
            {
                IsLoading = false;
                CommandManager.InvalidateRequerySuggested();
            }
        }

        // Bỏ các lịch không còn ở máy chủ và xếp lại theo thứ tự máy chủ trả về (mới tạo đứng trước)
        private void SyncWithServerList(List<long> ids)
        {
            foreach (var item in Plans.Where(p => !ids.Contains(p.Model.Id)).ToList()) RemovePlan(item);

            int position = 0;
            foreach (long id in ids)
            {
                var item = FindPlan(id);
                if (item == null) continue;     // không tải được chi tiết
                int current = Plans.IndexOf(item);
                if (current != position) Plans.Move(current, position);
                position++;
            }
        }

        private void RemovePlan(StudyPlanItemViewModel item)
        {
            if (item == SelectedPlan) SelectedPlan = null;
            Plans.Remove(item);
        }

        private async Task ReloadPlanAsync(long planId)
        {
            int version = _changeVersion;
            ApplyDetail(planId, await StudyPlanApi.GetPlanDetailAsync(planId), version);
        }

        private void ApplyDetail(long planId, APIResponse<StudyPlanDetailDto> result, int version)
        {
            var item = FindPlan(planId);

            // Lịch không còn ở máy chủ (hoặc không thuộc tài khoản này): bỏ khỏi danh sách
            if (result.Code == ErrorCodes.StudyPlanNotFound)
            {
                if (item != null) RemovePlan(item);
                return;
            }

            // Lỗi khác: giữ dữ liệu đang có, chỉ báo lỗi
            if (!result.IsSuccess || result.Data?.Plan == null)
            {
                Error = MessageOf(result, "Không tải được lịch học.");
                return;
            }

            StudyPlan model = StudyPlanMapper.ToModel(result.Data.Plan, result.Data.Tasks);
            if (item == null)
            {
                if (_deletedPlanIds.Contains(planId)) return;
                item = new StudyPlanItemViewModel(model);
                Plans.Add(item);
            }
            else if (version != _changeVersion || _pendingChanges.Count > 0)
            {
                return;     // vừa có thay đổi trong lúc tải: giữ dữ liệu trên màn hình
            }
            else
            {
                item.Replace(model);
            }

            item.UpdateWeek(WeekStart);
            if (item == SelectedPlan) RebuildWeek();
        }

        private StudyPlanItemViewModel? FindPlan(long planId) => Plans.FirstOrDefault(p => p.Model.Id == planId);

        public static string MessageOf<T>(APIResponse<T> result, string fallback)
            => string.IsNullOrWhiteSpace(result.Message) ? fallback : result.Message;
        #endregion

        #region Lưới tuần
        // Dựng lại 7 cột ngày cho lịch học + tuần đang chọn
        private void RebuildWeek()
        {
            Days.Clear();
            if (SelectedPlan != null)
            {
                StudyPlan plan = SelectedPlan.Model;
                for (int i = 0; i < 7; i++)
                {
                    var column = new DayColumnViewModel(WeekStart.AddDays(i), plan.EndDate);
                    foreach (var task in StudyDays.TasksOn(plan, column.Date).OrderBy(t => t.Id))
                        column.Tasks.Add(new TaskOccurrenceViewModel(plan, task, column.Date, OnToggleTask));
                    Days.Add(column);
                }
            }
            RefreshStats();
        }

        // Gọi khi tick / bỏ tick một việc
        private void RefreshStats()
        {
            foreach (var day in Days) day.Refresh();
            foreach (var plan in Plans) plan.UpdateWeek(WeekStart);

            if (SelectedPlan == null)
            {
                WeekProgress = 0;
                WeekProgressText = "0%";
                WeekDoneText = WeekMinutesText = "";
                Streak = 0;
                HasTasks = false;
                return;
            }

            var (done, total, minutes) = StudyDays.CountWeek(SelectedPlan.Model, WeekStart);
            WeekProgress = total == 0 ? 0 : done * 100.0 / total;
            WeekProgressText = $"{WeekProgress:0}%";
            WeekDoneText = $"{done}/{total} việc";
            WeekMinutesText = StudyDays.FormatMinutes(minutes);
            Streak = StudyDays.CountStreak(SelectedPlan.Model);
            HasTasks = SelectedPlan.Model.Tasks.Count > 0;
        }
        #endregion

        #region Tick hoàn thành
        private async void OnToggleTask(TaskOccurrenceViewModel occurrence)
        {
            if (SelectedPlan == null) return;
            long planId = SelectedPlan.Model.Id;
            var key = new TaskCompletion(occurrence.Task.Id, occurrence.Date);
            if (!_pendingChanges.Add(key)) return;

            bool wasDone = occurrence.IsDone;
            SetCompletion(planId, key, !wasDone);       // hiện ngay, máy chủ từ chối thì trả lại

            var result = await StudyPlanApi.ToggleDayAsync(key.TaskId, key.Date);
            _pendingChanges.Remove(key);
            _changeVersion++;

            if (result.IsSuccess && result.Data != null)
            {
                SetCompletion(planId, key, result.Data.IsCompleted);
                return;
            }

            SetCompletion(planId, key, wasDone);
            MessageBox.Show(MessageOf(result, "Không lưu được trạng thái hoàn thành."), "Chưa lưu được",
                            MessageBoxButton.OK, MessageBoxImage.Warning);
            await ReloadPlanAsync(planId);              // quá thời gian chờ thì có thể máy chủ đã lưu rồi
        }

        private void SetCompletion(long planId, TaskCompletion key, bool done)
        {
            var item = FindPlan(planId);
            if (item == null) return;

            if (done) item.Model.Completions.Add(key);
            else item.Model.Completions.Remove(key);

            foreach (var task in Days.SelectMany(d => d.Tasks)) task.Refresh();
            RefreshStats();
        }
        #endregion

        #region Xóa việc trong một ngày
        private async Task DeleteTaskDayAsync(TaskOccurrenceViewModel occurrence)
        {
            if (SelectedPlan == null) return;
            long planId = SelectedPlan.Model.Id;
            var key = new TaskCompletion(occurrence.Task.Id, occurrence.Date);
            if (_pendingChanges.Contains(key)) return;

            string question = $"Xóa \"{occurrence.Title}\" vào {StudyDays.LongName(key.Date.DayOfWeek)}, " +
                              $"ngày {StudyDays.FormatDate(key.Date, "dd/MM/yyyy")}?\n\n" +
                              (occurrence.Task.Dates.Count > 1
                                  ? "Việc này ở các ngày khác vẫn được giữ."
                                  : "Đây là ngày cuối cùng của việc này nên việc sẽ bị xóa hẳn khỏi lịch.");
            if (MessageBox.Show(question, "Xóa việc", MessageBoxButton.YesNo, MessageBoxImage.Warning, MessageBoxResult.No)
                != MessageBoxResult.Yes)
                return;

            if (!_pendingChanges.Add(key)) return;
            var result = await StudyPlanApi.DeleteTaskDayAsync(planId, key.TaskId, key.Date);
            _pendingChanges.Remove(key);
            _changeVersion++;
            CommandManager.InvalidateRequerySuggested();

            // Ngày này đã bị xóa từ trước (ví dụ ở máy khác) thì cũng coi như xong
            if (result.IsSuccess || result.Code == ErrorCodes.StudyTaskDayNotFound)
            {
                RemoveTaskDay(planId, key);
                return;
            }

            MessageBox.Show(MessageOf(result, "Không xóa được việc này."), "Chưa xóa được",
                            MessageBoxButton.OK, MessageBoxImage.Warning);
            await ReloadPlanAsync(planId);              // quá thời gian chờ thì có thể máy chủ đã xóa rồi
        }

        private void RemoveTaskDay(long planId, TaskCompletion key)
        {
            var item = FindPlan(planId);
            var task = item?.Model.Tasks.FirstOrDefault(t => t.Id == key.TaskId);
            if (item == null || task == null) return;

            task.Dates.Remove(key.Date);
            item.Model.Completions.Remove(key);
            if (task.Dates.Count == 0) item.Model.Tasks.Remove(task);

            item.Refresh();
            RebuildWeek();
        }
        #endregion

        #region Tạo lịch học
        private void OpenPlanEditor()
        {
            Dialog = new PlanEditorViewModel(null, async editor =>
            {
                var result = await StudyPlanApi.CreatePlanAsync(editor.ToRequest());
                if (!result.IsSuccess || result.Data == null)
                {
                    editor.ShowServerError(result);
                    return;
                }

                _changeVersion++;
                // Trang có thể vừa tải lại trong lúc chờ và đã có lịch này rồi
                var item = FindPlan(result.Data.Id);
                if (item == null)
                {
                    item = new StudyPlanItemViewModel(StudyPlanMapper.ToModel(result.Data));
                    item.UpdateWeek(WeekStart);
                    Plans.Insert(0, item);
                }
                SelectedPlan = item;
                CloseDialog();
            }, CloseDialog);
        }
        #endregion

        #region Sửa / xóa lịch học
        private bool CanChangePlan() => SelectedPlan != null && !_deletedPlanIds.Contains(SelectedPlan.Model.Id);

        private void OpenPlanEditorForEdit()
        {
            if (SelectedPlan == null) return;
            StudyPlanItemViewModel item = SelectedPlan;
            long planId = item.Model.Id;

            Dialog = new PlanEditorViewModel(item.Model, async editor =>
            {
                var result = await StudyPlanApi.UpdatePlanAsync(planId, editor.ToRequest());

                // Lịch đã bị xóa ở nơi khác: không còn gì để sửa
                if (result.Code == ErrorCodes.StudyPlanNotFound)
                {
                    CloseDialog();
                    RemovePlan(item);
                    MessageBox.Show("Lịch học này không còn tồn tại.", "Không sửa được",
                                    MessageBoxButton.OK, MessageBoxImage.Warning);
                    return;
                }
                if (!result.IsSuccess || result.Data == null)
                {
                    editor.ShowServerError(result);
                    return;
                }

                _changeVersion++;
                StudyPlanMapper.ApplyPlan(item.Model, result.Data);
                item.Refresh();
                CloseDialog();
                RebuildWeek();      // ngày kết thúc đổi thì các ngày thêm việc được cũng đổi
            }, CloseDialog);
        }

        private async Task DeletePlanAsync()
        {
            if (SelectedPlan == null) return;
            StudyPlanItemViewModel item = SelectedPlan;
            long planId = item.Model.Id;

            string question = $"Xóa lịch học \"{item.Title}\"?\n\n" +
                              (item.Model.Tasks.Count > 0
                                  ? $"{item.Model.Tasks.Count} việc cùng toàn bộ tiến độ của lịch này cũng bị xóa. "
                                  : "") +
                              "Không thể khôi phục lại.";
            if (MessageBox.Show(question, "Xóa lịch học", MessageBoxButton.YesNo, MessageBoxImage.Warning, MessageBoxResult.No)
                != MessageBoxResult.Yes)
                return;

            if (!_deletedPlanIds.Add(planId)) return;
            var result = await StudyPlanApi.DeletePlanAsync(planId);
            _changeVersion++;

            // Đã bị xóa từ trước (ví dụ ở máy khác) thì cũng coi như xong
            if (result.IsSuccess || result.Code == ErrorCodes.StudyPlanNotFound)
            {
                RemovePlan(item);
                SelectedPlan ??= Plans.FirstOrDefault(p => p.IsActive) ?? Plans.FirstOrDefault();
                CommandManager.InvalidateRequerySuggested();
                return;
            }

            _deletedPlanIds.Remove(planId);
            CommandManager.InvalidateRequerySuggested();
            MessageBox.Show(MessageOf(result, "Không xóa được lịch học."), "Chưa xóa được",
                            MessageBoxButton.OK, MessageBoxImage.Warning);
            await ReloadPlanAsync(planId);              // quá thời gian chờ thì có thể máy chủ đã xóa rồi
        }
        #endregion

        #region Thêm việc cần làm
        // Các ngày của tuần đang xem còn thêm việc được (tuần đã qua hoặc lịch đã kết thúc thì rỗng)
        private IEnumerable<DateOnly> AddableDates() => SelectedPlan == null
            ? Enumerable.Empty<DateOnly>()
            : StudyDays.AddableDates(WeekStart, StudyDays.Today, SelectedPlan.Model.EndDate);

        // Việc mới chỉ có trong tuần đang xem: muốn thêm cho tuần sau thì chuyển sang tuần sau
        private void OpenTaskEditor(DayOfWeek? defaultDay)
        {
            var dates = AddableDates().ToList();
            if (SelectedPlan == null || dates.Count == 0) return;
            StudyPlanItemViewModel item = SelectedPlan;

            TaskEditorViewModel? editor = null;
            editor = new TaskEditorViewModel(item.Title, dates, defaultDay, async request =>
            {
                var result = await StudyPlanApi.CreateTaskAsync(item.Model.Id, request);
                if (!result.IsSuccess || result.Data == null)
                {
                    editor!.ShowServerError(result);
                    return;
                }

                _changeVersion++;
                // Trang có thể vừa tải lại trong lúc chờ và đã có việc này rồi
                if (item.Model.Tasks.All(t => t.Id != result.Data.Id))
                    StudyPlanMapper.AddTask(item.Model, result.Data);
                item.Refresh();
                CloseDialog();
                RebuildWeek();
            }, CloseDialog);
            Dialog = editor;
        }
        #endregion

        private void CloseDialog() => Dialog = null;
    }
}
