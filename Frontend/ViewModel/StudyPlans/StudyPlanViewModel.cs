using Frontend.DTO;
using Frontend.DTO.Quiz;
using Frontend.DTO.StudyPlans;
using Frontend.Model;
using System.Collections.ObjectModel;
using System.Windows;
using System.Windows.Input;

namespace Frontend.ViewModel.StudyPlans
{
    // Trang "Lịch học của tôi": danh sách lịch học bên trái, lưới việc cần làm theo tuần bên phải.
    // Lưới tuần hiện thêm các chủ đề cần ôn (lịch ôn tập do hệ thống tính), không phụ thuộc lịch học đang chọn.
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

        // Ẩn danh sách lịch học để lưới tuần rộng hơn
        private bool _isPlanListVisible = true;
        public bool IsPlanListVisible { get => _isPlanListVisible; set => SetProperty(ref _isPlanListVisible, value); }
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
                    _reviews.Clear();           // chủ đề cần ôn của tuần cũ
                    RebuildWeek();
                    _ = LoadReviewsAsync();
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

        // Đã chọn lịch học nhưng lịch chưa có việc nào
        public bool ShowNoTasks => HasSelectedPlan && !HasTasks;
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
        public ICommand EditTaskCommand { get; }      // tham số: TaskOccurrenceViewModel
        public ICommand DeleteTaskCommand { get; }    // tham số: TaskOccurrenceViewModel
        public ICommand TogglePlanListCommand { get; }
        public ICommand PracticeTopicCommand { get; } // tham số: ReviewTopicViewModel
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
            EditTaskCommand = new RelayCommand(
                p => { if (p is TaskOccurrenceViewModel occurrence) OpenTaskEditorForEdit(occurrence); }, CanChangeTask);
            DeleteTaskCommand = new RelayCommand(
                p => { if (p is TaskOccurrenceViewModel occurrence) OpenTaskDelete(occurrence); }, CanChangeTask);
            TogglePlanListCommand = new RelayCommand(_ => IsPlanListVisible = !IsPlanListVisible);
            PracticeTopicCommand = new RelayCommand(p =>
            {
                if (p is ReviewTopicViewModel review) PracticeTopicRequested?.Invoke(review.SkillId, review.TopicId);
            });
            ReloadCommand = new RelayCommand(async _ => await LoadAsync(), _ => !IsLoading);
            PreviousWeekCommand = new RelayCommand(_ => WeekStart = WeekStart.AddDays(-7));
            NextWeekCommand = new RelayCommand(_ => WeekStart = WeekStart.AddDays(7));
            CurrentWeekCommand = new RelayCommand(_ => WeekStart = StudyDays.StartOfWeek(StudyDays.Today),
                                                  _ => !IsCurrentWeek);

            Plans.CollectionChanged += (_, _) => NotifyState();
        }

        #region Tải dữ liệu
        // Gọi mỗi lần mở trang
        public Task LoadAsync() => Task.WhenAll(LoadPlansAsync(), LoadReviewsAsync());

        // GET /study-plans lấy danh sách, rồi GET /study-plans/{id} cho từng lịch để có việc cần làm
        private async Task LoadPlansAsync()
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
                item = new StudyPlanItemViewModel(model, OnSetPlanActive);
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

        #region Chủ đề cần ôn (lịch ôn tập)
        // MainWindow mở Học với AI với chủ đề chọn sẵn: (skillId, topicId)
        public event Action<long?, long>? PracticeTopicRequested;

        // Chủ đề cần ôn của tuần đang xem, theo cột ngày
        private readonly Dictionary<DateOnly, List<ReviewTopicViewModel>> _reviews = new();
        // Tăng mỗi lần tải: đổi tuần nhanh thì kết quả của tuần cũ về sau phải bỏ đi
        private int _reviewLoadVersion;

        private string _reviewError = "";
        public string ReviewError
        {
            get => _reviewError;
            private set { if (SetProperty(ref _reviewError, value)) OnPropertyChanged(nameof(HasReviewError)); }
        }
        public bool HasReviewError => ReviewError != "";

        private async Task LoadReviewsAsync()
        {
            int version = ++_reviewLoadVersion;
            DateOnly today = StudyDays.Today;
            DateOnly weekEnd = WeekStart.AddDays(6);
            ReviewError = "";

            var reviews = new Dictionary<DateOnly, List<ReviewTopicViewModel>>();
            string error = "";

            // Mỗi chủ đề chỉ có một ngày ôn kế tiếp, nên tuần đã qua không có gì để hiện
            if (weekEnd >= today)
            {
                bool hasToday = WeekStart <= today;
                var scheduleTask = QuizApi.GetWeekScheduleAsync(hasToday ? today : WeekStart, weekEnd);
                // /progress/schedule tải từ hôm nay trở đi nên không có chủ đề quá hạn: lấy riêng, gom vào cột hôm nay
                var dueTask = hasToday ? QuizApi.GetDueTopicsAsync(QuizApi.MaxDuePageSize) : null;

                var schedule = await scheduleTask;
                var due = dueTask == null ? null : await dueTask;
                if (version != _reviewLoadVersion) return;

                if (due != null)
                {
                    if (due.IsSuccess && due.Data != null)
                        foreach (var item in due.Data.Content.Where(d => d.OverdueDays > 0)) AddReview(reviews, today, item);
                    else error = MessageOf(due, "Không tải được chủ đề quá hạn ôn.");
                }

                if (schedule.IsSuccess && schedule.Data != null)
                    foreach (var item in schedule.Data) AddReview(reviews, item.NextReviewDate, item.DueTopicProgressResponse);
                else error = MessageOf(schedule, "Không tải được lịch ôn tập.");
            }

            ReviewError = error;
            // Lỗi mà không tải được gì thì giữ dữ liệu đang có của tuần này
            if (error == "" || reviews.Count > 0)
            {
                _reviews.Clear();
                foreach (var (date, items) in reviews) _reviews[date] = items;
            }
            RebuildWeek();
        }

        private static void AddReview(Dictionary<DateOnly, List<ReviewTopicViewModel>> reviews, DateOnly date, DueTopicDto? due)
        {
            if (due?.Topic == null) return;
            if (!reviews.TryGetValue(date, out var items)) reviews[date] = items = new();
            items.Add(new ReviewTopicViewModel(due, due.Topic, date));
        }

        private IReadOnlyList<ReviewTopicViewModel> ReviewsOn(DateOnly date)
            => _reviews.TryGetValue(date, out var items) ? items : Array.Empty<ReviewTopicViewModel>();
        #endregion

        #region Lưới tuần
        // Dựng lại 7 cột ngày cho lịch học + tuần đang chọn; chưa chọn lịch học thì chỉ có chủ đề cần ôn
        private void RebuildWeek()
        {
            Days.Clear();
            StudyPlan? plan = SelectedPlan?.Model;
            for (int i = 0; i < 7; i++)
            {
                DateOnly date = WeekStart.AddDays(i);
                var column = new DayColumnViewModel(date, plan?.EndDate, ReviewsOn(date));
                if (plan != null)
                {
                    foreach (var task in StudyDays.TasksOn(plan, date).OrderBy(t => t.Id))
                        column.Tasks.Add(new TaskOccurrenceViewModel(plan, task, date, OnToggleTask));
                }
                Days.Add(column);
            }
            RefreshStats();
        }

        // Gọi khi tick / bỏ tick một việc
        private void RefreshStats()
        {
            foreach (var day in Days) day.Refresh();
            foreach (var plan in Plans) plan.UpdateWeek(WeekStart);
            HasTasks = SelectedPlan?.Model.Tasks.Count > 0;
            OnPropertyChanged(nameof(ShowNoTasks));

            if (SelectedPlan == null)
            {
                WeekProgress = 0;
                WeekProgressText = "0%";
                WeekDoneText = WeekMinutesText = "";
                Streak = 0;
                return;
            }

            var (done, total, minutes) = StudyDays.CountWeek(SelectedPlan.Model, WeekStart);
            WeekProgress = total == 0 ? 0 : done * 100.0 / total;
            WeekProgressText = $"{WeekProgress:0}%";
            WeekDoneText = $"{done}/{total} việc";
            WeekMinutesText = StudyDays.FormatMinutes(minutes);
            Streak = StudyDays.CountStreak(SelectedPlan.Model);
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

        #region Xóa việc
        private void OpenTaskDelete(TaskOccurrenceViewModel occurrence)
        {
            if (SelectedPlan == null) return;
            StudyPlan plan = SelectedPlan.Model;
            var key = new TaskCompletion(occurrence.Task.Id, occurrence.Date);

            Dialog = new TaskDeleteViewModel(
                occurrence,
                plan.Completions.Count(c => c.TaskId == key.TaskId),
                () => DeleteTaskDayAsync(plan.Id, key),
                () => DeleteTaskAsync(plan.Id, key.TaskId),
                CloseDialog);
        }

        // Trả về "" khi xong, hoặc câu báo lỗi để hiện trong hộp thoại
        private async Task<string> DeleteTaskDayAsync(long planId, TaskCompletion key)
        {
            var result = await StudyPlanApi.DeleteTaskDayAsync(planId, key.TaskId, key.Date);
            _changeVersion++;

            // Ngày này đã bị xóa từ trước (ví dụ ở máy khác) thì cũng coi như xong
            if (result.IsSuccess || result.Code == ErrorCodes.StudyTaskDayNotFound)
            {
                CloseDialog();
                RemoveTaskDay(planId, key);
                return "";
            }

            await ReloadPlanAsync(planId);              // quá thời gian chờ thì có thể máy chủ đã xóa rồi
            return MessageOf(result, "Không xóa được việc này.");
        }

        private async Task<string> DeleteTaskAsync(long planId, long taskId)
        {
            var result = await StudyPlanApi.DeleteTaskAsync(planId, taskId);
            _changeVersion++;

            if (result.IsSuccess || result.Code == ErrorCodes.StudyTaskNotFound)
            {
                CloseDialog();
                RemoveTask(planId, taskId);
                return "";
            }

            await ReloadPlanAsync(planId);
            return MessageOf(result, "Không xóa được việc này.");
        }

        private void RemoveTask(long planId, long taskId)
        {
            var item = FindPlan(planId);
            if (item == null) return;

            item.Model.Tasks.RemoveAll(t => t.Id == taskId);
            item.Model.Completions.RemoveWhere(c => c.TaskId == taskId);
            item.Refresh();
            RebuildWeek();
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
                    item = new StudyPlanItemViewModel(StudyPlanMapper.ToModel(result.Data), OnSetPlanActive);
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

        // Công tắc "Đang áp dụng": hiện ngay, máy chủ từ chối thì trả lại
        private async void OnSetPlanActive(StudyPlanItemViewModel item, bool isActive)
        {
            if (item.IsSavingActive) return;
            long planId = item.Model.Id;
            item.IsSavingActive = true;
            item.Model.IsActive = isActive;
            item.Refresh();

            var result = await StudyPlanApi.UpdatePlanAsync(planId, new StudyPlanRequest
            {
                Title = item.Model.Title,
                Description = item.Model.Description == "" ? null : item.Model.Description,
                EndDate = item.Model.EndDate,
                IsActive = isActive
            });
            _changeVersion++;
            item.IsSavingActive = false;

            if (result.IsSuccess && result.Data != null)
            {
                StudyPlanMapper.ApplyPlan(item.Model, result.Data);
                item.Refresh();
                return;
            }

            item.Model.IsActive = !isActive;
            item.Refresh();
            MessageBox.Show(MessageOf(result, "Không đổi được trạng thái lịch học."), "Chưa lưu được",
                            MessageBoxButton.OK, MessageBoxImage.Warning);
            await ReloadPlanAsync(planId);              // quá thời gian chờ thì có thể máy chủ đã lưu rồi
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

        #region Thêm / sửa việc cần làm
        // Các ngày của tuần đang xem còn thêm việc được (tuần đã qua hoặc lịch đã kết thúc thì rỗng)
        private IEnumerable<DateOnly> AddableDates() => SelectedPlan == null
            ? Enumerable.Empty<DateOnly>()
            : StudyDays.AddableDates(WeekStart, StudyDays.Today, SelectedPlan.Model.EndDate);

        // Việc mới nằm trong tuần đang xem, hoặc lặp lại hằng tuần từ tuần đó đến khi lịch kết thúc
        private void OpenTaskEditor(DayOfWeek? defaultDay)
        {
            if (SelectedPlan == null || !AddableDates().Any()) return;
            StudyPlanItemViewModel item = SelectedPlan;

            TaskEditorViewModel? editor = null;
            editor = new TaskEditorViewModel(item.Model, null, WeekStart, defaultDay, async request =>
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

        // Việc đang chờ lưu ô tick thì chưa cho sửa / xóa
        private bool CanChangeTask(object? parameter)
            => parameter is TaskOccurrenceViewModel o && _pendingChanges.All(c => c.TaskId != o.Task.Id);

        private void OpenTaskEditorForEdit(TaskOccurrenceViewModel occurrence)
        {
            if (SelectedPlan == null) return;
            StudyPlanItemViewModel item = SelectedPlan;
            long planId = item.Model.Id;
            long taskId = occurrence.Task.Id;

            TaskEditorViewModel? editor = null;
            editor = new TaskEditorViewModel(item.Model, occurrence.Task, StudyDays.StartOfWeek(occurrence.Date), null, async request =>
            {
                var result = await StudyPlanApi.UpdateTaskAsync(planId, taskId, request);

                // Việc hoặc lịch đã bị xóa ở nơi khác: không còn gì để sửa
                if (result.Code is ErrorCodes.StudyTaskNotFound or ErrorCodes.StudyPlanNotFound)
                {
                    _changeVersion++;
                    CloseDialog();
                    MessageBox.Show("Việc này không còn tồn tại.", "Không sửa được", MessageBoxButton.OK, MessageBoxImage.Warning);
                    await ReloadPlanAsync(planId);
                    return;
                }
                if (!result.IsSuccess || result.Data == null)
                {
                    editor!.ShowServerError(result);
                    return;
                }

                _changeVersion++;
                StudyPlanMapper.ReplaceTask(item.Model, result.Data);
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
