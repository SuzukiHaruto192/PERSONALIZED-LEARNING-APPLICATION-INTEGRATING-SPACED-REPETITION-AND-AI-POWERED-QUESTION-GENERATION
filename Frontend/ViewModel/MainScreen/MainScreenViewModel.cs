using Frontend.DTO.Flashcard;
using Frontend.DTO.Quiz;
using Frontend.Model;
using System.Collections.ObjectModel;
using System.Windows.Input;

namespace Frontend.ViewModel
{
    class MainScreenViewModel : BaseViewModel
    {
        public ICommand PracticeTopicCommand { get; }
        public ICommand ReviewFlashcardsCommand { get; }
        public ICommand OpenFlashcardsCommand { get; }

        // MainWindow chuyển trang khi nhận các sự kiện này
        public event Action? ReviewFlashcardsRequested;
        public event Action? OpenFlashcardsRequested;
        public event Action<TestResult>? OpenResultRequested;
        public event Action<long?, long>? PracticeTopicRequested;    // (skillId, topicId)

        #region Properties
        public ObservableCollection<TestResultItemViewModel> NewestResults { get; } = new ObservableCollection<TestResultItemViewModel>();
        #endregion

        #region Lịch ôn tập 7 ngày tới (GET /progress/schedule)
        // Số ngày xem trước, tính cả hôm nay (backend cho tối đa QuizApi.MaxScheduleRangeDays ngày chênh lệch)
        public const int ScheduleDays = 7;
        // Số ô hiện trên thẻ
        private const int ScheduleTiles = 4;

        public ObservableCollection<ReviewScheduleItemViewModel> ReviewSchedule { get; } = new();

        private int _scheduleTotal, _scheduleToday;

        private bool _isScheduleLoaded;
        public bool IsScheduleLoaded { get => _isScheduleLoaded; private set => SetProperty(ref _isScheduleLoaded, value); }

        private string _scheduleError = "";
        public string ScheduleError
        {
            get => _scheduleError;
            private set { if (SetProperty(ref _scheduleError, value)) OnPropertyChanged(nameof(HasScheduleError)); }
        }
        public bool HasScheduleError => !string.IsNullOrEmpty(ScheduleError);

        // Đã tải xong, không lỗi và không có chủ đề nào
        public bool IsScheduleEmpty => IsScheduleLoaded && !HasScheduleError && _scheduleTotal == 0;

        public string ScheduleSummary => _scheduleTotal == 0
            ? ""
            : _scheduleToday > 0
                ? $"{_scheduleToday} chủ đề hôm nay · {_scheduleTotal} chủ đề trong {ScheduleDays} ngày"
                : $"{_scheduleTotal} chủ đề trong {ScheduleDays} ngày";

        public string ScheduleMoreText => _scheduleTotal > ScheduleTiles ? $"+{_scheduleTotal - ScheduleTiles} chủ đề khác" : "";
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
            ReviewFlashcardsCommand = new RelayCommand(_ => ReviewFlashcardsRequested?.Invoke(), _ => HasFlashcardStudy);
            OpenFlashcardsCommand = new RelayCommand(_ => OpenFlashcardsRequested?.Invoke());
        }

        // Gọi mỗi lần mở Màn hình chính
        public Task LoadAsync() => Task.WhenAll(LoadNewestResultsAsync(), LoadFlashcardSummaryAsync(), LoadReviewScheduleAsync());

        // Chủ đề đến lịch ôn từ hôm nay tới hết ngày thứ 7 (ngày sớm trước)
        public async Task LoadReviewScheduleAsync()
        {
            DateOnly today = StudyPlans.StudyDays.Today;
            var result = await QuizApi.GetWeekScheduleAsync(today, today.AddDays(ScheduleDays - 1));
            if (!result.IsSuccess || result.Data == null)
            {
                // Lỗi thì giữ nguyên danh sách cũ, chỉ báo lỗi
                ScheduleError = string.IsNullOrWhiteSpace(result.Message) ? "Không tải được lịch ôn tập." : result.Message;
                IsScheduleLoaded = true;
                OnPropertyChanged(nameof(IsScheduleEmpty));
                return;
            }

            var items = result.Data
                .Where(d => d.DueTopicProgressResponse?.Topic != null)
                .OrderBy(d => d.NextReviewDate)
                .Select(d => new ReviewScheduleItemViewModel(d, today))
                .ToList();

            _scheduleTotal = items.Count;
            _scheduleToday = items.Count(i => i.IsDueToday);
            ReviewSchedule.Clear();
            foreach (var item in items.Take(ScheduleTiles))
                ReviewSchedule.Add(item);

            ScheduleError = "";
            IsScheduleLoaded = true;
            OnPropertyChanged(nameof(IsScheduleEmpty));
            OnPropertyChanged(nameof(ScheduleSummary));
            OnPropertyChanged(nameof(ScheduleMoreText));
        }

        // "Kết quả luyện thi mới nhất": 6 lượt nộp gần nhất từ Backend
        public async Task LoadNewestResultsAsync()
        {
            var result = await QuizApi.GetAttemptsAsync(0, 6);
            if (!result.IsSuccess || result.Data == null) return;   // lỗi thì giữ nguyên danh sách cũ

            NewestResults.Clear();
            foreach (var item in AttemptMapper.ToTestResults(result.Data.Content))
                NewestResults.Add(new TestResultItemViewModel(item, r => OpenResultRequested?.Invoke(r)));
        }

        // Số thẻ cần học hôm nay = tổng (thẻ đến hạn + thẻ mới còn được học) của mọi bộ
        public async Task LoadFlashcardSummaryAsync()
        {
            var result = await FlashcardApi.GetDecksAsync();
            if (!result.IsSuccess || result.Data == null) return;

            var stats = result.Data.Select(d => d.Stats).Where(s => s != null).ToList();
            _flashcardDue = stats.Sum(s => s!.DueToday);
            _flashcardNew = stats.Sum(s => s!.NewAvailableToday);
            DeckCount = result.Data.Count;
            TotalCards = stats.Sum(s => s!.TotalCards);
            FlashcardStudyToday = stats.Sum(s => s!.StudyToday);
            OnPropertyChanged(nameof(FlashcardSummary));
            CommandManager.InvalidateRequerySuggested();
        }
    }
}
