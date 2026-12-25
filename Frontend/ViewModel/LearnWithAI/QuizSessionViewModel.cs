using Frontend.DTO;
using Frontend.DTO.Quiz;
using System.Collections.ObjectModel;
using System.Text.RegularExpressions;
using System.Windows;
using System.Windows.Input;
using System.Windows.Threading;

namespace Frontend.ViewModel.LearnWithAI
{
    public class OptionViewModel : BaseViewModel
    {
        public long Id { get; }
        public string Label { get; }            // A, B, C, D
        public string Content { get; }

        public OptionViewModel(OptionDto dto, int index)
        {
            Id = dto.Id;
            Label = ((char)('A' + index)).ToString();
            Content = dto.Content;
        }

        private bool _isSelected;
        public bool IsSelected { get => _isSelected; set => SetProperty(ref _isSelected, value); }
    }

    // Đếm từ trong bài viết và đọc số từ tối thiểu trong chỉ dẫn ("Write at least 250 words.")
    public static partial class EssayText
    {
        [GeneratedRegex(@"\S*[\p{L}\p{N}]\S*")]
        private static partial Regex WordRegex();

        [GeneratedRegex(@"at\s+least\s+(\d{1,4})\s+words", RegexOptions.IgnoreCase)]
        private static partial Regex MinWordsRegex();

        // Đếm theo khoảng trắng như IELTS: "don't", "well-known" là một từ; dấu gạch đứng riêng không tính
        public static int CountWords(string? text) => string.IsNullOrWhiteSpace(text) ? 0 : WordRegex().Count(text);

        // 0 = chỉ dẫn không ghi số từ
        public static int MinWords(string? instruction)
            => MinWordsRegex().Match(instruction ?? "") is { Success: true } m ? int.Parse(m.Groups[1].Value) : 0;
    }

    // Một câu hỏi trong lúc làm bài
    public class QuestionViewModel : BaseViewModel
    {
        public const string BlankMarker = "___";

        public long Id { get; }
        public int Number { get; }               // số thứ tự trên toàn đề
        public PassageViewModel Passage { get; }
        public bool IsChoice { get; }
        public bool IsEssay { get; }
        public bool IsFillBlank => !IsChoice && !IsEssay;
        public string Content { get; }
        public List<OptionViewModel> Options { get; }

        // Câu điền từ: tách quanh "___" để đặt ô nhập ngay trong câu
        public string BlankBefore { get; } = "";
        public string BlankAfter { get; } = "";
        public bool HasInlineBlank { get; }

        public ICommand SelectOptionCommand { get; }
        public ICommand ToggleFlagCommand { get; }

        public event Action? AnswerChanged;

        public QuestionViewModel(QuestionDto dto, int number, PassageViewModel passage)
        {
            Id = dto.Id;
            Number = number;
            Passage = passage;
            IsEssay = dto.Type == QuestionDto.Essay;
            IsChoice = !IsEssay && dto.Type != QuestionDto.FillBlank;
            MinWords = IsEssay ? EssayText.MinWords(passage.Content) : 0;
            Content = dto.Content;
            Options = dto.Options.OrderBy(o => o.Position).Select((o, i) => new OptionViewModel(o, i)).ToList();

            int blank = Content.IndexOf(BlankMarker, StringComparison.Ordinal);
            if (IsFillBlank && blank >= 0)
            {
                HasInlineBlank = true;
                BlankBefore = Content[..blank];
                BlankAfter = Content[(blank + BlankMarker.Length)..].TrimStart('_');
            }

            SelectOptionCommand = new RelayCommand(p => { if (p is OptionViewModel o) SelectedOption = o; });
            ToggleFlagCommand = new RelayCommand(_ => IsFlagged = !IsFlagged);
        }

        private OptionViewModel? _selectedOption;
        public OptionViewModel? SelectedOption
        {
            get => _selectedOption;
            set
            {
                if (_selectedOption == value) return;
                if (_selectedOption != null) _selectedOption.IsSelected = false;
                _selectedOption = value;
                if (value != null) value.IsSelected = true;
                OnPropertyChanged();
                NotifyAnswer();
            }
        }

        private string _answerText = "";
        public string AnswerText
        {
            get => _answerText;
            set
            {
                if (!SetProperty(ref _answerText, value)) return;
                if (IsEssay)
                {
                    WordCount = EssayText.CountWords(value);
                    OnPropertyChanged(nameof(WordCount));
                    OnPropertyChanged(nameof(WordCountText));
                    OnPropertyChanged(nameof(WordHint));
                    OnPropertyChanged(nameof(WordProgress));
                    OnPropertyChanged(nameof(HasEnoughWords));
                }
                NotifyAnswer();
            }
        }

        #region Bài viết (ESSAY)
        public int MinWords { get; }
        public int WordCount { get; private set; }
        public bool HasMinWords => MinWords > 0;
        public bool HasEnoughWords => WordCount > 0 && WordCount >= MinWords;
        public double WordProgress => MinWords == 0 ? 0 : Math.Min(100, WordCount * 100.0 / MinWords);
        public string WordCountText => HasMinWords ? $"{WordCount}/{MinWords} từ" : $"{WordCount} từ";
        public string WordHint => !HasMinWords ? ""
            : WordCount >= MinWords ? "Đã đủ số từ tối thiểu"
            : $"Còn thiếu {MinWords - WordCount} từ";
        #endregion

        public bool IsAnswered => IsChoice ? SelectedOption != null : !string.IsNullOrWhiteSpace(AnswerText);

        private bool _isFlagged;
        public bool IsFlagged { get => _isFlagged; set => SetProperty(ref _isFlagged, value); }

        private bool _isCurrent;
        public bool IsCurrent { get => _isCurrent; set => SetProperty(ref _isCurrent, value); }

        private void NotifyAnswer()
        {
            OnPropertyChanged(nameof(IsAnswered));
            AnswerChanged?.Invoke();
        }

        public AnswerRequest? ToRequest()
        {
            if (!IsAnswered) return null;
            return IsChoice
                ? new AnswerRequest { QuestionId = Id, OptionId = SelectedOption!.Id }
                : new AnswerRequest { QuestionId = Id, AnswerText = AnswerText.Trim() };
        }
    }

    // Một đoạn văn / bài nghe / phần ngữ pháp và các câu hỏi của nó
    public class PassageViewModel : BaseViewModel
    {
        public long Id { get; }
        public int Index { get; }
        public string TabTitle { get; }
        public string Content { get; }
        public string? AudioUrl { get; }
        public bool HasContent => !string.IsNullOrWhiteSpace(Content);
        public bool HasAudio => !string.IsNullOrWhiteSpace(AudioUrl);
        public List<QuestionViewModel> Questions { get; } = new();
        public string RangeText => Questions.Count == 0 ? "" :
            Questions.Count == 1 ? $"Câu {Questions[0].Number}" : $"Câu {Questions[0].Number} – {Questions[^1].Number}";

        public PassageViewModel(PassageDto dto, int index, string tabPrefix)
        {
            Id = dto.Id;
            Index = index;
            TabTitle = $"{tabPrefix} {index + 1}";
            Content = dto.Content ?? "";
            AudioUrl = dto.AudioUrl;
        }

        private bool _isSelected;
        public bool IsSelected { get => _isSelected; set => SetProperty(ref _isSelected, value); }
    }

    // Màn hình làm bài
    public class QuizSessionViewModel : BaseViewModel
    {
        private readonly Func<QuizSessionViewModel, AttemptDto, Task> _onSubmitted;
        private readonly Action _onExit;
        private readonly DispatcherTimer _timer;
        private readonly DispatcherTimer _draftTimer;       // lưu nháp sau 1,5 giây kể từ lần sửa cuối
        private readonly DateTimeOffset _startedAt;
        private bool _restoring;
        private bool _draftDirty;
        private bool _isSavingDraft;

        public QuizDto Quiz { get; }
        public long AttemptId { get; }

        public string Title => Quiz.Title;
        public string SkillCode { get; }
        public string SkillName => Quiz.Skill?.Name ?? "";
        public string TopicText => Quiz.Topic?.Name ?? Quiz.CustomTopic ?? "";
        public string? FormatName => Quiz.Format?.Name;
        public bool HasFormat => !string.IsNullOrWhiteSpace(FormatName);
        public string DifficultyText => Quiz.Difficulty is short d ? $"Độ khó {d}/5" : "";
        public bool HasDifficulty => Quiz.Difficulty != null;

        public bool IsListening => SkillCode == "LISTENING";
        public bool IsReading => SkillCode == "READING";
        // Theo loại câu, không theo tên kỹ năng: chỉ đề toàn câu ESSAY mới dùng màn hình viết bài
        public bool IsWriting => AllQuestions.Count > 0 && AllQuestions.All(q => q.IsEssay);
        public bool IsGrammar => !IsListening && !IsReading && !IsWriting;
        // Đề viết chỉ có một câu thì không cần bảng số câu và tiến độ theo câu
        public bool ShowQuestionList => !IsWriting || AllQuestions.Count > 1;

        public ObservableCollection<PassageViewModel> Passages { get; } = new();
        public List<QuestionViewModel> AllQuestions { get; } = new();
        public bool HasManyPassages => Passages.Count > 1;

        public ICommand SelectPassageCommand { get; }
        public ICommand GoToQuestionCommand { get; }
        public ICommand NextPassageCommand { get; }
        public ICommand PreviousPassageCommand { get; }
        public ICommand SubmitCommand { get; }
        public ICommand ExitCommand { get; }

        #region Lưu từ vào flashcard
        // Bôi đen từ lạ trong đoạn văn (Reading) hoặc lời thoại hiện khi bài nghe chưa có audio
        public bool CanSaveWords => IsReading || IsListening;
        public FlashcardSaver WordSaver { get; } = new();

        private string _selectedPhrase = "";
        public string SelectedPhrase
        {
            get => _selectedPhrase;
            set { if (SetProperty(ref _selectedPhrase, value ?? "")) CommandManager.InvalidateRequerySuggested(); }
        }

        public ICommand SaveWordCommand { get; }
        #endregion

        // View cuộn tới câu được chọn trong lưới số câu
        public event Action<QuestionViewModel>? ScrollToQuestionRequested;

        // Đổi sang đoạn văn / bài nghe khác: View đưa các vùng cuộn về đầu
        public event Action? PassageChanged;

        public QuizSessionViewModel(QuizDto quiz, AttemptDto attempt,
                                    Func<QuizSessionViewModel, AttemptDto, Task> onSubmitted, Action onExit)
        {
            Quiz = quiz;
            AttemptId = attempt.Id;
            _onSubmitted = onSubmitted;
            _onExit = onExit;
            SkillCode = (quiz.Skill?.Code ?? "").ToUpperInvariant();
            if (SkillCode == "" && quiz.Skill != null) SkillCode = quiz.Skill.Name.ToUpperInvariant();

            string tabPrefix = IsListening ? "Bài nghe" : IsReading ? "Đoạn văn" : "Phần";
            int number = 1;
            var passages = (quiz.Passages ?? new()).OrderBy(p => p.Position).ToList();
            for (int i = 0; i < passages.Count; i++)
            {
                var passage = new PassageViewModel(passages[i], i, tabPrefix);
                foreach (var q in (passages[i].Questions ?? new()).OrderBy(q => q.Position))
                {
                    var question = new QuestionViewModel(q, number++, passage);
                    question.AnswerChanged += OnAnswerChanged;
                    passage.Questions.Add(question);
                    AllQuestions.Add(question);
                }
                Passages.Add(passage);
            }

            // Bấm tab: giống nút Phần trước / Phần sau, về đầu đoạn và đánh dấu câu đầu tiên
            SelectPassageCommand = new RelayCommand(p =>
            {
                if (p is not PassageViewModel pv) return;
                SelectedPassage = pv;
                if (pv.Questions.Count > 0) SetCurrent(pv.Questions[0]);
            });
            GoToQuestionCommand = new RelayCommand(p => { if (p is QuestionViewModel q) GoToQuestion(q); });
            NextPassageCommand = new RelayCommand(_ => MovePassage(1), _ => SelectedPassage != null && SelectedPassage.Index < Passages.Count - 1);
            PreviousPassageCommand = new RelayCommand(_ => MovePassage(-1), _ => SelectedPassage != null && SelectedPassage.Index > 0);
            SubmitCommand = new RelayCommand(async _ => await ExecuteSubmit(), _ => !IsSubmitting);
            SaveWordCommand = new RelayCommand(
                async _ => { if (SelectedPassage != null) await WordSaver.OpenAsync(SelectedPassage.Id, SelectedPhrase, SelectedPassage.Content); },
                _ => CanSaveWords && SelectedPassage != null && !string.IsNullOrWhiteSpace(SelectedPhrase));
            ExitCommand = new RelayCommand(async _ => await ExecuteExit(), _ => !IsSubmitting);

            SelectedPassage = Passages.FirstOrDefault();
            if (AllQuestions.Count > 0) SetCurrent(AllQuestions[0]);

            RestoreDraft(attempt.DraftAnswers);

            _draftTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1.5) };
            _draftTimer.Tick += async (_, _) =>
            {
                _draftTimer.Stop();
                await SaveDraftAsync();
            };

            // Tiếp tục lượt dở dang thì tính giờ từ lúc bắt đầu thật
            _startedAt = attempt.StartedAt is DateTimeOffset s && s <= DateTimeOffset.Now ? s : DateTimeOffset.Now;
            _timer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1) };
            _timer.Tick += (_, _) => OnPropertyChanged(nameof(ElapsedText));
            _timer.Start();
        }

        #region Điều hướng
        private PassageViewModel? _selectedPassage;
        public PassageViewModel? SelectedPassage
        {
            get => _selectedPassage;
            set
            {
                if (_selectedPassage == value) return;
                if (_selectedPassage != null) _selectedPassage.IsSelected = false;
                _selectedPassage = value;
                if (value != null) value.IsSelected = true;
                OnPropertyChanged();
                SelectedPhrase = "";
                PassageChanged?.Invoke();
            }
        }

        private void MovePassage(int step)
        {
            if (SelectedPassage == null) return;
            int index = Math.Clamp(SelectedPassage.Index + step, 0, Passages.Count - 1);
            SelectedPassage = Passages[index];
            if (SelectedPassage.Questions.Count > 0) GoToQuestion(SelectedPassage.Questions[0]);
        }

        // Câu đang làm (màn hình viết bài hiện đề và ô viết của câu này)
        private QuestionViewModel? _currentQuestion;
        public QuestionViewModel? CurrentQuestion { get => _currentQuestion; private set => SetProperty(ref _currentQuestion, value); }

        private void SetCurrent(QuestionViewModel question)
        {
            foreach (var q in AllQuestions) q.IsCurrent = q == question;
            CurrentQuestion = question;
        }

        private void GoToQuestion(QuestionViewModel question)
        {
            SetCurrent(question);
            SelectedPassage = question.Passage;
            ScrollToQuestionRequested?.Invoke(question);
        }
        #endregion

        #region Tiến độ & thời gian
        public int TotalCount => AllQuestions.Count;
        public int AnsweredCount => AllQuestions.Count(q => q.IsAnswered);
        public int UnansweredCount => TotalCount - AnsweredCount;
        public double ProgressValue => TotalCount == 0 ? 0 : AnsweredCount * 100.0 / TotalCount;
        public string ProgressText => $"{AnsweredCount}/{TotalCount} câu";

        public string ElapsedText
        {
            get
            {
                var t = DateTimeOffset.Now - _startedAt;
                if (t < TimeSpan.Zero) t = TimeSpan.Zero;
                return t.TotalHours >= 1 ? t.ToString(@"h\:mm\:ss") : t.ToString(@"mm\:ss");
            }
        }

        #region Lưu nháp (làm dở thoát ra, lần sau vào lại vẫn còn câu trả lời)
        private string _draftStatusText = "";
        public string DraftStatusText { get => _draftStatusText; private set => SetProperty(ref _draftStatusText, value); }

        private string _restoredText = "";
        public string RestoredText { get => _restoredText; private set => SetProperty(ref _restoredText, value); }

        // Nháp backend trả về khi tiếp tục lượt dở dang
        private void RestoreDraft(List<DraftAnswerDto>? drafts)
        {
            if (drafts == null || drafts.Count == 0) return;
            _restoring = true;
            int restored = 0;
            foreach (var d in drafts)
            {
                var q = AllQuestions.FirstOrDefault(x => x.Id == d.QuestionId);
                if (q == null) continue;
                if (q.IsChoice && d.OptionId != null)
                {
                    var option = q.Options.FirstOrDefault(o => o.Id == d.OptionId);
                    if (option == null) continue;
                    q.SelectedOption = option;
                    restored++;
                }
                else if (!q.IsChoice && !string.IsNullOrWhiteSpace(d.AnswerText))
                {
                    q.AnswerText = d.AnswerText;
                    restored++;
                }
            }
            _restoring = false;
            OnAnswerChanged();
            if (restored > 0)
            {
                RestoredText = IsWriting
                    ? "Đã khôi phục bài viết từ lần làm trước, bạn viết tiếp nhé."
                    : $"Đã khôi phục {restored} câu trả lời từ lần làm trước, bạn làm tiếp nhé.";
                DraftStatusText = "Đã khôi phục bản nháp";
            }
        }

        private SubmitAttemptRequest BuildAnswers()
            => new() { Answers = AllQuestions.Select(q => q.ToRequest()).OfType<AnswerRequest>().ToList() };

        // Trả về false nếu lưu thất bại
        private async Task<bool> SaveDraftAsync()
        {
            if (!_draftDirty) return true;
            if (_isSavingDraft) return false;
            _isSavingDraft = true;
            _draftDirty = false;
            DraftStatusText = "Đang lưu nháp…";
            try
            {
                var result = await QuizApi.SaveDraftAsync(AttemptId, BuildAnswers());
                if (result.IsSuccess)
                {
                    DraftStatusText = $"Đã lưu nháp lúc {DateTime.Now:HH:mm}";
                    return true;
                }
                _draftDirty = true;
                DraftStatusText = "Chưa lưu được nháp";
                return false;
            }
            finally
            {
                _isSavingDraft = false;
            }
        }
        #endregion

        private void OnAnswerChanged()
        {
            OnPropertyChanged(nameof(AnsweredCount));
            OnPropertyChanged(nameof(UnansweredCount));
            OnPropertyChanged(nameof(ProgressValue));
            OnPropertyChanged(nameof(ProgressText));
            if (SubmitError != "") SubmitError = "";

            if (_restoring || _draftTimer == null) return;
            _draftDirty = true;
            DraftStatusText = "Có thay đổi chưa lưu…";
            _draftTimer.Stop();
            _draftTimer.Start();
        }
        #endregion

        #region Nộp bài / thoát
        private bool _isSubmitting;
        public bool IsSubmitting { get => _isSubmitting; private set => SetProperty(ref _isSubmitting, value); }

        private string _submitError = "";
        public string SubmitError { get => _submitError; private set => SetProperty(ref _submitError, value); }

        private async Task ExecuteSubmit()
        {
            var answers = AllQuestions.Select(q => q.ToRequest()).OfType<AnswerRequest>().ToList();
            if (answers.Count == 0)
            {
                SubmitError = IsWriting ? "Bạn chưa viết bài." : "Bạn chưa trả lời câu nào.";
                return;
            }

            if (UnansweredCount > 0 &&
                MessageBox.Show($"Bạn còn {UnansweredCount} câu chưa làm. Vẫn nộp bài?", "Nộp bài",
                                MessageBoxButton.YesNo, MessageBoxImage.Question) != MessageBoxResult.Yes)
                return;

            var tooShort = AllQuestions.FirstOrDefault(q => q.IsEssay && q.IsAnswered && q.WordCount < q.MinWords);
            if (tooShort != null &&
                MessageBox.Show($"Bài viết mới có {tooShort.WordCount} từ, đề yêu cầu ít nhất {tooShort.MinWords} từ. Vẫn nộp bài?",
                                "Nộp bài", MessageBoxButton.YesNo, MessageBoxImage.Question) != MessageBoxResult.Yes)
                return;

            _draftTimer.Stop();
            IsSubmitting = true;
            SubmitError = "";
            try
            {
                var result = await QuizApi.SubmitAttemptAsync(AttemptId, new SubmitAttemptRequest { Answers = answers });
                if (result.IsSuccess && result.Data != null)
                {
                    Stop();
                    await _onSubmitted(this, result.Data);
                    return;
                }

                SubmitError = result.Code switch
                {
                    ErrorCodes.AttemptAlreadySubmitted => "Lượt làm bài này đã được nộp trước đó.",
                    ErrorCodes.NetworkError => result.Message,
                    _ => string.IsNullOrWhiteSpace(result.Message) ? "Nộp bài không thành công, vui lòng thử lại." : result.Message
                };
            }
            finally
            {
                IsSubmitting = false;
                CommandManager.InvalidateRequerySuggested();
            }
        }

        // Thoát giữa chừng: lưu nháp trước, lần sau mở lại đề này sẽ làm tiếp đúng lượt đó
        private async Task ExecuteExit()
        {
            _draftTimer.Stop();
            bool saved = await SaveDraftAsync();
            if (!saved &&
                MessageBox.Show("Chưa lưu được các câu trả lời lên máy chủ, thoát bây giờ có thể mất bài làm. Vẫn thoát?",
                                "Thoát bài làm", MessageBoxButton.YesNo, MessageBoxImage.Warning) != MessageBoxResult.Yes)
                return;
            Stop();
            _onExit();
        }

        public void Stop()
        {
            _timer.Stop();
            _draftTimer.Stop();
        }
        #endregion
    }
}
