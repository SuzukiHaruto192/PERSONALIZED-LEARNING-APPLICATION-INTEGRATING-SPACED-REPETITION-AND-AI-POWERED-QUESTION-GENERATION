using System.Windows.Input;
using Frontend.DTO;
using Frontend.ViewModel.Account;
using Frontend.ViewModel.StudyPlans;
using Frontend.ViewModel.LearnWithAI;
using Frontend.ViewModel.LearnWithFlashcard;
using Frontend.ViewModel.MyQuizzes;   // chỉ cần nếu bạn chọn cách 2 ở câu trước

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
        private readonly MyQuizzesViewModel _myQuizzesVM = new();
        #endregion

        #region Commands
        public ICommand ShowMainScreenCommand { get; }
        public ICommand ShowLearnWithAICommand { get; }
        public ICommand ShowStatisticsCommand { get; }
        public ICommand ShowLearnWithFlashcardCommand { get; }
        public ICommand ShowAccountCommand { get; }
        public ICommand ShowStudyPlanCommand { get; }
        public ICommand ShowMyQuizzesCommand { get; }
        #endregion

        #region Trạng thái sáng của các tab
        public bool IsMainScreenActive => CurrentView == _mainScreenVM;
        public bool IsLearnWithAIActive => CurrentView == _learnWithAIVM;
        public bool IsStatisticsActive => CurrentView == _statisticsVM;
        public bool IsLearnWithFlashcardActive => CurrentView == _learnWithFlashcardVM;
        public bool IsAccountActive => CurrentView == _accountVM;
        public bool IsStudyPlanActive => CurrentView == _studyPlanVM;
        public bool IsMyQuizzesActive => CurrentView == _myQuizzesVM;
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
                    OnPropertyChanged(nameof(IsMainScreenActive));
                    OnPropertyChanged(nameof(IsLearnWithAIActive));
                    OnPropertyChanged(nameof(IsStatisticsActive));
                    OnPropertyChanged(nameof(IsLearnWithFlashcardActive));
                    OnPropertyChanged(nameof(IsAccountActive));
                    OnPropertyChanged(nameof(IsStudyPlanActive));
                    OnPropertyChanged(nameof(IsMyQuizzesActive));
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
            _mainScreenVM.OpenLearnWithAIRequested += () => ShowLearnWithAICommand.Execute(null);
            _mainScreenVM.OpenHistoryRequested += () =>
            {
                _statisticsVM.ShowHistoryTabCommand.Execute(null);
                ShowStatisticsCommand.Execute(null);
            };
            _mainScreenVM.OpenStudyPlanRequested += () => ShowStudyPlanCommand!.Execute(null);
            // Màn hình chính, Lịch học của tôi: bấm một chủ đề cần ôn -> mở form tạo đề với chủ đề đó chọn sẵn
            Action<long?, long> practiceTopic = async (skillId, topicId) =>
            {
                CurrentView = _learnWithAIVM;
                await _learnWithAIVM.LoadAsync();
                _learnWithAIVM.PracticeTopic(skillId, topicId);
            };
            _mainScreenVM.PracticeTopicRequested += practiceTopic;
            _studyPlanVM.PracticeTopicRequested += practiceTopic;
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

            ShowStudyPlanCommand = new RelayCommand(async _ =>
            {
                CurrentView = _studyPlanVM;
                await _studyPlanVM.LoadAsync();     // mỗi lần mở trang thì tải lại lịch học từ backend
            });

            ShowMyQuizzesCommand = new RelayCommand(async _ =>
            {
                CurrentView = _myQuizzesVM;
                await _myQuizzesVM.LoadAsync();     // mỗi lần mở trang thì tải lại để thấy đề vừa tạo xong
            });
            // Quiz của tôi: "Làm bài" mở đề ở Học với AI (có lượt dở dang thì backend trả lại lượt đó)
            _myQuizzesVM.StartQuizRequested += async quizId =>
            {
                CurrentView = _learnWithAIVM;
                await _learnWithAIVM.LoadAsync();
                await _learnWithAIVM.ContinueQuizAsync(quizId);
            };
            _myQuizzesVM.NewQuizRequested += () => ShowLearnWithAICommand.Execute(null);

            _accountVM.LoggedOut += () => LoggedOut?.Invoke();

            CurrentView = _mainScreenVM;
            _ = _mainScreenVM.LoadAsync();
        }
    }
}