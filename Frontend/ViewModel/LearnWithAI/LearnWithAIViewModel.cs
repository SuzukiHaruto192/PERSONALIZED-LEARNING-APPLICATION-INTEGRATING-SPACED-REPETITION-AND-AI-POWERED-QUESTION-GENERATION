using Frontend.DTO;
using Frontend.DTO.Quiz;
using System.Diagnostics;
using System.Windows;
using System.Windows.Input;

namespace Frontend.ViewModel.LearnWithAI
{
    // Trang "Học với AI": form tạo đề theo kỹ năng → làm bài → kết quả
    public class LearnWithAIViewModel : BaseViewModel
    {
        private static readonly TimeSpan PollInterval = TimeSpan.FromSeconds(2.5);
        private static readonly TimeSpan MaxWait = TimeSpan.FromMinutes(6);

        private bool _loaded;
        private CancellationTokenSource? _waitCts;
        private QuizSetupViewModel? _generatingSetup;

        #region Form theo kỹ năng
        private QuizSetupViewModel? _listening;
        public QuizSetupViewModel? Listening { get => _listening; private set => SetProperty(ref _listening, value); }

        private QuizSetupViewModel? _reading;
        public QuizSetupViewModel? Reading { get => _reading; private set => SetProperty(ref _reading, value); }

        private QuizSetupViewModel? _grammar;
        public QuizSetupViewModel? Grammar { get => _grammar; private set => SetProperty(ref _grammar, value); }

        private QuizSetupViewModel? _currentSkill;
        public QuizSetupViewModel? CurrentSkill
        {
            get => _currentSkill;
            set
            {
                if (SetProperty(ref _currentSkill, value))
                {
                    OnPropertyChanged(nameof(IsListeningSelected));
                    OnPropertyChanged(nameof(IsReadingSelected));
                    OnPropertyChanged(nameof(IsGrammarSelected));
                }
            }
        }

        public bool IsListeningSelected => CurrentSkill != null && CurrentSkill == Listening;
        public bool IsReadingSelected => CurrentSkill != null && CurrentSkill == Reading;
        public bool IsGrammarSelected => CurrentSkill != null && CurrentSkill == Grammar;
        #endregion

        #region Trạng thái tải
        private bool _isLoading;
        public bool IsLoading { get => _isLoading; private set => SetProperty(ref _isLoading, value); }

        private string _loadError = "";
        public string LoadError { get => _loadError; private set => SetProperty(ref _loadError, value); }
        #endregion

        #region Gợi ý ôn tập (FSRS)
        private string _suggestionText = "Hoàn thành một đề theo chủ đề có sẵn, EngLearn sẽ nhắc bạn ôn lại đúng lúc.";
        public string SuggestionText { get => _suggestionText; private set => SetProperty(ref _suggestionText, value); }

        private DueTopicDto? _dueTopic;
        public bool HasDueTopic => _dueTopic != null;
        #endregion

        // Thông báo nhỏ ở đầu form (vd vừa lưu nháp khi thoát bài làm)
        private string _notice = "";
        public string Notice { get => _notice; private set => SetProperty(ref _notice, value); }
        public ICommand DismissNoticeCommand { get; }

        #region Màn hình làm bài / kết quả (null = đang ở form tạo đề)
        private object? _screen;
        public object? Screen
        {
            get => _screen;
            private set { if (SetProperty(ref _screen, value)) OnPropertyChanged(nameof(IsSetupVisible)); }
        }

        public bool IsSetupVisible => Screen == null;
        #endregion

        public ICommand ShowListeningCommand { get; }
        public ICommand ShowReadingCommand { get; }
        public ICommand ShowGrammarCommand { get; }
        public ICommand ReloadCommand { get; }
        public ICommand PracticeDueCommand { get; }


        public LearnWithAIViewModel()
        {
            ShowListeningCommand = new RelayCommand(_ => CurrentSkill = Listening, _ => Listening != null);
            ShowReadingCommand = new RelayCommand(_ => CurrentSkill = Reading, _ => Reading != null);
            ShowGrammarCommand = new RelayCommand(_ => CurrentSkill = Grammar, _ => Grammar != null);
            ReloadCommand = new RelayCommand(async _ => { _loaded = false; await LoadAsync(); }, _ => !IsLoading);
            PracticeDueCommand = new RelayCommand(_ => PracticeDue(), _ => HasDueTopic);
            DismissNoticeCommand = new RelayCommand(_ => Notice = "");
        }

        #region Tải kỹ năng & chủ đề
        // Gọi mỗi lần mở trang; chỉ tải kỹ năng một lần
        public async Task LoadAsync()
        {
            if (IsLoading) return;
            if (_loaded)
            {
                await LoadDueAsync();
                return;
            }

            IsLoading = true;
            LoadError = "";
            try
            {
                var result = await QuizApi.GetSkillsAsync();
                if (!result.IsSuccess || result.Data == null)
                {
                    LoadError = string.IsNullOrWhiteSpace(result.Message) ? "Không tải được danh sách kỹ năng." : result.Message;
                    return;
                }

                // Lấy dạng bài kèm id thật từ GET /skills/{id}/formats (Grammar không có dạng bài)
                foreach (var skill in result.Data.Where(s => !string.Equals(s.Code, "GRAMMAR", StringComparison.OrdinalIgnoreCase)))
                {
                    var formats = await QuizApi.GetFormatsAsync(skill.Id);
                    if (formats.IsSuccess && formats.Data != null) skill.Formats = formats.Data;
                }

                QuizSetupViewModel? Make(string code)
                {
                    var skill = result.Data.FirstOrDefault(s => string.Equals(s.Code, code, StringComparison.OrdinalIgnoreCase));
                    return skill == null ? null : new QuizSetupViewModel(skill, GenerateAsync, () => _generatingSetup != null, CancelWait);
                }

                Listening = Make("LISTENING");
                Reading = Make("READING");
                Grammar = Make("GRAMMAR");
                CurrentSkill = Listening ?? Reading ?? Grammar;

                if (CurrentSkill == null) LoadError = "Máy chủ chưa có kỹ năng nào để luyện.";
                else _loaded = true;
            }
            finally
            {
                IsLoading = false;
                CommandManager.InvalidateRequerySuggested();
            }

            await LoadDueAsync();
        }

        // Làm tiếp một lượt dở dang (mở từ Thống kê → Lịch sử làm bài): backend trả lại đúng lượt đó kèm nháp
        public async Task ContinueQuizAsync(long quizId)
        {
            var detail = await QuizApi.GetQuizAsync(quizId);
            string? error = detail.IsSuccess && detail.Data != null
                ? await OpenQuizAsync(detail.Data)
                : (string.IsNullOrWhiteSpace(detail.Message) ? "Không tải được đề." : detail.Message);
            if (error != null)
                MessageBox.Show(error, "Không mở được bài làm", MessageBoxButton.OK, MessageBoxImage.Warning);
        }

        private async Task LoadDueAsync()
        {
            var result = await QuizApi.GetDueTopicsAsync();
            _dueTopic = result.IsSuccess ? result.Data?.Content.FirstOrDefault() : null;
            OnPropertyChanged(nameof(HasDueTopic));

            if (_dueTopic?.Topic != null)
            {
                string topic = string.IsNullOrWhiteSpace(_dueTopic.Topic.NameVi) ? _dueTopic.Topic.NameEn : _dueTopic.Topic.NameVi;
                string when = _dueTopic.OverdueDays <= 0 ? "đến hạn ôn hôm nay" : $"đã quá hạn ôn {_dueTopic.OverdueDays} ngày";
                SuggestionText = $"{_dueTopic.Skill?.Name} · {topic} {when}. Làm một đề ngắn để nhớ lâu hơn nhé!";
            }
            CommandManager.InvalidateRequerySuggested();
        }

        private void PracticeDue()
        {
            if (_dueTopic?.Topic == null) return;
            PracticeTopic(_dueTopic.Skill?.Id, _dueTopic.Topic.Id);
        }

        // Mở form tạo đề của kỹ năng đó với chủ đề chọn sẵn (dùng cả từ lịch ôn ở Màn hình chính)
        public void PracticeTopic(long? skillId, long topicId)
        {
            var setup = new[] { Listening, Reading, Grammar }
                .FirstOrDefault(s => s != null && s.SkillId == skillId);
            if (setup == null) return;
            CurrentSkill = setup;
            setup.SelectTopicById(topicId);
        }
        #endregion

        #region Tạo đề: gửi yêu cầu rồi chờ AI (hiện ngay trong form)
        private async Task GenerateAsync(QuizSetupViewModel setup, CreateQuizRequest request)
        {
            if (_generatingSetup != null) return;
            _generatingSetup = setup;
            Notice = "";
            setup.IsGenerating = true;
            setup.FormError = "";
            setup.GeneratingText = "Đang gửi yêu cầu…";
            _waitCts = new CancellationTokenSource();
            var token = _waitCts.Token;

            try
            {
                var created = await QuizApi.CreateQuizAsync(request);
                QuizDto? quiz = created.Data;
                string waitingLabel = "AI đang soạn đề";

                if (!created.IsSuccess || quiz == null)
                {
                    // Đang có đề khác chưa tạo xong: chờ luôn đề đó
                    if (created.Code == ErrorCodes.QuizGenerationInProgress)
                    {
                        var pending = await QuizApi.GetGeneratingQuizzesAsync();
                        quiz = pending.Data?.Content.FirstOrDefault();
                        waitingLabel = "Bạn đang có một đề khác chưa tạo xong, đang chờ đề đó";
                    }
                    if (quiz == null)
                    {
                        setup.ApplyServerErrors(created);
                        return;
                    }
                }

                var watch = Stopwatch.StartNew();
                var lastPoll = TimeSpan.Zero;
                int failedPolls = 0;
                while (quiz.Status == QuizDto.Generating)
                {
                    setup.GeneratingText = $"{waitingLabel}… {watch.Elapsed:m\\:ss}";
                    if (watch.Elapsed > MaxWait)
                    {
                        setup.FormError = "Tạo đề lâu hơn bình thường. Đề vẫn đang được tạo ở máy chủ, bạn thử lại sau ít phút nhé.";
                        return;
                    }

                    await Task.Delay(1000, token);
                    if (watch.Elapsed - lastPoll < PollInterval) continue;
                    lastPoll = watch.Elapsed;

                    var poll = await QuizApi.GetQuizAsync(quiz.Id);
                    token.ThrowIfCancellationRequested();
                    if (poll.IsSuccess && poll.Data != null)
                    {
                        quiz = poll.Data;
                        failedPolls = 0;
                    }
                    else if (++failedPolls >= 5)
                    {
                        setup.FormError = string.IsNullOrWhiteSpace(poll.Message) ? "Mất kết nối khi chờ tạo đề." : poll.Message;
                        return;
                    }
                }

                if (quiz.Status == QuizDto.Failed)
                {
                    setup.FormError = "AI chưa tạo được đề này. Bấm \"Tạo đề\" để thử lại.";
                    return;
                }

                setup.GeneratingText = "Đề đã sẵn sàng, đang mở bài làm…";
                string? error = await OpenQuizAsync(quiz);
                if (error != null) setup.FormError = error;
            }
            catch (OperationCanceledException)
            {
                setup.FormError = "Đã dừng chờ. Đề vẫn được tạo tiếp ở máy chủ; tạo đề mới sẽ tiếp tục chờ đề đó.";
            }
            finally
            {
                setup.IsGenerating = false;
                _generatingSetup = null;
                _waitCts?.Dispose();
                _waitCts = null;
                CommandManager.InvalidateRequerySuggested();
            }
        }

        private void CancelWait() => _waitCts?.Cancel();
        #endregion

        #region Làm bài & kết quả
        // Trả về câu báo lỗi, null = thành công
        private async Task<string?> OpenQuizAsync(QuizDto quiz)
        {
            if (quiz.Passages == null)
            {
                var detail = await QuizApi.GetQuizAsync(quiz.Id);
                if (!detail.IsSuccess || detail.Data == null) return detail.Message;
                quiz = detail.Data;
            }

            var attempt = await QuizApi.StartAttemptAsync(quiz.Id);
            if (!attempt.IsSuccess || attempt.Data == null)
                return string.IsNullOrWhiteSpace(attempt.Message) ? "Không bắt đầu được lượt làm bài." : attempt.Message;

            Notice = "";
            Screen = new QuizSessionViewModel(quiz, attempt.Data, OnSubmittedAsync, onExit: () =>
            {
                BackToSetup();
                Notice = $"Đã lưu nháp bài \"{quiz.Title}\". Bạn làm tiếp ở Thống kê kết quả → Lịch sử làm bài → Đang làm dở.";
            });
            return null;
        }

        private async Task OnSubmittedAsync(QuizSessionViewModel session, AttemptDto result)
        {
            QuizDto quiz = session.Quiz;
            Screen = new QuizResultViewModel(quiz, result, retry: () => _ = RetryAsync(quiz), newQuiz: BackToSetup);
            await LoadDueAsync();       // lịch ôn vừa được cập nhật
        }

        // Làm lại một đề (gọi từ màn kết quả hoặc từ trang Thống kê)
        public async Task RetryAsync(QuizDto quiz)
        {
            string? error = await OpenQuizAsync(quiz);
            if (error != null)
                MessageBox.Show(error, "Không làm lại được", MessageBoxButton.OK, MessageBoxImage.Warning);
        }

        private void BackToSetup()
        {
            if (Screen is QuizSessionViewModel session) session.Stop();
            Screen = null;
        }
        #endregion
    }
}
