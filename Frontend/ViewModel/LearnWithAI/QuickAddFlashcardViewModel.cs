using Frontend.DTO;
using Frontend.DTO.Flashcard;
using System.Collections.ObjectModel;
using System.Text.RegularExpressions;
using System.Windows.Input;

namespace Frontend.ViewModel.LearnWithAI
{
    public class DeckOption
    {
        public long Id { get; init; }
        public string Name { get; init; } = "";
        public override string ToString() => Name;
    }

    // Dùng chung cho màn làm bài và màn kết quả: mở hộp thoại lưu từ, hiện thông báo đã lưu
    public class FlashcardSaver : BaseViewModel
    {
        private readonly System.Windows.Threading.DispatcherTimer _noticeTimer;

        public FlashcardSaver()
        {
            _noticeTimer = new System.Windows.Threading.DispatcherTimer { Interval = TimeSpan.FromSeconds(3.5) };
            _noticeTimer.Tick += (_, _) => { _noticeTimer.Stop(); Notice = ""; };
        }

        private QuickAddFlashcardViewModel? _dialog;
        public QuickAddFlashcardViewModel? Dialog { get => _dialog; private set => SetProperty(ref _dialog, value); }

        private string _notice = "";
        public string Notice
        {
            get => _notice;
            private set { if (SetProperty(ref _notice, value)) OnPropertyChanged(nameof(HasNotice)); }
        }
        public bool HasNotice => !string.IsNullOrEmpty(Notice);

        public async Task OpenAsync(long passageId, string phrase, string passageText)
        {
            if (passageId == 0 || string.IsNullOrWhiteSpace(phrase) || Dialog != null) return;
            var dialog = new QuickAddFlashcardViewModel(passageId, phrase, passageText,
                close: () => Dialog = null,
                onSaved: message =>
                {
                    Notice = message;
                    _noticeTimer.Stop();
                    _noticeTimer.Start();
                });
            Dialog = dialog;
            await dialog.InitAsync();
        }
    }

    // Hộp thoại lưu từ được bôi đen trong đoạn văn / lời thoại thành flashcard
    public class QuickAddFlashcardViewModel : BaseViewModel
    {
        private static long? _lastDeckId;      // nhớ bộ thẻ vừa dùng cho lần lưu sau

        private readonly long _passageId;
        private readonly Action _close;
        private readonly Action<string> _onSaved;

        public QuickAddFlashcardViewModel(long passageId, string phrase, string passageText, Action close, Action<string> onSaved)
        {
            _passageId = passageId;
            _close = close;
            _onSaved = onSaved;

            string term = Regex.Replace(phrase.Trim(), @"\s+", " ").Trim('"', '“', '”', ',', '.', ';', ':', '!', '?', '(', ')');
            _term = term.Length > 255 ? term[..255] : term;
            string sentence = ExtractSentence(passageText, term);
            _example = sentence.Length > 1000 ? sentence[..1000] : sentence;

            SaveCommand = new RelayCommand(async _ => await SaveAsync(), _ => !IsSaving && !IsLoadingDecks);
            CancelCommand = new RelayCommand(_ => _close());
            ToggleNewDeckCommand = new RelayCommand(_ => IsNewDeck = !IsNewDeck);
        }

        #region Nội dung thẻ
        private string _term;
        public string Term { get => _term; set { SetProperty(ref _term, value); TermError = ""; } }

        private string _meaning = "";
        public string Meaning { get => _meaning; set { SetProperty(ref _meaning, value); MeaningError = ""; } }

        private string _phonetic = "";
        public string Phonetic { get => _phonetic; set { SetProperty(ref _phonetic, value); PhoneticError = ""; } }

        private string _example;
        public string Example { get => _example; set { SetProperty(ref _example, value); ExampleError = ""; } }

        private string _exampleMeaning = "";
        public string ExampleMeaning { get => _exampleMeaning; set => SetProperty(ref _exampleMeaning, value); }

        private string _termError = "", _meaningError = "", _phoneticError = "", _exampleError = "", _formError = "";
        public string TermError { get => _termError; private set => SetProperty(ref _termError, value); }
        public string MeaningError { get => _meaningError; private set => SetProperty(ref _meaningError, value); }
        public string PhoneticError { get => _phoneticError; private set => SetProperty(ref _phoneticError, value); }
        public string ExampleError { get => _exampleError; private set => SetProperty(ref _exampleError, value); }
        public string FormError { get => _formError; private set => SetProperty(ref _formError, value); }
        #endregion

        #region Bộ thẻ
        public ObservableCollection<DeckOption> Decks { get; } = new();

        private DeckOption? _selectedDeck;
        public DeckOption? SelectedDeck { get => _selectedDeck; set { SetProperty(ref _selectedDeck, value); DeckError = ""; } }

        // Chưa có bộ thẻ nào thì bắt buộc tạo bộ mới
        private bool _isNewDeck;
        public bool IsNewDeck
        {
            get => _isNewDeck;
            set { if (SetProperty(ref _isNewDeck, value)) { OnPropertyChanged(nameof(IsChoosingDeck)); OnPropertyChanged(nameof(ToggleDeckText)); DeckError = ""; } }
        }
        public bool IsChoosingDeck => !IsNewDeck;
        public bool HasDecks => Decks.Count > 0;
        public string ToggleDeckText => IsNewDeck ? "Chọn bộ có sẵn" : "＋ Tạo bộ mới";

        private string _newDeckName = "Từ vựng từ bài làm";
        public string NewDeckName { get => _newDeckName; set { SetProperty(ref _newDeckName, value); DeckError = ""; } }

        private string _deckError = "";
        public string DeckError { get => _deckError; private set => SetProperty(ref _deckError, value); }

        private bool _isLoadingDecks;
        public bool IsLoadingDecks { get => _isLoadingDecks; private set => SetProperty(ref _isLoadingDecks, value); }
        #endregion

        private bool _isSaving;
        public bool IsSaving { get => _isSaving; private set => SetProperty(ref _isSaving, value); }

        public ICommand SaveCommand { get; }
        public ICommand CancelCommand { get; }
        public ICommand ToggleNewDeckCommand { get; }

        public async Task InitAsync()
        {
            IsLoadingDecks = true;
            try
            {
                var result = await FlashcardApi.GetDecksAsync();
                Decks.Clear();
                if (result.IsSuccess && result.Data != null)
                    foreach (var d in result.Data) Decks.Add(new DeckOption { Id = d.Id, Name = d.Name });
                else if (!result.IsSuccess)
                    FormError = string.IsNullOrWhiteSpace(result.Message) ? "Không tải được danh sách bộ thẻ." : result.Message;

                OnPropertyChanged(nameof(HasDecks));
                SelectedDeck = Decks.FirstOrDefault(d => d.Id == _lastDeckId) ?? Decks.FirstOrDefault();
                IsNewDeck = Decks.Count == 0;
            }
            finally
            {
                IsLoadingDecks = false;
                CommandManager.InvalidateRequerySuggested();
            }
        }

        private bool Validate()
        {
            TermError = string.IsNullOrWhiteSpace(Term) ? "Vui lòng nhập từ / cụm từ" : Term.Trim().Length > 255 ? "Tối đa 255 ký tự" : "";
            MeaningError = string.IsNullOrWhiteSpace(Meaning) ? "Vui lòng nhập nghĩa" : Meaning.Trim().Length > 255 ? "Tối đa 255 ký tự" : "";
            PhoneticError = Phonetic.Trim().Length > 100 ? "Tối đa 100 ký tự" : "";
            ExampleError = Example.Trim().Length > 1000 ? "Tối đa 1000 ký tự" : "";
            if (IsNewDeck)
                DeckError = string.IsNullOrWhiteSpace(NewDeckName) ? "Vui lòng nhập tên bộ thẻ" : NewDeckName.Trim().Length > 100 ? "Tối đa 100 ký tự" : "";
            else
                DeckError = SelectedDeck == null ? "Vui lòng chọn bộ thẻ" : "";
            return TermError == "" && MeaningError == "" && PhoneticError == "" && ExampleError == "" && DeckError == "";
        }

        private async Task SaveAsync()
        {
            FormError = "";
            if (!Validate()) return;
            IsSaving = true;
            try
            {
                // Tạo bộ mới trước nếu cần
                long deckId;
                string deckName;
                if (IsNewDeck)
                {
                    var created = await FlashcardApi.CreateDeckAsync(new DeckRequest { Name = NewDeckName.Trim() });
                    if (!created.IsSuccess || created.Data == null)
                    {
                        DeckError = created.Code == ErrorCodes.DeckExisted ? "Bạn đã có bộ thẻ tên này, hãy chọn bộ có sẵn"
                                  : string.IsNullOrEmpty(created.GetFieldError("name")) ? created.Message : created.GetFieldError("name");
                        return;
                    }
                    deckId = created.Data.Id;
                    deckName = created.Data.Name;
                    Decks.Insert(0, new DeckOption { Id = deckId, Name = deckName });
                    SelectedDeck = Decks[0];
                    IsNewDeck = false;
                    OnPropertyChanged(nameof(HasDecks));
                }
                else
                {
                    deckId = SelectedDeck!.Id;
                    deckName = SelectedDeck.Name;
                }

                var result = await FlashcardApi.CreateCardFromPassageAsync(_passageId, new FlashcardRequest
                {
                    DeckId = deckId,
                    FrontContent = Term.Trim(),
                    BackContent = Meaning.Trim(),
                    Phonetic = string.IsNullOrWhiteSpace(Phonetic) ? null : Phonetic.Trim(),
                    Example = string.IsNullOrWhiteSpace(Example) ? null : Example.Trim(),
                    ExampleMeaning = string.IsNullOrWhiteSpace(ExampleMeaning) ? null : ExampleMeaning.Trim()
                });
                if (!result.IsSuccess)
                {
                    TermError = result.GetFieldError("frontContent");
                    MeaningError = result.GetFieldError("backContent");
                    PhoneticError = result.GetFieldError("phonetic");
                    ExampleError = result.GetFieldError("example");
                    FormError = result.Code switch
                    {
                        ErrorCodes.FlashcardDetailExisted => $"Thẻ này đã có trong bộ \"{deckName}\" rồi.",
                        ErrorCodes.InvalidInput => "",
                        _ => result.Message
                    };
                    return;
                }

                _lastDeckId = deckId;
                _onSaved($"Đã lưu \"{Term.Trim()}\" vào bộ thẻ \"{deckName}\".");
                _close();
            }
            finally
            {
                IsSaving = false;
                CommandManager.InvalidateRequerySuggested();
            }
        }

        // Lấy câu chứa từ được chọn làm câu ví dụ (bỏ tên người nói ở đầu dòng lời thoại, vd "Anna: ...")
        public static string ExtractSentence(string text, string phrase)
        {
            phrase = phrase.Trim().TrimEnd('.', '!', '?');
            if (string.IsNullOrWhiteSpace(text) || string.IsNullOrWhiteSpace(phrase)) return "";
            int index = text.IndexOf(phrase, StringComparison.OrdinalIgnoreCase);
            if (index < 0) return "";

            int start = index;
            while (start > 0 && !IsSentenceEnd(text[start - 1])) start--;
            int end = index + phrase.Length;
            while (end < text.Length && !IsSentenceEnd(text[end])) end++;
            if (end < text.Length && text[end] != '\n' && text[end] != '\r') end++;   // giữ dấu câu cuối

            string sentence = text[start..end].Trim();
            sentence = Regex.Replace(sentence, @"^[A-Z][\w .'-]{0,30}:\s+", "");
            return Regex.Replace(sentence, @"\s+", " ");
        }

        private static bool IsSentenceEnd(char c) => c is '.' or '!' or '?' or '\n' or '\r';
    }
}
