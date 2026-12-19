using Frontend.DTO;
using Frontend.DTO.Quiz;
using System.Collections.ObjectModel;
using System.Windows;
using System.Windows.Input;

namespace Frontend.ViewModel.MyQuizzes
{
    record SkillFilterOption(short? Id, string Name);
    record StatusFilterOption(string? Status, string Name);

    // Trang "Quiz của tôi": GET /api/v1/quizzes (phân trang + lọc), làm bài, xoá đề
    class MyQuizzesViewModel : BaseViewModel
    {
        private const int PageSize = 20;
        private int _nextPage;
        private int _loadVersion;       // bỏ kết quả của lần tải cũ khi người dùng đổi bộ lọc liên tục

        // MainWindow chuyển sang Học với AI khi nhận các sự kiện này
        public event Action<long>? StartQuizRequested;
        public event Action? NewQuizRequested;

        public ObservableCollection<QuizItemViewModel> Quizzes { get; } = new();
        public ObservableCollection<SkillFilterOption> SkillFilters { get; } = new() { new(null, "Tất cả") };

        public IReadOnlyList<StatusFilterOption> StatusFilters { get; } = new StatusFilterOption[]
        {
            new(null, "Tất cả"),
            new(QuizDto.Ready, "Sẵn sàng"),
            new(QuizDto.Generating, "Đang tạo"),
            new(QuizDto.Failed, "Tạo lỗi"),
        };

        #region Bộ lọc
        private SkillFilterOption? _selectedSkill;
        public SkillFilterOption? SelectedSkill
        {
            get => _selectedSkill;
            set { if (SetProperty(ref _selectedSkill, value) && value != null) _ = ReloadAsync(); }
        }

        private StatusFilterOption? _selectedStatus;
        public StatusFilterOption? SelectedStatus
        {
            get => _selectedStatus;
            set { if (SetProperty(ref _selectedStatus, value) && value != null) _ = ReloadAsync(); }
        }

        private string _keyword = "";
        public string Keyword { get => _keyword; set => SetProperty(ref _keyword, value); }
        #endregion

        #region Trạng thái
        private bool _isLoading;
        public bool IsLoading { get => _isLoading; private set => SetProperty(ref _isLoading, value); }

        private bool _hasMore;
        public bool HasMore { get => _hasMore; private set => SetProperty(ref _hasMore, value); }

        private long _total;
        public long Total { get => _total; private set => SetProperty(ref _total, value); }

        private string _error = "";
        public string Error { get => _error; private set => SetProperty(ref _error, value); }

        public bool IsEmpty => !IsLoading && Quizzes.Count == 0 && string.IsNullOrEmpty(Error);
        public string SummaryText => $"{Total} đề";
        #endregion

        public ICommand SearchCommand { get; }
        public ICommand RefreshCommand { get; }
        public ICommand LoadMoreCommand { get; }
        public ICommand StartCommand { get; }       // tham số: QuizItemViewModel
        public ICommand DeleteCommand { get; }      // tham số: QuizItemViewModel
        public ICommand NewQuizCommand { get; }

        public MyQuizzesViewModel()
        {
            _selectedSkill = SkillFilters[0];
            _selectedStatus = StatusFilters[0];

            SearchCommand = new RelayCommand(_ => _ = ReloadAsync());
            RefreshCommand = new RelayCommand(_ => _ = ReloadAsync(), _ => !IsLoading);
            LoadMoreCommand = new RelayCommand(_ => _ = LoadPageAsync(_loadVersion), _ => HasMore && !IsLoading);
            StartCommand = new RelayCommand(
                p => { if (p is QuizItemViewModel q) StartQuizRequested?.Invoke(q.Id); },
                p => p is QuizItemViewModel q && q.IsReady);
            DeleteCommand = new RelayCommand(
                async p => { if (p is QuizItemViewModel q) await DeleteAsync(q); },
                p => p is QuizItemViewModel q && q.CanDelete && !q.IsBusy);
            NewQuizCommand = new RelayCommand(_ => NewQuizRequested?.Invoke());

            Quizzes.CollectionChanged += (_, _) => OnPropertyChanged(nameof(IsEmpty));
        }

        // Gọi mỗi lần mở trang: tải kỹ năng (lần đầu) rồi tải lại danh sách
        public async Task LoadAsync()
        {
            if (SkillFilters.Count == 1)
            {
                var skills = await QuizApi.GetSkillsAsync();
                if (skills.IsSuccess && skills.Data != null)
                    foreach (var s in skills.Data)
                        SkillFilters.Add(new SkillFilterOption(s.Id, s.Name));
            }
            await ReloadAsync();
        }

        private async Task ReloadAsync()
        {
            int version = ++_loadVersion;
            _nextPage = 0;
            Quizzes.Clear();
            HasMore = false;
            await LoadPageAsync(version);
        }

        private async Task LoadPageAsync(int version)
        {
            IsLoading = true;
            Error = "";
            OnPropertyChanged(nameof(IsEmpty));
            try
            {
                var result = await QuizApi.SearchMyQuizzesAsync(
                    _nextPage, PageSize, SelectedSkill?.Id, SelectedStatus?.Status, Keyword);
                if (version != _loadVersion) return;      // đã có lần tải mới hơn

                if (!result.IsSuccess || result.Data == null)
                {
                    Error = string.IsNullOrWhiteSpace(result.Message) ? "Không tải được danh sách đề." : result.Message;
                    return;
                }

                foreach (var q in result.Data.Content)
                    Quizzes.Add(new QuizItemViewModel(q));
                _nextPage++;
                Total = result.Data.TotalElements;
                HasMore = Quizzes.Count < Total;
                OnPropertyChanged(nameof(SummaryText));
            }
            finally
            {
                if (version == _loadVersion) IsLoading = false;
                OnPropertyChanged(nameof(IsEmpty));
                CommandManager.InvalidateRequerySuggested();
            }
        }

        private async Task DeleteAsync(QuizItemViewModel item)
        {
            var confirm = MessageBox.Show(
                $"Xoá đề \"{item.Title}\"? Thao tác này không hoàn tác được.",
                "Xoá đề", MessageBoxButton.YesNo, MessageBoxImage.Question);
            if (confirm != MessageBoxResult.Yes) return;

            item.IsBusy = true;
            try
            {
                var result = await QuizApi.DeleteQuizAsync(item.Id);
                if (result.IsSuccess)
                {
                    Quizzes.Remove(item);
                    Total = Math.Max(0, Total - 1);
                    OnPropertyChanged(nameof(SummaryText));
                }
                else
                {
                    string msg = string.IsNullOrWhiteSpace(result.Message) ? "Không xoá được đề." : result.Message;
                    MessageBox.Show(msg, "Không xoá được", MessageBoxButton.OK, MessageBoxImage.Warning);
                }
            }
            finally
            {
                item.IsBusy = false;
                CommandManager.InvalidateRequerySuggested();
            }
        }
    }
}
