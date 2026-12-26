using Frontend.DTO;
using System.Windows;
using Frontend.DTO.StudyPlans;
using Frontend.DTO.Flashcard;
using Frontend.DTO.Quiz;
using Frontend.DTO.User;
using Frontend.Model;
using System.Collections.ObjectModel;
using System.Windows.Input;

namespace Frontend.ViewModel
{
    class MainScreenViewModel : BaseViewModel
    {
        public ICommand PracticeTopicCommand { get; }
        public ICommand OpenStudyPlanCommand { get; }
        public ICommand SetGoalCommand { get; }
        public ICommand StartCommand { get; }           // "Bắt đầu học": mở việc gấp nhất
        public ICommand OpenHistoryCommand { get; }
        public ICommand ReviewFlashcardsCommand { get; }
        public ICommand OpenFlashcardsCommand { get; }

        // MainWindow chuyển trang khi nhận các sự kiện này
        public event Action? ReviewFlashcardsRequested;
        public event Action? OpenFlashcardsRequested;
        public event Action? OpenStudyPlanRequested;
        public event Action? OpenLearnWithAIRequested;
        public event Action? OpenHistoryRequested;
        public event Action<TestResult>? OpenResultRequested;
        public event Action<long?, long>? PracticeTopicRequested;    // (skillId, topicId)

        #region Properties
        public ObservableCollection<TestResultItemViewModel> NewestResults { get; } = new ObservableCollection<TestResultItemViewModel>();

        private bool _hasNoResults;
        public bool HasNoResults { get => _hasNoResults; private set => SetProperty(ref _hasNoResults, value); }
        #endregion

        #region Lịch ôn tập 7 ngày tới (GET /progress/schedule)
        // Số ngày xem trước, tính cả hôm nay (backend cho tối đa QuizApi.MaxScheduleRangeDays ngày chênh lệch)
        public const int ScheduleDays = 7;
        // Số dòng hiện tối đa ở mỗi khối
        private const int MaxDueRows = 6;
        private const int MaxUpcomingRows = 4;

        // Quá hạn và đến hạn hôm nay: nằm trong khối "Hôm nay"
        public ObservableCollection<ReviewScheduleItemViewModel> DueReviews { get; } = new();
        // Từ ngày mai: khối "Sắp đến hạn ôn"
        public ObservableCollection<ReviewScheduleItemViewModel> UpcomingReviews { get; } = new();

        private int _dueTotal, _upcomingTotal;

        private bool _isScheduleLoaded;
        public bool IsScheduleLoaded { get => _isScheduleLoaded; private set => SetProperty(ref _isScheduleLoaded, value); }

        private string _scheduleError = "";
        public string ScheduleError
        {
            get => _scheduleError;
            private set { if (SetProperty(ref _scheduleError, value)) OnPropertyChanged(nameof(HasScheduleError)); }
        }
        public bool HasScheduleError => !string.IsNullOrEmpty(ScheduleError);

        // Đã tải xong, không lỗi và không có chủ đề nào từ ngày mai
        public bool IsUpcomingEmpty => IsScheduleLoaded && !HasScheduleError && _upcomingTotal == 0;

        // Chủ đề đang chờ ở "Hôm nay" chưa có ngày ôn tiếp theo nên không nằm ở khối này: nói rõ để khỏi tưởng là lỗi
        public string UpcomingEmptyText => _dueTotal > 0
            ? $"{_dueTotal} chủ đề đang chờ ở mục Hôm nay. Luyện xong, hệ thống sẽ xếp ngày ôn mới."
            : $"{ScheduleDays - 1} ngày tới chưa có chủ đề nào đến hạn.";

        public bool HasMoreDue => _dueTotal > MaxDueRows;
        public string MoreDueText => $"Xem thêm {_dueTotal - MaxDueRows} chủ đề cần ôn";

        #endregion

        #region Mục tiêu (GET /users/me, PUT /users/me/goal)
        private UserResponse? _user;            // null = chưa tải được
        private int _goalLoadVersion;           // lưu mục tiêu xong thì dữ liệu tải từ trước đó đã cũ

        private string _goalError = "";
        public string GoalError
        {
            get => _goalError;
            private set { if (SetProperty(ref _goalError, value)) OnPropertyChanged(nameof(HasGoalError)); }
        }
        public bool HasGoalError => GoalError != "";

        public bool HasGoal => _user?.TargetScore != null;
        public string SetGoalText => HasGoal ? "Sửa mục tiêu" : "Đặt mục tiêu";
        public string TargetScoreText => _user?.TargetScore is decimal s ? GoalEditorViewModel.FormatScore(s) : "—";
        public string CurrentScoreText => _user?.CurrentScore is decimal s ? GoalEditorViewModel.FormatScore(s) : "—";
        public string TargetScoreLine => $"trên {TargetScoreText} điểm";
        public string GoalSetDateText => HasGoal && _user!.TargetSetAt is DateOnly d ? StudyPlans.StudyDays.FormatDate(d, "dd/MM/yyyy") : "—";

        public bool IsGoalReached => HasGoal && _user!.CurrentScore != null && _user.CurrentScore >= _user.TargetScore;
        private int? DaysLeft => HasGoal && _user!.TargetDate is DateOnly d ? d.DayNumber - StudyPlans.StudyDays.Today.DayNumber : null;
        public bool IsGoalOverdue => DaysLeft < 0 && !IsGoalReached;

        public string DaysLeftText => DaysLeft switch
        {
            null => HasGoal ? "Chưa đặt hạn" : "—",
            0 => "Hạn là hôm nay",
            < 0 => $"Quá hạn {-DaysLeft} ngày",
            _ => $"Còn {DaysLeft} ngày"
        };
        public bool HasDeadline => DaysLeft != null;
        public bool HasGoalWithoutDeadline => HasGoal && !HasDeadline;
        public string DeadlineText => HasDeadline ? StudyPlans.StudyDays.FormatDate(_user!.TargetDate!.Value, "dd/MM/yyyy") : "";
        public string GoalSetDateToolTip => $"Ngày đặt mục tiêu: {GoalSetDateText}";
        public bool HasNoGoal => _user != null && !HasGoal;

        // Điểm hiện tại so với mục tiêu, tối đa 100%. Chưa đạt thì không làm tròn lên thành 100%
        public double GoalProgress
        {
            get
            {
                if (IsGoalReached) return 100;
                if (!HasGoal || _user!.CurrentScore == null) return 0;
                return Math.Min(99, Math.Floor((double)(_user.CurrentScore.Value * 100 / _user.TargetScore!.Value)));
            }
        }
        public double GoalRatio => GoalProgress / 100;      // cho vòng tiến độ
        public string GoalProgressText => HasGoal && _user!.CurrentScore != null ? $"{GoalProgress:0}%" : "—";

        public string GoalMessage
        {
            get
            {
                if (_user == null) return "";
                if (!HasGoal) return "Đặt một mức điểm để theo dõi tiến độ của bạn.";
                if (_user.CurrentScore == null) return "Làm bài đầu tiên để có điểm hiện tại.";
                if (IsGoalReached) return "Đã đạt mục tiêu 🎉 Hãy cân nhắc đặt mục tiêu cao hơn.";
                string gap = $"Còn {GoalEditorViewModel.FormatScore(_user.TargetScore!.Value - _user.CurrentScore.Value)} điểm nữa để đạt mục tiêu.";
                return IsGoalOverdue ? $"Đã quá hạn {-DaysLeft} ngày. {gap}" : gap;
            }
        }

        private void NotifyGoal()
        {
            foreach (string name in new[]
            {
                nameof(HasGoal), nameof(SetGoalText), nameof(TargetScoreText), nameof(CurrentScoreText), nameof(GoalSetDateText),
                nameof(IsGoalReached), nameof(IsGoalOverdue), nameof(DaysLeftText), nameof(HasDeadline), nameof(HasGoalWithoutDeadline),
                nameof(DeadlineText), nameof(GoalSetDateToolTip), nameof(HasNoGoal), nameof(TargetScoreLine), nameof(GoalRatio), nameof(GoalProgress), nameof(GoalProgressText), nameof(GoalMessage)
            }) OnPropertyChanged(name);
            CommandManager.InvalidateRequerySuggested();
        }

        public async Task LoadGoalAsync()
        {
            int version = ++_goalLoadVersion;
            var result = await UserApi.GetMeAsync();
            if (version != _goalLoadVersion) return;

            if (!result.IsSuccess || result.Data == null)
            {
                // Lỗi thì giữ dữ liệu cũ, chỉ báo lỗi
                GoalError = string.IsNullOrWhiteSpace(result.Message) ? "Không tải được mục tiêu." : result.Message;
                return;
            }
            GoalError = "";
            _user = result.Data;
            NotifyGoal();
        }

        // Hộp thoại đặt mục tiêu, null = đóng
        private GoalEditorViewModel? _goalDialog;
        public GoalEditorViewModel? GoalDialog
        {
            get => _goalDialog;
            private set { if (SetProperty(ref _goalDialog, value)) OnPropertyChanged(nameof(IsGoalDialogOpen)); }
        }
        public bool IsGoalDialogOpen => GoalDialog != null;

        private void OpenGoalEditor()
        {
            if (_user == null) return;
            GoalEditorViewModel? editor = null;
            editor = new GoalEditorViewModel(_user, async request =>
            {
                var result = await UserApi.UpdateGoalAsync(request);
                if (!result.IsSuccess || result.Data == null)
                {
                    editor!.ShowServerError(result);
                    return;
                }
                _goalLoadVersion++;
                _user = result.Data;
                GoalError = "";
                NotifyGoal();
                GoalDialog = null;
            }, () => GoalDialog = null);
            GoalDialog = editor;
        }
        #endregion

        #region Số ngày đã học, số buổi học với AI (GET /users/me/stats)
        private StudyStatsDto? _stats;          // null = chưa tải được
        public string Greeting => string.IsNullOrEmpty(Session.Username) ? "Chào bạn" : $"Chào {Session.Username}";

        // "12 ngày đã học · 7 buổi học với AI · 120 thẻ đã lưu"; phần nào chưa tải được thì bỏ qua
        public string StatsLine => string.Join("  ·  ", new[]
        {
            _stats == null ? "" : $"{_stats.StudyDays} ngày đã học",
            _stats == null ? "" : $"{_stats.AiSessions} buổi học với AI",
            _isFlashcardLoaded ? $"{TotalCards} thẻ đã lưu" : ""
        }.Where(s => s != ""));

        public async Task LoadStatsAsync()
        {
            var result = await UserApi.GetStatsAsync();
            if (!result.IsSuccess || result.Data == null) return;   // lỗi thì giữ số cũ
            _stats = result.Data;
            OnPropertyChanged(nameof(StatsLine));
        }
        #endregion

        #region Việc cần làm hôm nay (từ các lịch học đang áp dụng)
        public ObservableCollection<TodayTaskItemViewModel> TodayTasks { get; } = new();
        private int _todayLoadVersion;

        private bool _isTodayLoaded;
        public bool IsTodayLoaded { get => _isTodayLoaded; private set => SetProperty(ref _isTodayLoaded, value); }

        private string _todayError = "";
        public string TodayError
        {
            get => _todayError;
            private set { if (SetProperty(ref _todayError, value)) OnPropertyChanged(nameof(HasTodayError)); }
        }
        public bool HasTodayError => TodayError != "";

        // ===== Tổng hợp khối "Hôm nay": chủ đề cần ôn + flashcard + việc trong lịch học =====
        private int DoneCount => TodayTasks.Count(t => t.IsDone);
        // Ôn flashcard tính là một việc, dù có bao nhiêu thẻ
        private int RemainingCount => _dueTotal + (HasFlashcardStudy ? 1 : 0) + TodayTasks.Count - DoneCount;
        private bool IsAllLoaded => IsScheduleLoaded && IsTodayLoaded && (_isFlashcardLoaded || _isFlashcardFailed);

        public string TodaySummary
        {
            get
            {
                if (RemainingCount > 0)
                    return DoneCount > 0 ? $"Còn {RemainingCount} việc, đã xong {DoneCount}" : $"Có {RemainingCount} việc cần làm";
                if (!IsAllLoaded) return "Đang tải…";
                if (HasTodayError || HasScheduleError || _isFlashcardFailed) return "";
                return DoneCount > 0 ? "Bạn đã xong hết việc hôm nay 🎉" : "Hôm nay chưa có việc nào";
            }
        }

        // Hôm nay không có việc nào trong lịch học
        public bool HasNoTasks => IsTodayLoaded && !HasTodayError && TodayTasks.Count == 0;
        public bool HasReviewWork => _dueTotal > 0 || HasFlashcardStudy;

        // Không có dòng nào để hiện: gợi ý học tiếp
        public bool IsTodayEmpty => IsAllLoaded && !HasTodayError && !HasScheduleError && !_isFlashcardFailed && RemainingCount == 0 && TodayTasks.Count == 0;

        // Còn chủ đề hoặc thẻ cần ôn thì "Bắt đầu học", không thì mời tạo đề mới
        public string StartText => _dueTotal > 0 || HasFlashcardStudy ? "Bắt đầu học" : "Học với AI";

        // Việc gấp nhất: chủ đề quá hạn lâu nhất, rồi flashcard, hết thì mở Học với AI
        private void Start()
        {
            if (DueReviews.FirstOrDefault() is { } review) PracticeTopicRequested?.Invoke(review.SkillId, review.TopicId);
            else if (HasFlashcardStudy) ReviewFlashcardsRequested?.Invoke();
            else OpenLearnWithAIRequested?.Invoke();
        }

        private void NotifyToday()
        {
            OnPropertyChanged(nameof(IsTodayEmpty));
            OnPropertyChanged(nameof(HasNoTasks));
            OnPropertyChanged(nameof(HasReviewWork));
            OnPropertyChanged(nameof(TodaySummary));
            OnPropertyChanged(nameof(StartText));
        }

        public async Task LoadTodayTasksAsync()
        {
            int version = ++_todayLoadVersion;
            DateOnly today = StudyPlans.StudyDays.Today;
            var items = new List<TodayTaskItemViewModel>();
            string error = "";

            var plans = await StudyPlanApi.GetPlansAsync();
            if (plans.IsSuccess && plans.Data != null)
            {
                var active = plans.Data.Where(p => p.IsActive && p.EndDate >= today).ToList();
                var details = await Task.WhenAll(active.Select(p => StudyPlanApi.GetPlanDetailAsync(p.Id)));
                foreach (var detail in details)
                {
                    if (detail.Code == ErrorCodes.StudyPlanNotFound) continue;      // vừa bị xóa ở nơi khác
                    if (!detail.IsSuccess || detail.Data?.Plan == null)
                    {
                        error = string.IsNullOrWhiteSpace(detail.Message) ? "Không tải được việc hôm nay." : detail.Message;
                        continue;
                    }
                    foreach (var task in detail.Data.Tasks)
                    {
                        var day = task.SavedDates.FirstOrDefault(d => d.Date == today);
                        if (day != null)
                            items.Add(new TodayTaskItemViewModel(task.Id, today, task.Title, task.DurationMinutes,
                                                                 detail.Data.Plan.Title, day.IsCompleted, OnToggleTodayTask));
                    }
                }
            }
            else error = string.IsNullOrWhiteSpace(plans.Message) ? "Không tải được việc hôm nay." : plans.Message;

            // Có lần tải mới hơn, hoặc vừa tick một việc trong lúc tải: dữ liệu này đã cũ
            if (version != _todayLoadVersion) return;

            TodayError = error;
            if (error == "" || items.Count > 0)     // lỗi hết thì giữ danh sách cũ
            {
                TodayTasks.Clear();
                foreach (var item in items.OrderBy(t => t.IsDone)) TodayTasks.Add(item);     // việc chưa xong trước
            }
            IsTodayLoaded = true;
            NotifyToday();
        }

        private async void OnToggleTodayTask(TodayTaskItemViewModel item)
        {
            if (item.IsSaving) return;
            bool wasDone = item.IsDone;
            item.IsSaving = true;
            item.SetDone(!wasDone);         // hiện ngay, máy chủ từ chối thì trả lại
            NotifyToday();

            _todayLoadVersion++;
            var result = await StudyPlanApi.ToggleDayAsync(item.TaskId, item.Date);
            _todayLoadVersion++;
            item.IsSaving = false;

            if (result.IsSuccess && result.Data != null)
            {
                item.SetDone(result.Data.IsCompleted);
                NotifyToday();
                return;
            }

            item.SetDone(wasDone);
            NotifyToday();
            MessageBox.Show(string.IsNullOrWhiteSpace(result.Message) ? "Không lưu được trạng thái hoàn thành." : result.Message,
                            "Chưa lưu được", MessageBoxButton.OK, MessageBoxImage.Warning);
            await LoadTodayTasksAsync();    // quá thời gian chờ thì có thể máy chủ đã lưu rồi
        }
        #endregion

        #region Flashcard hôm nay
        private long _flashcardStudyToday;
        public long FlashcardStudyToday
        {
            get => _flashcardStudyToday;
            private set
            {
                if (SetProperty(ref _flashcardStudyToday, value))
                {
                    OnPropertyChanged(nameof(HasFlashcardStudy));
                    OnPropertyChanged(nameof(FlashcardSummary));
                }
            }
        }
        public bool HasFlashcardStudy => FlashcardStudyToday > 0;

        private long _flashcardDue, _flashcardNew;
        private bool _isFlashcardLoaded, _isFlashcardFailed;
        public string FlashcardTitle => $"{FlashcardStudyToday} thẻ flashcard";
        private int _deckCount;
        public int DeckCount { get => _deckCount; private set => SetProperty(ref _deckCount, value); }

        private long _totalCards;
        public long TotalCards { get => _totalCards; private set => SetProperty(ref _totalCards, value); }

        public string FlashcardSummary => DeckCount == 0
            ? "Bạn chưa có bộ thẻ nào"
            : FlashcardStudyToday == 0
                ? "Đã học xong hôm nay 🎉"
                : $"{_flashcardDue} thẻ đến hạn · {_flashcardNew} thẻ mới";
        #endregion

        public MainScreenViewModel() 
        {
            PracticeTopicCommand = new RelayCommand(p =>
            {
                if (p is ReviewScheduleItemViewModel item && item.TopicId > 0)
                    PracticeTopicRequested?.Invoke(item.SkillId, item.TopicId);
            });
            StartCommand = new RelayCommand(_ => Start());
            OpenHistoryCommand = new RelayCommand(_ => OpenHistoryRequested?.Invoke());
            SetGoalCommand = new RelayCommand(_ => OpenGoalEditor(), _ => _user != null);
            OpenStudyPlanCommand = new RelayCommand(_ => OpenStudyPlanRequested?.Invoke());
            ReviewFlashcardsCommand = new RelayCommand(_ => ReviewFlashcardsRequested?.Invoke(), _ => HasFlashcardStudy);
            OpenFlashcardsCommand = new RelayCommand(_ => OpenFlashcardsRequested?.Invoke());
        }

        // Gọi mỗi lần mở Màn hình chính
        public Task LoadAsync() => Task.WhenAll(LoadNewestResultsAsync(), LoadFlashcardSummaryAsync(),
                                                   LoadReviewScheduleAsync(), LoadTodayTasksAsync(),
                                                   LoadGoalAsync(), LoadStatsAsync());

        // Chủ đề quá hạn, rồi tới chủ đề đến lịch ôn từ hôm nay tới hết ngày thứ 7 (ngày sớm trước)
        public async Task LoadReviewScheduleAsync()
        {
            DateOnly today = StudyPlans.StudyDays.Today;
            // /progress/schedule không trả chủ đề quá hạn nên lấy thêm từ /progress/due
            var dueTask = QuizApi.GetDueTopicsAsync(QuizApi.MaxDuePageSize);
            var result = await QuizApi.GetWeekScheduleAsync(today, today.AddDays(ScheduleDays - 1));
            var due = await dueTask;
            if (!result.IsSuccess || result.Data == null)
            {
                // Lỗi thì giữ nguyên danh sách cũ, chỉ báo lỗi
                ScheduleError = string.IsNullOrWhiteSpace(result.Message) ? "Không tải được lịch ôn tập." : result.Message;
                IsScheduleLoaded = true;
                OnPropertyChanged(nameof(IsUpcomingEmpty));
                NotifyToday();
                return;
            }

            var overdue = (due.Data?.Content ?? new())
                .Where(d => d.Topic != null && d.OverdueDays > 0)
                .Select(d => new ReviewScheduleItemViewModel(d, today.AddDays(-d.OverdueDays), today));
            var items = overdue.Concat(result.Data
                .Where(d => d.DueTopicProgressResponse?.Topic != null)
                .OrderBy(d => d.NextReviewDate)
                .Select(d => new ReviewScheduleItemViewModel(d.DueTopicProgressResponse, d.NextReviewDate, today)))
                .ToList();

            var dueItems = items.Where(i => i.IsDueToday).ToList();
            var upcoming = items.Where(i => !i.IsDueToday).ToList();
            _dueTotal = dueItems.Count;
            _upcomingTotal = upcoming.Count;
            DueReviews.Clear();
            foreach (var item in dueItems.Take(MaxDueRows)) DueReviews.Add(item);
            UpcomingReviews.Clear();
            foreach (var item in upcoming.Take(MaxUpcomingRows)) UpcomingReviews.Add(item);

            ScheduleError = due.IsSuccess ? ""
                : string.IsNullOrWhiteSpace(due.Message) ? "Không tải được chủ đề quá hạn ôn." : due.Message;
            IsScheduleLoaded = true;
            OnPropertyChanged(nameof(IsUpcomingEmpty));
            OnPropertyChanged(nameof(UpcomingEmptyText));
            OnPropertyChanged(nameof(HasMoreDue));
            OnPropertyChanged(nameof(MoreDueText));
            NotifyToday();
        }

        // "Kết quả gần đây": 3 lượt nộp gần nhất, xem đủ ở Kết quả → Lịch sử làm bài
        public async Task LoadNewestResultsAsync()
        {
            var result = await QuizApi.GetAttemptsAsync(0, 3);
            if (!result.IsSuccess || result.Data == null) return;   // lỗi thì giữ nguyên danh sách cũ

            NewestResults.Clear();
            foreach (var item in AttemptMapper.ToTestResults(result.Data.Content))
                NewestResults.Add(new TestResultItemViewModel(item, r => OpenResultRequested?.Invoke(r)));
            HasNoResults = NewestResults.Count == 0;
        }

        // Số thẻ cần học hôm nay = tổng (thẻ đến hạn + thẻ mới còn được học) của mọi bộ
        public async Task LoadFlashcardSummaryAsync()
        {
            var result = await FlashcardApi.GetDecksAsync();
            if (!result.IsSuccess || result.Data == null)
            {
                _isFlashcardFailed = true;      // giữ số cũ, và không để khối "Hôm nay" kẹt ở "Đang tải…"
                NotifyToday();
                return;
            }

            _isFlashcardLoaded = true;
            _isFlashcardFailed = false;
            var stats = result.Data.Select(d => d.Stats).Where(s => s != null).ToList();
            _flashcardDue = stats.Sum(s => s!.DueToday);
            _flashcardNew = stats.Sum(s => s!.NewAvailableToday);
            DeckCount = result.Data.Count;
            TotalCards = stats.Sum(s => s!.TotalCards);
            FlashcardStudyToday = stats.Sum(s => s!.StudyToday);
            OnPropertyChanged(nameof(FlashcardSummary));
            OnPropertyChanged(nameof(FlashcardTitle));
            OnPropertyChanged(nameof(StatsLine));
            NotifyToday();
            CommandManager.InvalidateRequerySuggested();
        }
    }
}
