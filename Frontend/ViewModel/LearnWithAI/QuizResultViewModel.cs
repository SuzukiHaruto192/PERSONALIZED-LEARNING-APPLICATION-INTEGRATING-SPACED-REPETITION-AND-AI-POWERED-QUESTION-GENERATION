using Frontend.DTO.Quiz;
using System.Collections.ObjectModel;
using System.Globalization;
using System.Windows.Input;

namespace Frontend.ViewModel.LearnWithAI
{
    public enum AnswerState { Correct, Wrong, Skipped, Pending, Graded, Failed }     // 3 mục cuối: bài viết chờ chấm / đã có band / chấm lỗi

    public class ResultOptionViewModel
    {
        public string Label { get; init; } = "";
        public string Content { get; init; } = "";
        public bool IsCorrect { get; init; }
        public bool IsChosen { get; init; }

        // Correct: đáp án đúng | WrongChosen: bạn chọn nhưng sai | Normal
        public string State => IsCorrect ? "Correct" : IsChosen ? "WrongChosen" : "Normal";
    }

    // Một tiêu chí chấm bài viết
    public class CriterionViewModel
    {
        public string Name { get; init; } = "";
        public double Band { get; init; }
        public string BandText => Band.ToString("0.#", CultureInfo.InvariantCulture);
        public double Percent => Math.Clamp(Band / 9 * 100, 0, 100);
        public string Comment { get; init; } = "";
    }

    // Band và nhận xét của AI cho một bài viết
    public class EssayGradeViewModel
    {
        public string BandText { get; }
        public List<CriterionViewModel> Criteria { get; } = new();
        public string OverallComment { get; }
        public List<string> Strengths { get; }
        public bool HasStrengths => Strengths.Count > 0;
        public List<string> Improvements { get; }
        public bool HasImprovements => Improvements.Count > 0;
        public List<CorrectionDto> Corrections { get; }
        public bool HasCorrections => Corrections.Count > 0;

        public EssayGradeViewModel(double band, EssayFeedbackDto? feedback)
        {
            BandText = band.ToString("0.0", CultureInfo.InvariantCulture);
            Add("Trả lời yêu cầu đề (Task Response)", feedback?.TaskResponse);
            Add("Mạch lạc và liên kết (Coherence & Cohesion)", feedback?.CoherenceCohesion);
            Add("Vốn từ vựng (Lexical Resource)", feedback?.LexicalResource);
            Add("Ngữ pháp (Grammatical Range & Accuracy)", feedback?.GrammaticalRange);
            OverallComment = feedback?.OverallComment ?? "";
            Strengths = feedback?.Strengths ?? new();
            Improvements = feedback?.Improvements ?? new();
            Corrections = feedback?.Corrections ?? new();
        }

        private void Add(string name, CriterionDto? c)
        {
            if (c?.Band is double band)
                Criteria.Add(new CriterionViewModel { Name = name, Band = band, Comment = c.Comment ?? "" });
        }
    }

    public class ResultQuestionViewModel : BaseViewModel
    {
        public long QuestionId { get; init; }
        public int Number { get; init; }
        public string Content { get; init; } = "";
        public bool IsChoice { get; init; }
        public bool IsEssay { get; init; }
        public bool IsFillBlank => !IsChoice && !IsEssay;
        public int WordCount { get; init; }
        public string EssayLabel => $"Bài viết của bạn ({WordCount} từ)";
        public List<ResultOptionViewModel> Options { get; init; } = new();

        public string UserAnswerText { get; init; } = "";
        public string CorrectText { get; init; } = "";
        public string Explanation { get; init; } = "";
        public bool HasExplanation => !string.IsNullOrWhiteSpace(Explanation);
        public string GrammarTopic { get; init; } = "";
        public bool HasGrammarTopic => !string.IsNullOrWhiteSpace(GrammarTopic);

        public AnswerState State { get; private set; }

        private EssayGradeViewModel? _grade;
        public EssayGradeViewModel? Grade { get => _grade; private set => SetProperty(ref _grade, value); }
        public bool HasGrade => Grade != null;

        public void SetState(AnswerState state, EssayGradeViewModel? grade = null)
        {
            State = state;
            Grade = grade;
            OnPropertyChanged(nameof(State));
            OnPropertyChanged(nameof(StateKey));
            OnPropertyChanged(nameof(StateText));
            OnPropertyChanged(nameof(HasGrade));
        }

        // Bài viết: cập nhật theo trạng thái chấm mới nhất của backend
        public void ApplyGrading(AttemptAnswerDto? answer)
        {
            if (!IsEssay || answer == null || string.IsNullOrWhiteSpace(answer.AnswerText)) return;
            if (answer.GradingStatus == GradingStatuses.Graded && answer.Score is double band)
                SetState(AnswerState.Graded, new EssayGradeViewModel(band, answer.Feedback));
            else
                SetState(answer.GradingStatus == GradingStatuses.Failed ? AnswerState.Failed : AnswerState.Pending);
        }

        public string StateKey => State.ToString();
        public string StateText => State switch
        {
            AnswerState.Correct => "Đúng",
            AnswerState.Wrong => "Sai",
            AnswerState.Pending => "Đang chấm",
            AnswerState.Graded => $"Band {Grade?.BandText}",
            AnswerState.Failed => "Chấm lỗi",
            _ => "Bỏ qua"
        };
    }

    public class ResultPassageViewModel : BaseViewModel
    {
        public long PassageId { get; init; }
        public string Title { get; init; } = "";

        #region Lưu từ vào flashcard (bôi đen trong đoạn văn / lời thoại)
        public bool CanSaveWords { get; init; }
        public Func<ResultPassageViewModel, Task>? SaveWord { get; init; }

        private string _selectedPhrase = "";
        public string SelectedPhrase
        {
            get => _selectedPhrase;
            set { if (SetProperty(ref _selectedPhrase, value ?? "")) CommandManager.InvalidateRequerySuggested(); }
        }

        private ICommand? _saveWordCommand;
        public ICommand SaveWordCommand => _saveWordCommand ??= new RelayCommand(
            async _ => { if (SaveWord != null) await SaveWord(this); },
            _ => CanSaveWords && !string.IsNullOrWhiteSpace(SelectedPhrase));
        #endregion
        public string Content { get; init; } = "";
        public string ContentLabel { get; init; } = "";
        public string? AudioUrl { get; init; }
        public bool HasContent => !string.IsNullOrWhiteSpace(Content);
        public bool HasAudio => !string.IsNullOrWhiteSpace(AudioUrl);
        public List<ResultQuestionViewModel> AllQuestions { get; } = new();
        public ObservableCollection<ResultQuestionViewModel> VisibleQuestions { get; } = new();
        public bool HasVisible => VisibleQuestions.Count > 0;

        public ICommand ToggleContentCommand { get; }

        public ResultPassageViewModel()
        {
            ToggleContentCommand = new RelayCommand(_ => IsContentExpanded = !IsContentExpanded);
        }

        private bool _isContentExpanded;
        public bool IsContentExpanded
        {
            get => _isContentExpanded;
            set { if (SetProperty(ref _isContentExpanded, value)) OnPropertyChanged(nameof(ToggleText)); }
        }

        public string ToggleText => IsContentExpanded ? $"Ẩn {ContentLabel.ToLower()}" : $"Xem {ContentLabel.ToLower()}";

        public void ApplyFilter(AnswerState? state)
        {
            VisibleQuestions.Clear();
            foreach (var q in AllQuestions.Where(q => state == null || q.State == state))
                VisibleQuestions.Add(q);
            OnPropertyChanged(nameof(HasVisible));
        }
    }

    // Màn hình kết quả sau khi nộp bài
    public class QuizResultViewModel : BaseViewModel
    {
        // Hộp thoại lưu từ vào flashcard và thông báo đã lưu
        public FlashcardSaver WordSaver { get; } = new();

        public QuizDto Quiz { get; }

        public string Title => Quiz.Title;
        public string SkillName => Quiz.Skill?.Name ?? "";
        public string TopicText => Quiz.Topic?.Name ?? Quiz.CustomTopic ?? "";

        public double Score { get; }
        // Đề Writing: AI chấm theo band 0 - 9 ở nền, ẩn phần đúng / sai và hiện số từ
        public bool IsWriting { get; }
        public bool IsObjective => !IsWriting;
        public int EssayWordCount { get; }
        public bool HasRing => IsObjective || Band != null;

        #region Chấm bài viết
        private static readonly TimeSpan PollInterval = TimeSpan.FromSeconds(3);
        private static readonly TimeSpan PollLimit = TimeSpan.FromMinutes(5);
        private readonly long _attemptId;
        private readonly Action? _onGraded;
        private CancellationTokenSource? _polling;

        public double? Band { get; private set; }

        private string? _gradingStatus;             // null: không có bài viết nào cần chấm
        public bool IsGrading => _gradingStatus == GradingStatuses.Pending;
        public bool IsGradingFailed => _gradingStatus == GradingStatuses.Failed;

        private string _gradingError = "";
        public string GradingError
        {
            get => _gradingError;
            private set { if (SetProperty(ref _gradingError, value)) OnPropertyChanged(nameof(HasGradingError)); }
        }
        public bool HasGradingError => GradingError != "";

        // Chấm lỗi → yêu cầu chấm lại; chờ quá lâu / mất mạng → kiểm tra lại kết quả
        public string GradingActionText => IsGradingFailed ? "Chấm lại" : "Kiểm tra lại";
        public ICommand GradingActionCommand { get; }

        // View gọi khi hiện / ẩn, để không hỏi backend khi người dùng đã rời màn hình
        public void StartPolling()
        {
            if (!IsGrading || _polling != null) return;
            GradingError = "";
            _ = PollAsync(_polling = new CancellationTokenSource());
        }

        public void StopPolling()
        {
            _polling?.Cancel();
            _polling = null;
        }

        private async Task PollAsync(CancellationTokenSource cts)
        {
            var deadline = DateTime.UtcNow + PollLimit;
            int failures = 0;
            string error = "Bài chấm lâu hơn bình thường. Bạn có thể quay lại xem sau trong Thống kê kết quả.";
            try
            {
                while (DateTime.UtcNow < deadline)
                {
                    await Task.Delay(PollInterval, cts.Token);
                    var response = await QuizApi.GetAttemptAsync(_attemptId);
                    if (cts.IsCancellationRequested) return;
                    if (response.IsSuccess && response.Data != null)
                    {
                        failures = 0;
                        ApplyGrading(response.Data);
                        if (IsGrading) continue;
                        if (Band != null) _onGraded?.Invoke();
                        return;
                    }
                    if (++failures >= 3)
                    {
                        error = string.IsNullOrWhiteSpace(response.Message) ? "Không tải được kết quả chấm." : response.Message;
                        break;
                    }
                }
                GradingError = error;
            }
            catch (OperationCanceledException) { }
            finally
            {
                if (_polling == cts) _polling = null;
                CommandManager.InvalidateRequerySuggested();
            }
        }

        private bool _isRequesting;
        private async Task RunGradingActionAsync()
        {
            if (!IsGradingFailed)
            {
                StartPolling();
                return;
            }
            _isRequesting = true;
            CommandManager.InvalidateRequerySuggested();
            try
            {
                var response = await QuizApi.RegradeAttemptAsync(_attemptId);
                if (response.IsSuccess && response.Data != null)
                {
                    ApplyGrading(response.Data);
                    StartPolling();
                }
                else GradingError = string.IsNullOrWhiteSpace(response.Message) ? "Không gửi được yêu cầu chấm lại." : response.Message;
            }
            finally
            {
                _isRequesting = false;
                CommandManager.InvalidateRequerySuggested();
            }
        }

        private void ApplyGrading(AttemptDto attempt)
        {
            var answers = attempt.AllQuestionPairs().Where(p => p.Question != null).ToDictionary(p => p.Question!.Id, p => p.Answer);
            foreach (var q in Passages.SelectMany(p => p.AllQuestions))
                if (answers.TryGetValue(q.QuestionId, out var answer)) q.ApplyGrading(answer);
            _gradingStatus = attempt.GradingStatus;
            Band = IsWriting ? attempt.BandScore : null;
            GradingError = IsGradingFailed ? "AI chưa chấm được bài này (dịch vụ quá tải hoặc trả kết quả lỗi)." : "";
            foreach (var name in new[] { nameof(Band), nameof(HasRing), nameof(IsGrading), nameof(IsGradingFailed), nameof(GradingActionText),
                                         nameof(ScoreText), nameof(ScoreCaption), nameof(ScoreRatio), nameof(Level),
                                         nameof(VerdictText), nameof(ProgressNote) })
                OnPropertyChanged(name);
        }
        #endregion

        public string ScoreText => !IsWriting ? Score.ToString("0.0", CultureInfo.InvariantCulture)
                                 : Band?.ToString("0.0", CultureInfo.InvariantCulture) ?? "📝";
        public string ScoreCaption => !IsWriting ? "/ 10 điểm" : Band != null ? "band / 9"
                                    : IsGradingFailed ? "Chấm lỗi" : IsGrading ? "Đang chấm..." : "Bỏ trống";
        public double ScoreRatio => Math.Clamp(IsWriting ? (Band ?? 0) / 9.0 : Score / 10.0, 0, 1);
        public int CorrectCount { get; }
        public int WrongCount { get; }
        public int SkippedCount { get; }
        public int TotalCount { get; }
        public string DurationText { get; }

        // Good (≥ 7.5 hoặc band 7), Fair (≥ 5), Poor
        public string Level => IsWriting ? (Band >= 7 ? "Good" : Band >= 5 ? "Fair" : "Poor") : Score >= 7.5 ? "Good" : Score >= 5 ? "Fair" : "Poor";
        public string VerdictText => IsWriting
            ? Band switch
            {
                null => _gradingStatus == null ? "Bạn chưa viết bài" : "Đã nộp bài viết!",
                >= 8 => "Bài viết xuất sắc!",
                >= 7 => "Bài viết tốt lắm!",
                >= 5 => "Khá ổn, cố thêm chút nữa!",
                _ => "Cần luyện viết thêm"
            }
            : Score >= 9 ? "Xuất sắc!" : Score >= 7.5 ? "Làm tốt lắm!" : Score >= 5 ? "Khá ổn, cố thêm chút nữa!" : "Cần ôn lại chủ đề này";

        public string ProgressNote => IsWriting && Band == null
            ? IsGrading ? "AI đang chấm bài theo 4 tiêu chí IELTS, thường mất chưa tới một phút."
                        : "Chưa có band nên lịch ôn tập chưa thay đổi."
            : Quiz.Topic != null
            ? $"Đã cập nhật lịch ôn tập cho chủ đề \"{Quiz.Topic.Name}\"."
            : "Đề dùng chủ đề tự nhập nên không cập nhật lịch ôn tập.";

        public ObservableCollection<ResultPassageViewModel> Passages { get; } = new();

        public ICommand RetryCommand { get; }
        public ICommand NewQuizCommand { get; }
        public ICommand BackCommand { get; }
        public bool HasBack { get; }        // mở từ trang Thống kê thì có nút quay lại

        public string SubmittedText { get; }
        public ICommand ShowAllCommand { get; }
        public ICommand ShowWrongCommand { get; }
        public ICommand ShowSkippedCommand { get; }

        public QuizResultViewModel(QuizDto quiz, AttemptDto attempt, Action retry, Action newQuiz, Action? back = null,
                                   Action? onGraded = null)
        {
            Quiz = quiz;
            _attemptId = attempt.Id;
            _onGraded = onGraded;
            GradingActionCommand = new RelayCommand(async _ => await RunGradingActionAsync(), _ => !_isRequesting && _polling == null);
            HasBack = back != null;
            BackCommand = new RelayCommand(_ => back?.Invoke());
            SubmittedText = attempt.SubmittedAt is DateTimeOffset submitted
                ? $"Nộp lúc {submitted.ToLocalTime():HH:mm dd/MM/yyyy}"
                : "";

            // Backend mới trả câu hỏi lồng trong attempt.passages[] (nộp bài), cũ là attempt.questions[] (lịch sử theo đề)
            var answers = new Dictionary<long, AttemptQuestionDto>();
            foreach (var pair in attempt.AllQuestionPairs())
                if (pair.Question != null) answers[pair.Question.Id] = pair;
            // Nội dung đoạn văn / lời thoại trong kết quả nộp bài (ưu tiên hơn bản lúc làm)
            var gradedPassages = (attempt.Passages ?? new()).ToDictionary(p => p.Id);
            string skill = (quiz.Skill?.Code ?? quiz.Skill?.Name ?? "").ToUpperInvariant();
            string tabPrefix = skill == "LISTENING" ? "Bài nghe" : skill == "READING" ? "Đoạn văn" : "Phần";
            string contentLabel = skill == "LISTENING" ? "Lời thoại" : skill == "READING" ? "Đoạn văn" : "Hướng dẫn";

            int number = 1;
            var passages = (quiz.Passages ?? new()).OrderBy(p => p.Position).ToList();
            for (int i = 0; i < passages.Count; i++)
            {
                var passage = new ResultPassageViewModel
                {
                    PassageId = passages[i].Id,
                    CanSaveWords = skill == "LISTENING" || skill == "READING",
                    SaveWord = p => WordSaver.OpenAsync(p.PassageId, p.SelectedPhrase, p.Content),
                    Title = $"{tabPrefix} {i + 1}",
                    Content = (gradedPassages.TryGetValue(passages[i].Id, out var gp) ? gp.Content : null)
                              ?? passages[i].Content ?? "",
                    ContentLabel = contentLabel,
                    AudioUrl = passages[i].AudioUrl,
                    // Grammar: hướng dẫn ngắn nên mở sẵn; Listening/Reading: thu gọn
                    IsContentExpanded = skill != "LISTENING" && skill != "READING"
                };

                foreach (var q in (passages[i].Questions ?? new()).OrderBy(q => q.Position))
                {
                    // Lấy bản có đáp án từ kết quả nộp bài, không có thì dùng bản lúc làm
                    answers.TryGetValue(q.Id, out var graded);
                    passage.AllQuestions.Add(BuildQuestion(graded?.Question ?? q, graded?.Answer, number++));
                }
                Passages.Add(passage);
            }

            var all = Passages.SelectMany(p => p.AllQuestions).ToList();
            TotalCount = attempt.TotalQuestions ?? all.Count;
            CorrectCount = attempt.CorrectCount ?? all.Count(q => q.State == AnswerState.Correct);
            SkippedCount = all.Count(q => q.State == AnswerState.Skipped);
            IsWriting = all.Count > 0 && all.All(q => q.IsEssay);
            EssayWordCount = all.Sum(q => q.WordCount);
            WrongCount = Math.Max(0, TotalCount - CorrectCount - SkippedCount - all.Count(q => q.IsEssay && q.State != AnswerState.Skipped));
            Score = attempt.Score ?? (TotalCount == 0 ? 0 : Math.Round(CorrectCount * 10.0 / TotalCount, 1));

            DurationText = attempt.StartedAt is DateTimeOffset start && attempt.SubmittedAt is DateTimeOffset end && end >= start
                ? FormatDuration(end - start)
                : "—";

            RetryCommand = new RelayCommand(_ => retry());
            NewQuizCommand = new RelayCommand(_ => newQuiz());
            ShowAllCommand = new RelayCommand(_ => Filter = null);
            ShowWrongCommand = new RelayCommand(_ => Filter = AnswerState.Wrong);
            ShowSkippedCommand = new RelayCommand(_ => Filter = AnswerState.Skipped);

            ApplyGrading(attempt);
            ApplyFilter();
        }

        private static ResultQuestionViewModel BuildQuestion(QuestionDto q, AttemptAnswerDto? answer, int number)
        {
            bool isEssay = q.Type == QuestionDto.Essay;
            bool isChoice = !isEssay && q.Type != QuestionDto.FillBlank;
            var options = q.Options.OrderBy(o => o.Position).Select((o, i) => new ResultOptionViewModel
            {
                Label = ((char)('A' + i)).ToString(),
                Content = o.Content,
                IsCorrect = o.IsCorrect == true,
                IsChosen = answer?.SelectedOptionId == o.Id
            }).ToList();

            bool answered = answer != null && (answer.SelectedOptionId != null || !string.IsNullOrWhiteSpace(answer.AnswerText));
            var state = !answered ? AnswerState.Skipped : isEssay ? AnswerState.Pending : answer!.IsCorrect == true ? AnswerState.Correct : AnswerState.Wrong;

            string userText = isChoice
                ? options.FirstOrDefault(o => o.IsChosen) is { } chosen ? $"{chosen.Label}. {chosen.Content}" : ""
                : answer?.AnswerText ?? "";

            var question = new ResultQuestionViewModel
            {
                QuestionId = q.Id,
                Number = number,
                Content = q.Content,
                IsChoice = isChoice,
                IsEssay = isEssay,
                WordCount = isEssay ? EssayText.CountWords(answer?.AnswerText) : 0,
                Options = options,
                UserAnswerText = userText == "" ? "(bỏ trống)" : userText,
                CorrectText = q.CorrectText ?? "",
                Explanation = q.Explanation ?? "",
                GrammarTopic = q.GrammarTopic?.Name ?? ""
            };
            question.SetState(state);       // bài viết: ApplyGrading đặt lại theo trạng thái chấm
            return question;
        }

        private static string FormatDuration(TimeSpan t)
            => t.TotalHours >= 1 ? $"{(int)t.TotalHours} giờ {t.Minutes} phút"
             : t.TotalMinutes >= 1 ? $"{t.Minutes} phút {t.Seconds} giây"
             : $"{t.Seconds} giây";

        #region Lọc
        private AnswerState? _filter;
        public AnswerState? Filter
        {
            get => _filter;
            set
            {
                if (SetProperty(ref _filter, value))
                {
                    OnPropertyChanged(nameof(IsFilterAll));
                    OnPropertyChanged(nameof(IsFilterWrong));
                    OnPropertyChanged(nameof(IsFilterSkipped));
                    ApplyFilter();
                }
            }
        }

        public bool IsFilterAll => Filter == null;
        public bool IsFilterWrong => Filter == AnswerState.Wrong;
        public bool IsFilterSkipped => Filter == AnswerState.Skipped;

        private bool _hasVisible = true;
        public bool HasVisible { get => _hasVisible; private set => SetProperty(ref _hasVisible, value); }

        private void ApplyFilter()
        {
            foreach (var p in Passages) p.ApplyFilter(Filter);
            HasVisible = Passages.Any(p => p.HasVisible);
        }
        #endregion
    }
}
