using Frontend.DTO.Quiz;
using System.Collections.ObjectModel;
using System.Globalization;
using System.Windows.Input;

namespace Frontend.ViewModel.LearnWithAI
{
    public enum AnswerState { Correct, Wrong, Skipped, Pending }     // Pending: bài viết chờ chấm

    public class ResultOptionViewModel
    {
        public string Label { get; init; } = "";
        public string Content { get; init; } = "";
        public bool IsCorrect { get; init; }
        public bool IsChosen { get; init; }

        // Correct: đáp án đúng | WrongChosen: bạn chọn nhưng sai | Normal
        public string State => IsCorrect ? "Correct" : IsChosen ? "WrongChosen" : "Normal";
    }

    public class ResultQuestionViewModel
    {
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

        public AnswerState State { get; init; }
        public string StateKey => State.ToString();
        public string StateText => State switch
        {
            AnswerState.Correct => "Đúng",
            AnswerState.Wrong => "Sai",
            AnswerState.Pending => "Chờ chấm",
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
        // Đề Writing: chưa có điểm, ẩn phần đúng / sai và hiện số từ
        public bool IsWriting { get; }
        public bool IsGraded => !IsWriting;
        public int EssayWordCount { get; }
        public string ScoreText => IsWriting ? "📝" : Score.ToString("0.0", CultureInfo.InvariantCulture);
        public string ScoreCaption => IsWriting ? "Chờ chấm" : "/ 10 điểm";
        public double ScoreRatio => Math.Clamp(Score / 10.0, 0, 1);
        public int CorrectCount { get; }
        public int WrongCount { get; }
        public int SkippedCount { get; }
        public int TotalCount { get; }
        public string DurationText { get; }

        // Good (≥ 7.5), Fair (≥ 5), Poor
        public string Level => Score >= 7.5 ? "Good" : Score >= 5 ? "Fair" : "Poor";
        public string VerdictText => IsWriting ? "Đã nộp bài viết!" : Score >= 9 ? "Xuất sắc!" : Score >= 7.5 ? "Làm tốt lắm!" : Score >= 5 ? "Khá ổn, cố thêm chút nữa!" : "Cần ôn lại chủ đề này";

        public string ProgressNote => IsWriting
            ? "Bài viết chưa được chấm điểm nên lịch ôn tập chưa thay đổi. Bạn xem gợi ý làm bài bên dưới nhé."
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

        public QuizResultViewModel(QuizDto quiz, AttemptDto attempt, Action retry, Action newQuiz, Action? back = null)
        {
            Quiz = quiz;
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
            WrongCount = Math.Max(0, TotalCount - CorrectCount - SkippedCount - all.Count(q => q.State == AnswerState.Pending));
            Score = attempt.Score ?? (TotalCount == 0 ? 0 : Math.Round(CorrectCount * 10.0 / TotalCount, 1));

            DurationText = attempt.StartedAt is DateTimeOffset start && attempt.SubmittedAt is DateTimeOffset end && end >= start
                ? FormatDuration(end - start)
                : "—";

            RetryCommand = new RelayCommand(_ => retry());
            NewQuizCommand = new RelayCommand(_ => newQuiz());
            ShowAllCommand = new RelayCommand(_ => Filter = null);
            ShowWrongCommand = new RelayCommand(_ => Filter = AnswerState.Wrong);
            ShowSkippedCommand = new RelayCommand(_ => Filter = AnswerState.Skipped);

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

            return new ResultQuestionViewModel
            {
                Number = number,
                Content = q.Content,
                IsChoice = isChoice,
                IsEssay = isEssay,
                WordCount = isEssay ? EssayText.CountWords(answer?.AnswerText) : 0,
                Options = options,
                UserAnswerText = userText == "" ? "(bỏ trống)" : userText,
                CorrectText = q.CorrectText ?? "",
                Explanation = q.Explanation ?? "",
                GrammarTopic = q.GrammarTopic?.Name ?? "",
                State = state
            };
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
