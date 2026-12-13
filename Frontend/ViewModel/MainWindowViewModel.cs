using System.Windows.Input;
using Frontend.DTO;
using Frontend.ViewModel.Account;
using Frontend.ViewModel.StudyPlans;
using Frontend.ViewModel.LearnWithAI;
using Frontend.ViewModel.LearnWithFlashcard;   // chỉ cần nếu bạn chọn cách 2 ở câu trước

namespace Frontend.ViewModel
{
    class MainWindowViewModel : BaseViewModel
    {
        #region ViewModel của từng trang
        private readonly MainScreenViewModel _mainScreenVM = new();
        private readonly LearnWithAIViewModel _learnWithAIVM = new();
        private readonly StatisticsViewModel _statisticsVM = new();
        private readonly LearnWithFlashcardViewModel _learnWithFlashcardVM= new();
        private readonly AccountViewModel _accountVM = new();
        private readonly StudyPlanViewModel _studyPlanVM = new();
        #endregion

        #region Commands
        public ICommand ShowMainScreenCommand { get; }
        public ICommand ShowLearnWithAICommand { get; }
        public ICommand ShowStatisticsCommand { get; }
        public ICommand ShowLearnWithFlashcardCommand { get; }
        public ICommand ShowAccountCommand { get; }
        public ICommand ShowStudyPlanCommand { get; }
        #endregion

        #region Trạng thái sáng của các tab
        public bool IsLearnWithAIActive => CurrentView == _learnWithAIVM;
        public bool IsStatisticsActive => CurrentView == _statisticsVM;
        public bool IsLearnWithFlashcardActive => CurrentView == _learnWithFlashcardVM;
        public bool IsAccountActive => CurrentView == _accountVM;
        public bool IsStudyPlanActive => CurrentView == _studyPlanVM;
        #endregion

        // Chữ cái đầu của username hiện trên nút tài khoản
        public string UserInitial => string.IsNullOrEmpty(Session.Username) ? "?" : Session.Username[..1].ToUpper();

        // Đăng xuất / hết phiên: MainWindow mở lại màn hình đăng nhập
        public event Action? LoggedOut;

        private object? _currentView;
        public object? CurrentView
        {
            get => _currentView;
            set
            {
                if (SetProperty(ref _currentView, value))
                {
                    OnPropertyChanged(nameof(IsLearnWithAIActive));
                    OnPropertyChanged(nameof(IsStatisticsActive));
                    OnPropertyChanged(nameof(IsLearnWithFlashcardActive));
                    OnPropertyChanged(nameof(IsAccountActive));
                    OnPropertyChanged(nameof(IsStudyPlanActive));
                }
            }
        }

        public MainWindowViewModel()
        {
            ShowMainScreenCommand = new RelayCommand(async _ =>
            {
                CurrentView = _mainScreenVM;
                await _mainScreenVM.LoadAsync();    // kết quả mới nhất + số thẻ flashcard cần học
            });
            ShowLearnWithAICommand = new RelayCommand(async _ =>
            {
                CurrentView = _learnWithAIVM;
                await _learnWithAIVM.LoadAsync();   // tải kỹ năng, chủ đề và gợi ý ôn tập
            });
            ShowStatisticsCommand = new RelayCommand(async _ =>
            {
                CurrentView = _statisticsVM;
                await _statisticsVM.LoadAsync();    // mỗi lần mở trang thì tải lại để thấy bài vừa nộp
            });

            // Từ màn xem lại bài làm ở Thống kê: chuyển sang Học với AI
            _statisticsVM.RetryQuizRequested += async quiz =>
            {
                CurrentView = _learnWithAIVM;
                await _learnWithAIVM.LoadAsync();
                await _learnWithAIVM.RetryAsync(quiz);
            };
            _statisticsVM.NewQuizRequested += () => ShowLearnWithAICommand.Execute(null);
            _statisticsVM.ContinueQuizRequested += async quizId =>
            {
                CurrentView = _learnWithAIVM;
                await _learnWithAIVM.LoadAsync();
                await _learnWithAIVM.ContinueQuizAsync(quizId);
            };
            ShowLearnWithFlashcardCommand = new RelayCommand(async _ =>
            {
                CurrentView = _learnWithFlashcardVM;
                await _learnWithFlashcardVM.LoadAsync();
            });

            // Màn hình chính: "Ôn ngay" mở phiên học của mọi bộ thẻ
            _mainScreenVM.ReviewFlashcardsRequested += async () =>
            {
                CurrentView = _learnWithFlashcardVM;
                await _learnWithFlashcardVM.LoadAsync();
                await _learnWithFlashcardVM.StartReviewAsync(null);
            };
            _mainScreenVM.OpenFlashcardsRequested += () => ShowLearnWithFlashcardCommand.Execute(null);
            // Màn hình chính: bấm một chủ đề trong lịch ôn tập -> mở form tạo đề với chủ đề đó chọn sẵn
            _mainScreenVM.PracticeTopicRequested += async (skillId, topicId) =>
            {
                CurrentView = _learnWithAIVM;
                await _learnWithAIVM.LoadAsync();
                _learnWithAIVM.PracticeTopic(skillId, topicId);
            };
            // Màn hình chính: "Xem chi tiết" một kết quả gần đây
            _mainScreenVM.OpenResultRequested += async result =>
            {
                CurrentView = _statisticsVM;
                await _statisticsVM.LoadAsync();
                await _statisticsVM.OpenDetailAsync(result);
            };
            ShowAccountCommand = new RelayCommand(async _ =>
            {
                CurrentView = _accountVM;
                await _accountVM.LoadAsync();   // mỗi lần mở trang thì lấy dữ liệu mới nhất
            });

            ShowStudyPlanCommand = new RelayCommand(_ => CurrentView = _studyPlanVM);

            _accountVM.LoggedOut += () => LoggedOut?.Invoke();

            CurrentView = _mainScreenVM;
            _ = _mainScreenVM.LoadAsync();
        }
    }
}