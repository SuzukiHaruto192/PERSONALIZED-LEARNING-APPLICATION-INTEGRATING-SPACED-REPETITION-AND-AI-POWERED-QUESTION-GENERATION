using Frontend.DTO.Flashcard;
using Frontend.DTO.Quiz;
using Frontend.Model;
using System.Collections.ObjectModel;
using System.Windows.Input;

namespace Frontend.ViewModel
{
    class MainScreenViewModel : BaseViewModel
    {
        public ICommand TaskCompleteCommand { get; }
        public ICommand ReviewFlashcardsCommand { get; }
        public ICommand OpenFlashcardsCommand { get; }

        // MainWindow chuyển trang khi nhận các sự kiện này
        public event Action? ReviewFlashcardsRequested;
        public event Action? OpenFlashcardsRequested;
        public event Action<TestResult>? OpenResultRequested;

        #region Properties
        public ObservableCollection<StudyScheduleViewModel> TodaySchedule {  get; } = new ObservableCollection<StudyScheduleViewModel>();
        public ObservableCollection<TestResultItemViewModel> NewestResults { get; } = new ObservableCollection<TestResultItemViewModel>();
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
            TaskCompleteCommand = new RelayCommand(ExecuteTaskComplete);
            ReviewFlashcardsCommand = new RelayCommand(_ => ReviewFlashcardsRequested?.Invoke(), _ => HasFlashcardStudy);
            OpenFlashcardsCommand = new RelayCommand(_ => OpenFlashcardsRequested?.Invoke());

            //Du lieu mau
            var studyScheduleData = new List<StudySchedule>()
            {
                new() { Title = "Từ vựng",   Duration = "20 phút", Frequency="Hằng ngày", IsDone = true },
                new() { Title = "Listening", Duration = "30 phút", Frequency ="Thứ 2, 3, 4" },
                new() { Title = "Writing",   Duration = "45 phút", Frequency = "Chủ nhật"},
                new() { Title = "Speaking với AI", Duration = "15 phút", Frequency="Thứ 6" }
            };

            //end du lieu mau

            foreach (var item in studyScheduleData)
            {
                TodaySchedule.Add(new StudyScheduleViewModel(item));
            }

        }

        // Gọi mỗi lần mở Màn hình chính
        public Task LoadAsync() => Task.WhenAll(LoadNewestResultsAsync(), LoadFlashcardSummaryAsync());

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

        private void ExecuteTaskComplete(object? parameter)
        {
            if (parameter is StudyScheduleViewModel item)
                item.IsDone = !item.IsDone;
        }
    }
}
