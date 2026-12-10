using Frontend.Model;
using System.Collections.ObjectModel;
using System.Windows;
using System.Windows.Input;

namespace Frontend.ViewModel.StudyPlans
{
    // Trang "Lịch học của tôi": danh sách lịch học bên trái, lưới việc cần làm theo tuần bên phải.
    // Backend chưa có API lịch học nên dữ liệu đang là dữ liệu mẫu trong bộ nhớ.
    class StudyPlanViewModel : BaseViewModel
    {
        private int _nextPlanId = 1;
        private int _nextTaskId = 1;

        #region Danh sách lịch học
        public ObservableCollection<StudyPlanItemViewModel> Plans { get; } = new();

        public bool HasPlans => Plans.Count > 0;

        private StudyPlanItemViewModel? _selectedPlan;
        public StudyPlanItemViewModel? SelectedPlan
        {
            get => _selectedPlan;
            set
            {
                if (SetProperty(ref _selectedPlan, value))
                {
                    OnPropertyChanged(nameof(HasSelectedPlan));
                    RebuildWeek();
                }
            }
        }

        public bool HasSelectedPlan => SelectedPlan != null;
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
        public ICommand EditTaskCommand { get; }      // tham số: TaskOccurrenceViewModel
        public ICommand PreviousWeekCommand { get; }
        public ICommand NextWeekCommand { get; }
        public ICommand CurrentWeekCommand { get; }
        #endregion

        public StudyPlanViewModel()
        {
            CreatePlanCommand = new RelayCommand(_ => OpenPlanEditor(null));
            EditPlanCommand = new RelayCommand(_ => OpenPlanEditor(SelectedPlan), _ => SelectedPlan != null);
            DeletePlanCommand = new RelayCommand(_ => DeleteSelectedPlan(), _ => SelectedPlan != null);
            AddTaskCommand = new RelayCommand(p => OpenTaskEditor(null, (p as DayColumnViewModel)?.Date.DayOfWeek),
                                              _ => SelectedPlan != null);
            EditTaskCommand = new RelayCommand(p => { if (p is TaskOccurrenceViewModel o) OpenTaskEditor(o.Task, null); });
            PreviousWeekCommand = new RelayCommand(_ => WeekStart = WeekStart.AddDays(-7));
            NextWeekCommand = new RelayCommand(_ => WeekStart = WeekStart.AddDays(7));
            CurrentWeekCommand = new RelayCommand(_ => WeekStart = StudyDays.StartOfWeek(StudyDays.Today),
                                                  _ => !IsCurrentWeek);

            Plans.CollectionChanged += (_, _) => OnPropertyChanged(nameof(HasPlans));

            LoadSampleData();
            SelectedPlan = Plans.FirstOrDefault();
        }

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
                    var column = new DayColumnViewModel(WeekStart.AddDays(i));
                    foreach (var task in StudyDays.TasksOn(plan, column.Date).OrderBy(t => t.Id))
                        column.Tasks.Add(new TaskOccurrenceViewModel(plan, task, column.Date, RefreshStats));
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

        #region Lịch học: tạo / sửa / xóa
        private void OpenPlanEditor(StudyPlanItemViewModel? item)
        {
            Dialog = new PlanEditorViewModel(item?.Model, editor =>
            {
                if (item == null)
                {
                    var plan = new StudyPlan { Id = _nextPlanId++, IsActive = editor.IsActive };
                    ApplyPlan(plan, editor);
                    var newItem = Wrap(plan);
                    Plans.Insert(0, newItem);
                    SelectedPlan = newItem;
                }
                else
                {
                    ApplyPlan(item.Model, editor);
                    item.IsActive = editor.IsActive;
                    item.Refresh();
                }
                CloseDialog();
            }, CloseDialog);
        }

        private static void ApplyPlan(StudyPlan plan, PlanEditorViewModel editor)
        {
            plan.Title = editor.Title.Trim();
            plan.Description = editor.Description.Trim();
        }

        private void DeleteSelectedPlan()
        {
            if (SelectedPlan == null) return;
            if (MessageBox.Show($"Xóa lịch học \"{SelectedPlan.Title}\" cùng toàn bộ việc cần làm?", "Xóa lịch học",
                                MessageBoxButton.YesNo, MessageBoxImage.Warning) != MessageBoxResult.Yes)
                return;

            int index = Plans.IndexOf(SelectedPlan);
            Plans.Remove(SelectedPlan);
            SelectedPlan = Plans.Count == 0 ? null : Plans[Math.Min(index, Plans.Count - 1)];
        }

        private StudyPlanItemViewModel Wrap(StudyPlan plan)
        {
            var item = new StudyPlanItemViewModel(plan);
            item.ActiveChanged += _ => RefreshStats();
            item.UpdateWeek(WeekStart);
            return item;
        }
        #endregion

        #region Việc cần làm: thêm / sửa / xóa
        private void OpenTaskEditor(StudyTask? task, DayOfWeek? defaultDay)
        {
            if (SelectedPlan == null) return;
            StudyPlanItemViewModel item = SelectedPlan;
            StudyPlan plan = item.Model;

            Action? onDelete = task == null ? null : () =>
            {
                if (MessageBox.Show($"Xóa việc \"{task.Title}\" khỏi lịch học?", "Xóa việc cần làm",
                                    MessageBoxButton.YesNo, MessageBoxImage.Warning) != MessageBoxResult.Yes)
                    return;

                plan.Tasks.Remove(task);
                plan.Completions.RemoveWhere(c => c.TaskId == task.Id);
                item.Refresh();
                CloseDialog();
                RebuildWeek();
            };

            Dialog = new TaskEditorViewModel(plan.Title, task, defaultDay, editor =>
            {
                StudyTask target = task ?? new StudyTask { Id = _nextTaskId++ };
                target.Title = editor.Title.Trim();
                target.DurationMinutes = editor.DurationMinutes;
                target.Days.Clear();
                foreach (var day in editor.SelectedDays) target.Days.Add(day);

                if (task == null) plan.Tasks.Add(target);
                item.Refresh();
                CloseDialog();
                RebuildWeek();
            }, CloseDialog, onDelete);
        }
        #endregion

        private void CloseDialog() => Dialog = null;

        #region Dữ liệu mẫu
        private void LoadSampleData()
        {
            var ielts = new StudyPlan
            {
                Id = _nextPlanId++,
                Title = "IELTS 7.0 trong 3 tháng",
                Description = "Tập trung Listening và Reading, ôn từ vựng mỗi ngày"
            };
            AddSampleTask(ielts, "Luyện nghe Listening", 30, DayOfWeek.Monday, DayOfWeek.Wednesday, DayOfWeek.Friday);
            AddSampleTask(ielts, "Đọc 1 bài Reading", 45, DayOfWeek.Tuesday, DayOfWeek.Thursday, DayOfWeek.Saturday);
            AddSampleTask(ielts, "Ôn flashcard từ vựng", 15, StudyDays.WeekOrder);
            AddSampleTask(ielts, "Ngữ pháp: thì hoàn thành", 30, DayOfWeek.Sunday);

            var speaking = new StudyPlan
            {
                Id = _nextPlanId++,
                Title = "Giao tiếp hằng ngày",
                Description = "Mẫu câu giao tiếp cơ bản",
                IsActive = false
            };
            AddSampleTask(speaking, "Học 10 mẫu câu", 20, DayOfWeek.Monday, DayOfWeek.Thursday);
            AddSampleTask(speaking, "Nghe podcast ngắn", 15, DayOfWeek.Saturday, DayOfWeek.Sunday);

            // Đánh dấu đã làm cho 10 ngày trước, chừa 1 việc 4 ngày trước để chuỗi ngày học có điểm dừng
            DateOnly today = StudyDays.Today;
            for (int i = 10; i >= 1; i--)
            {
                DateOnly date = today.AddDays(-i);
                foreach (var task in StudyDays.TasksOn(ielts, date))
                {
                    if (i == 4 && task.DurationMinutes == 15) continue;
                    ielts.Completions.Add(new TaskCompletion(task.Id, date));
                }
            }
            var firstToday = StudyDays.TasksOn(ielts, today).FirstOrDefault();
            if (firstToday != null) ielts.Completions.Add(new TaskCompletion(firstToday.Id, today));

            foreach (var plan in new[] { ielts, speaking })
            {
                Plans.Add(Wrap(plan));
            }
        }

        private void AddSampleTask(StudyPlan plan, string title, int minutes, params DayOfWeek[] days)
        {
            var task = new StudyTask { Id = _nextTaskId++, Title = title, DurationMinutes = minutes };
            foreach (var day in days) task.Days.Add(day);
            plan.Tasks.Add(task);
        }
        #endregion
    }
}
