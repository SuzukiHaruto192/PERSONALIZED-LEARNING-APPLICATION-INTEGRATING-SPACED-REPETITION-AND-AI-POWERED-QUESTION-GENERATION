using Frontend.DTO;
using Frontend.DTO.Flashcard;
using Frontend.Model;
using System.Collections.ObjectModel;
using System.Windows;
using System.Windows.Input;
using System.Windows.Threading;

namespace Frontend.ViewModel.LearnWithFlashcard
{
    class LearnWithFlashcardViewModel : BaseViewModel
    {
        private readonly DispatcherTimer _noticeTimer;

        #region Trạng thái chung
        private bool _isLoading;
        public bool IsLoading { get => _isLoading; private set => SetProperty(ref _isLoading, value); }

        private string _loadError = "";
        public string LoadError
        {
            get => _loadError;
            private set { if (SetProperty(ref _loadError, value)) OnPropertyChanged(nameof(HasLoadError)); }
        }
        public bool HasLoadError => !string.IsNullOrEmpty(LoadError);

        // Thông báo ngắn (lưu thẻ, xoá thẻ...) tự ẩn sau vài giây
        private string _notice = "";
        public string Notice
        {
            get => _notice;
            private set { if (SetProperty(ref _notice, value)) OnPropertyChanged(nameof(HasNotice)); }
        }
        public bool HasNotice => !string.IsNullOrEmpty(Notice);

        public ICommand ReloadCommand { get; }
        #endregion

        #region Bộ thẻ
        public ObservableCollection<DeckViewModel> Decks { get; } = new();

        private DeckViewModel? _selectedDeck;
        public DeckViewModel? SelectedDeck
        {
            get => _selectedDeck;
            set
            {
                if (SetProperty(ref _selectedDeck, value))
                {
                    OnPropertyChanged(nameof(HasSelectedDeck));
                    CloseCardForm();
                    IsRenaming = false;
                    if (value != null && !value.IsCardsLoaded) _ = LoadCardsAsync(value, reset: true);
                }
            }
        }
        public bool HasSelectedDeck => SelectedDeck != null;

        private bool _isLoadingCards;
        public bool IsLoadingCards { get => _isLoadingCards; private set => SetProperty(ref _isLoadingCards, value); }

        public ICommand LoadMoreCardsCommand { get; }
        public ICommand DeleteDeckCommand { get; }

        // Tổng số thẻ cần học hôm nay của mọi bộ (nút "Ôn tất cả")
        public long TotalStudyToday => Decks.Sum(d => d.StudyCount);
        public bool HasAnyStudy => TotalStudyToday > 0;
        public ICommand StartAllReviewCommand { get; }
        #endregion

        #region Tạo / đổi tên bộ thẻ
        private string _newDeckName = "";
        public string NewDeckName { get => _newDeckName; set { SetProperty(ref _newDeckName, value); NewDeckError = ""; } }

        private string _newDeckError = "";
        public string NewDeckError { get => _newDeckError; private set => SetProperty(ref _newDeckError, value); }

        private bool _isCreatingDeck;
        public ICommand CreateDeckCommand { get; }

        private bool _isRenaming;
        public bool IsRenaming { get => _isRenaming; private set => SetProperty(ref _isRenaming, value); }

        private string _renameText = "";
        public string RenameText { get => _renameText; set { SetProperty(ref _renameText, value); RenameError = ""; } }

        private string _renameError = "";
        public string RenameError { get => _renameError; private set => SetProperty(ref _renameError, value); }

        public ICommand StartRenameCommand { get; }
        public ICommand SaveRenameCommand { get; }
        public ICommand CancelRenameCommand { get; }
        #endregion

        #region Thêm / sửa thẻ
        private bool _isCardFormOpen;
        public bool IsCardFormOpen { get => _isCardFormOpen; private set => SetProperty(ref _isCardFormOpen, value); }

        // null: đang thêm thẻ mới
        private FlashcardItemViewModel? _editingCard;
        public FlashcardItemViewModel? EditingCard
        {
            get => _editingCard;
            private set { if (SetProperty(ref _editingCard, value)) { OnPropertyChanged(nameof(CardFormTitle)); OnPropertyChanged(nameof(CardFormSaveText)); } }
        }
        public string CardFormTitle => EditingCard == null ? "Thêm thẻ mới" : "Sửa thẻ";
        public string CardFormSaveText => EditingCard == null ? "Lưu thẻ" : "Lưu thay đổi";

        private string _newTerm = "";
        public string NewTerm { get => _newTerm; set { SetProperty(ref _newTerm, value); TermError = ""; } }

        private string _newPhonetic = "";
        public string NewPhonetic { get => _newPhonetic; set { SetProperty(ref _newPhonetic, value); PhoneticError = ""; } }

        private string _newMeaning = "";
        public string NewMeaning { get => _newMeaning; set { SetProperty(ref _newMeaning, value); MeaningError = ""; } }

        private string _newExample = "";
        public string NewExample { get => _newExample; set { SetProperty(ref _newExample, value); ExampleError = ""; } }

        private string _newExampleMeaning = "";
        public string NewExampleMeaning { get => _newExampleMeaning; set { SetProperty(ref _newExampleMeaning, value); ExampleMeaningError = ""; } }

        private string _termError = "", _phoneticError = "", _meaningError = "", _exampleError = "", _exampleMeaningError = "", _cardFormError = "";
        public string TermError { get => _termError; private set => SetProperty(ref _termError, value); }
        public string PhoneticError { get => _phoneticError; private set => SetProperty(ref _phoneticError, value); }
        public string MeaningError { get => _meaningError; private set => SetProperty(ref _meaningError, value); }
        public string ExampleError { get => _exampleError; private set => SetProperty(ref _exampleError, value); }
        public string ExampleMeaningError { get => _exampleMeaningError; private set => SetProperty(ref _exampleMeaningError, value); }
        public string CardFormError { get => _cardFormError; private set => SetProperty(ref _cardFormError, value); }

        private bool _isSavingCard;
        public bool IsSavingCard { get => _isSavingCard; private set => SetProperty(ref _isSavingCard, value); }

        public ICommand ToggleAddCardCommand { get; }
        public ICommand SaveCardCommand { get; }
        public ICommand CancelCardFormCommand { get; }
        #endregion

        #region Ôn tập
        private readonly LinkedList<FlashcardItemViewModel> _reviewQueue = new();
        // Thẻ đã gửi điểm lên máy chủ trong phiên này (khoá: bộ + thẻ)
        private readonly HashSet<(long DeckId, long CardId)> _graded = new();
        private long? _reviewDeckId;     // null: ôn mọi bộ
        // Máy chủ có thể còn thẻ đến hạn chưa tải (thẻ đến hạn lấy theo đợt DueBatchSize thẻ)
        private bool _hasMoreDue;

        private bool _isReviewing;
        public bool IsReviewing
        {
            get => _isReviewing;
            private set { if (SetProperty(ref _isReviewing, value)) OnPropertyChanged(nameof(IsManaging)); }
        }
        public bool IsManaging => !IsReviewing;

        private bool _isStartingReview;
        public bool IsStartingReview { get => _isStartingReview; private set => SetProperty(ref _isStartingReview, value); }

        private string _reviewTitle = "";
        public string ReviewTitle { get => _reviewTitle; private set => SetProperty(ref _reviewTitle, value); }

        private FlashcardItemViewModel? _currentCard;
        public FlashcardItemViewModel? CurrentCard { get => _currentCard; private set => SetProperty(ref _currentCard, value); }

        private bool _isFlipped;
        public bool IsFlipped
        {
            get => _isFlipped;
            private set { if (SetProperty(ref _isFlipped, value)) OnPropertyChanged(nameof(IsFront)); }
        }
        public bool IsFront => !IsFlipped;

        private bool _isReviewFinished;
        public bool IsReviewFinished
        {
            get => _isReviewFinished;
            private set { if (SetProperty(ref _isReviewFinished, value)) OnPropertyChanged(nameof(IsReviewActive)); }
        }
        public bool IsReviewActive => !IsReviewFinished;

        // Số thẻ khác nhau trong phiên / số thẻ đã nhớ được (chấm khác "Quên")
        private int _reviewTotal;
        public int ReviewTotal { get => _reviewTotal; private set => SetProperty(ref _reviewTotal, value); }

        private int _completed;
        public int Completed { get => _completed; private set => SetProperty(ref _completed, value); }

        private int _againCount;
        public int AgainCount { get => _againCount; private set => SetProperty(ref _againCount, value); }

        private int _newLearned;
        public int NewLearned { get => _newLearned; private set => SetProperty(ref _newLearned, value); }

        public int RemainingInQueue => _reviewQueue.Count;

        private bool _isRating;
        private string _reviewError = "";
        public string ReviewError
        {
            get => _reviewError;
            private set { if (SetProperty(ref _reviewError, value)) OnPropertyChanged(nameof(HasReviewError)); }
        }
        public bool HasReviewError => !string.IsNullOrEmpty(ReviewError);

        public string FinishedText => AgainCount > 0
            ? $"Bạn đã ôn {Completed} thẻ ({NewLearned} thẻ mới), có {AgainCount} lần quên được luyện lại ngay trong phiên."
            : $"Bạn đã ôn {Completed} thẻ ({NewLearned} thẻ mới).";

        public ICommand StartReviewCommand { get; }
        public ICommand FlipCommand { get; }
        public ICommand RateCommand { get; }
        public ICommand ExitReviewCommand { get; }
        #endregion

        public LearnWithFlashcardViewModel()
        {
            _noticeTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(3.5) };
            _noticeTimer.Tick += (_, _) => { _noticeTimer.Stop(); Notice = ""; };

            ReloadCommand = new RelayCommand(async _ => await LoadAsync());
            LoadMoreCardsCommand = new RelayCommand(async _ => { if (SelectedDeck != null) await LoadCardsAsync(SelectedDeck, reset: false); },
                                                    _ => SelectedDeck?.HasMoreCards == true && !IsLoadingCards);
            DeleteDeckCommand = new RelayCommand(async _ => await DeleteDeckAsync(), _ => HasSelectedDeck);
            StartAllReviewCommand = new RelayCommand(async _ => await StartReviewAsync(null), _ => !IsStartingReview);

            CreateDeckCommand = new RelayCommand(async _ => await CreateDeckAsync(),
                                                 _ => !_isCreatingDeck && !string.IsNullOrWhiteSpace(NewDeckName));
            StartRenameCommand = new RelayCommand(_ => { RenameText = SelectedDeck?.Name ?? ""; IsRenaming = true; }, _ => HasSelectedDeck);
            SaveRenameCommand = new RelayCommand(async _ => await RenameDeckAsync(), _ => !string.IsNullOrWhiteSpace(RenameText));
            CancelRenameCommand = new RelayCommand(_ => IsRenaming = false);

            ToggleAddCardCommand = new RelayCommand(_ =>
            {
                if (IsCardFormOpen && EditingCard == null) CloseCardForm();
                else OpenCardForm(null);
            }, _ => HasSelectedDeck);
            SaveCardCommand = new RelayCommand(async _ => await SaveCardAsync(), _ => !IsSavingCard);
            CancelCardFormCommand = new RelayCommand(_ => CloseCardForm());

            StartReviewCommand = new RelayCommand(async _ => { if (SelectedDeck != null) await StartReviewAsync(SelectedDeck); },
                                                  _ => SelectedDeck?.HasStudy == true && !IsStartingReview);
            FlipCommand = new RelayCommand(_ => IsFlipped = !IsFlipped, _ => CurrentCard != null);
            RateCommand = new RelayCommand(async p => await RateAsync(p), _ => IsFlipped && !_isRating);
            ExitReviewCommand = new RelayCommand(async _ => await ExitReviewAsync());
        }

        #region Tải dữ liệu
        // Gọi mỗi lần mở trang Flashcard
        public async Task LoadAsync()
        {
            if (IsReviewing) return;    // đang ôn thì không tải lại giữa chừng
            IsLoading = true;
            LoadError = "";
            try
            {
                var result = await FlashcardApi.GetDecksAsync();
                if (!result.IsSuccess || result.Data == null)
                {
                    LoadError = string.IsNullOrWhiteSpace(result.Message) ? "Không tải được danh sách bộ thẻ." : result.Message;
                    return;
                }

                long? selectedId = SelectedDeck?.Id;
                Decks.Clear();
                foreach (var dto in result.Data)
                    Decks.Add(new DeckViewModel(Deck.FromDto(dto)));
                RaiseTotals();

                // Giữ bộ đang chọn; thẻ của bộ đó tải lại để thấy lịch ôn mới
                _selectedDeck = null;
                SelectedDeck = Decks.FirstOrDefault(d => d.Id == selectedId) ?? Decks.FirstOrDefault();
                if (SelectedDeck == null) OnPropertyChanged(nameof(HasSelectedDeck));
            }
            finally
            {
                IsLoading = false;
            }
        }

        private async Task LoadCardsAsync(DeckViewModel deck, bool reset)
        {
            IsLoadingCards = true;
            try
            {
                int page = reset ? 0 : deck.LoadedPages;
                var result = await FlashcardApi.GetDeckCardsAsync(deck.Id, page);
                if (!result.IsSuccess || result.Data == null)
                {
                    ShowNotice(string.IsNullOrWhiteSpace(result.Message) ? "Không tải được thẻ của bộ này." : result.Message);
                    return;
                }

                if (reset) deck.Cards.Clear();
                foreach (var dto in result.Data.Content)
                    deck.Cards.Add(CreateItem(Flashcard.FromDto(dto)));

                deck.LoadedPages = page + 1;
                deck.IsCardsLoaded = true;
                deck.HasMoreCards = deck.Cards.Count < result.Data.TotalElements;
            }
            finally
            {
                IsLoadingCards = false;
            }
        }

        // Cập nhật số liệu của một bộ sau khi thêm / xoá / ôn thẻ
        private async Task RefreshDeckStatsAsync(DeckViewModel deck)
        {
            var result = await FlashcardApi.GetDeckAsync(deck.Id);
            if (!result.IsSuccess || result.Data == null) return;
            deck.Model.ApplyStats(result.Data.Stats);
            deck.Refresh();
            RaiseTotals();
        }

        private void RaiseTotals()
        {
            OnPropertyChanged(nameof(TotalStudyToday));
            OnPropertyChanged(nameof(HasAnyStudy));
        }

        private FlashcardItemViewModel CreateItem(Flashcard card)
            => new(card, item => OpenCardForm(item), async item => await RemoveCardAsync(item));
        #endregion

        #region Bộ thẻ
        private async Task CreateDeckAsync()
        {
            _isCreatingDeck = true;
            try
            {
                var result = await FlashcardApi.CreateDeckAsync(new DeckRequest { Name = NewDeckName.Trim() });
                if (!result.IsSuccess || result.Data == null)
                {
                    NewDeckError = result.Code == ErrorCodes.DeckExisted ? "Bạn đã có bộ thẻ tên này"
                                 : FirstFieldError(result, "name") ?? result.Message;
                    return;
                }

                var deck = new DeckViewModel(Deck.FromDto(result.Data)) { IsCardsLoaded = true };
                Decks.Insert(0, deck);     // backend xếp bộ mới nhất lên đầu
                NewDeckName = "";
                SelectedDeck = deck;
                OpenCardForm(null);
            }
            finally
            {
                _isCreatingDeck = false;
            }
        }

        private async Task RenameDeckAsync()
        {
            if (SelectedDeck == null) return;
            var deck = SelectedDeck;
            var result = await FlashcardApi.UpdateDeckAsync(deck.Id,
                new DeckRequest { Name = RenameText.Trim(), Description = string.IsNullOrWhiteSpace(deck.Model.Description) ? null : deck.Model.Description });
            if (!result.IsSuccess || result.Data == null)
            {
                RenameError = result.Code == ErrorCodes.DeckExisted ? "Bạn đã có bộ thẻ tên này"
                            : FirstFieldError(result, "name") ?? result.Message;
                return;
            }
            deck.Model.Name = result.Data.Name;
            deck.Refresh();
            IsRenaming = false;
        }

        private async Task DeleteDeckAsync()
        {
            if (SelectedDeck == null) return;
            var deck = SelectedDeck;
            var answer = MessageBox.Show(
                $"Xoá bộ thẻ \"{deck.Name}\" cùng lịch ôn của {deck.TotalCount} thẻ trong bộ?\nThao tác này không hoàn tác được.",
                "Xoá bộ thẻ", MessageBoxButton.YesNo, MessageBoxImage.Warning);
            if (answer != MessageBoxResult.Yes) return;

            var result = await FlashcardApi.DeleteDeckAsync(deck.Id);
            if (!result.IsSuccess)
            {
                ShowNotice(string.IsNullOrWhiteSpace(result.Message) ? "Không xoá được bộ thẻ." : result.Message);
                return;
            }
            int index = Decks.IndexOf(deck);
            Decks.Remove(deck);
            SelectedDeck = Decks.Count == 0 ? null : Decks[Math.Min(index, Decks.Count - 1)];
            RaiseTotals();
            ShowNotice($"Đã xoá bộ thẻ \"{deck.Name}\".");
        }
        #endregion

        #region Thêm / sửa / xoá thẻ
        private void OpenCardForm(FlashcardItemViewModel? card)
        {
            EditingCard = card;
            NewTerm = card?.Term ?? "";
            NewPhonetic = card?.Phonetic ?? "";
            NewMeaning = card?.Meaning ?? "";
            NewExample = card?.Example ?? "";
            NewExampleMeaning = card?.ExampleMeaning ?? "";
            CardFormError = "";
            IsCardFormOpen = true;
        }

        private void CloseCardForm()
        {
            IsCardFormOpen = false;
            EditingCard = null;
            NewTerm = NewPhonetic = NewMeaning = NewExample = NewExampleMeaning = "";
            CardFormError = "";
        }

        private bool ValidateCardForm()
        {
            TermError = string.IsNullOrWhiteSpace(NewTerm) ? "Vui lòng nhập từ / cụm từ"
                      : NewTerm.Trim().Length > 255 ? "Tối đa 255 ký tự" : "";
            MeaningError = string.IsNullOrWhiteSpace(NewMeaning) ? "Vui lòng nhập nghĩa"
                         : NewMeaning.Trim().Length > 255 ? "Tối đa 255 ký tự" : "";
            PhoneticError = NewPhonetic.Trim().Length > 100 ? "Tối đa 100 ký tự" : "";
            ExampleError = NewExample.Trim().Length > 1000 ? "Tối đa 1000 ký tự" : "";
            ExampleMeaningError = NewExampleMeaning.Trim().Length > 1000 ? "Tối đa 1000 ký tự" : "";
            return TermError == "" && MeaningError == "" && PhoneticError == "" && ExampleError == "" && ExampleMeaningError == "";
        }

        private FlashcardRequest BuildCardRequest(long? deckId) => new()
        {
            DeckId = deckId,
            FrontContent = NewTerm.Trim(),
            BackContent = NewMeaning.Trim(),
            Phonetic = NullIfBlank(NewPhonetic),
            Example = NullIfBlank(NewExample),
            ExampleMeaning = NullIfBlank(NewExampleMeaning)
        };

        private async Task SaveCardAsync()
        {
            if (SelectedDeck == null || !ValidateCardForm()) return;
            var deck = SelectedDeck;
            IsSavingCard = true;
            CardFormError = "";
            try
            {
                if (EditingCard == null)
                {
                    var result = await FlashcardApi.CreateCardAsync(BuildCardRequest(deck.Id));
                    if (!result.IsSuccess || result.Data == null) { ApplyCardErrors(result); return; }

                    deck.Cards.Insert(0, CreateItem(Flashcard.FromDto(result.Data)));
                    ShowNotice($"Đã thêm \"{result.Data.FrontContent}\" vào bộ thẻ.");
                    // Giữ form mở để thêm thẻ tiếp
                    NewTerm = NewPhonetic = NewMeaning = NewExample = NewExampleMeaning = "";
                }
                else
                {
                    var card = EditingCard;
                    var result = await FlashcardApi.UpdateCardAsync(card.Model.Id, BuildCardRequest(null));
                    if (!result.IsSuccess || result.Data == null) { ApplyCardErrors(result); return; }

                    card.Model.Id = result.Data.Id;     // thẻ dùng chung có thể được tách thành bản sao mới
                    card.Model.ApplyContent(result.Data.FrontContent, result.Data.BackContent,
                                            result.Data.Phonetic, result.Data.Example, result.Data.ExampleMeaning);
                    card.Refresh();
                    CloseCardForm();
                    ShowNotice("Đã lưu thay đổi.");
                }
                await RefreshDeckStatsAsync(deck);
            }
            finally
            {
                IsSavingCard = false;
            }
        }

        private void ApplyCardErrors<T>(APIResponse<T> result)
        {
            TermError = result.GetFieldError("frontContent");
            MeaningError = result.GetFieldError("backContent");
            PhoneticError = result.GetFieldError("phonetic");
            ExampleError = result.GetFieldError("example");
            ExampleMeaningError = result.GetFieldError("exampleMeaning");

            CardFormError = result.Code switch
            {
                ErrorCodes.FlashcardDetailExisted => "Thẻ này đã có trong bộ rồi.",
                ErrorCodes.FlashcardContentExisted => "Bạn đã có một thẻ khác với cùng từ và nghĩa.",
                ErrorCodes.InvalidInput => "",
                _ => result.Message
            };
        }

        private async Task RemoveCardAsync(FlashcardItemViewModel card)
        {
            if (SelectedDeck == null) return;
            var deck = SelectedDeck;
            var answer = MessageBox.Show($"Gỡ thẻ \"{card.Term}\" khỏi bộ \"{deck.Name}\"?\nLịch ôn của thẻ trong bộ này sẽ mất.",
                                         "Xoá thẻ", MessageBoxButton.YesNo, MessageBoxImage.Question);
            if (answer != MessageBoxResult.Yes) return;

            var result = await FlashcardApi.RemoveCardFromDeckAsync(deck.Id, card.Model.Id);
            if (!result.IsSuccess)
            {
                ShowNotice(string.IsNullOrWhiteSpace(result.Message) ? "Không xoá được thẻ." : result.Message);
                return;
            }
            deck.Cards.Remove(card);
            if (EditingCard == card) CloseCardForm();
            ShowNotice($"Đã xoá thẻ \"{card.Term}\".");
            await RefreshDeckStatsAsync(deck);
        }
        #endregion

        #region Ôn tập
        // deck = null: ôn mọi bộ (nút "Ôn ngay" ở Màn hình chính)
        public async Task StartReviewAsync(DeckViewModel? deck)
        {
            if (IsStartingReview) return;
            IsStartingReview = true;
            try
            {
                var due = await FlashcardApi.GetDueAsync(deck?.Id, 0);
                if (!due.IsSuccess || due.Data == null)
                {
                    ShowNotice(string.IsNullOrWhiteSpace(due.Message) ? "Không bắt đầu được phiên ôn." : due.Message);
                    return;
                }
                var fresh = await FlashcardApi.GetNewAsync(deck?.Id);
                if (!fresh.IsSuccess || fresh.Data == null)
                {
                    ShowNotice(string.IsNullOrWhiteSpace(fresh.Message) ? "Không bắt đầu được phiên ôn." : fresh.Message);
                    return;
                }

                _reviewQueue.Clear();
                _graded.Clear();
                // Thẻ đến hạn trước, thẻ mới sau
                foreach (var dto in due.Data.Content)
                    _reviewQueue.AddLast(new FlashcardItemViewModel(Flashcard.FromDto(dto)));
                foreach (var dto in fresh.Data)
                    _reviewQueue.AddLast(new FlashcardItemViewModel(Flashcard.FromDto(dto)));
                _hasMoreDue = due.Data.TotalElements > due.Data.Content.Count;

                if (_reviewQueue.Count == 0)
                {
                    ShowNotice("Hôm nay không còn thẻ nào cần học. Quay lại vào ngày mai nhé!");
                    return;
                }

                _reviewDeckId = deck?.Id;
                ReviewTitle = deck?.Name ?? "Ôn tất cả bộ thẻ";
                // Tổng gồm cả thẻ đến hạn chưa tải (lấy ở các đợt sau)
                ReviewTotal = (int)due.Data.TotalElements + fresh.Data.Count;
                Completed = 0;
                AgainCount = 0;
                NewLearned = 0;
                ReviewError = "";
                IsReviewFinished = false;
                IsReviewing = true;
                await ShowNextCardAsync();
            }
            finally
            {
                IsStartingReview = false;
            }
        }

        private async Task ShowNextCardAsync()
        {
            if (_reviewQueue.Count == 0 && _hasMoreDue)
                await LoadMoreDueAsync();

            OnPropertyChanged(nameof(RemainingInQueue));
            if (_reviewQueue.Count == 0)
            {
                CurrentCard = null;
                IsFlipped = false;
                OnPropertyChanged(nameof(FinishedText));
                IsReviewFinished = true;
                return;
            }

            CurrentCard = _reviewQueue.First!.Value;
            _reviewQueue.RemoveFirst();
            IsFlipped = false;
        }

        // Hết đợt thẻ đến hạn: gọi lại /flashcards/due lấy đợt tiếp. Thẻ đã chấm thường không còn đến hạn nên đọc lại
        // từ trang đầu; thẻ đã chấm mà vẫn đến hạn hôm nay thì bỏ qua (đã luyện lại trong phiên) và đọc trang sau
        private async Task LoadMoreDueAsync()
        {
            for (int page = 0; ; page++)
            {
                var result = await FlashcardApi.GetDueAsync(_reviewDeckId, page);
                if (!result.IsSuccess || result.Data == null)
                {
                    ReviewError = string.IsNullOrWhiteSpace(result.Message)
                        ? "Không tải được thẻ đến hạn tiếp theo."
                        : result.Message;
                    _hasMoreDue = false;
                    return;
                }

                var content = result.Data.Content;
                foreach (var dto in content)
                {
                    if (!_graded.Contains((dto.DeckId, dto.FlashCardId)))
                        _reviewQueue.AddLast(new FlashcardItemViewModel(Flashcard.FromDto(dto)));
                }

                if (_reviewQueue.Count > 0)
                {
                    // Số thẻ đến hạn có thể tăng so với lúc bắt đầu (vd qua ngày mới)
                    ReviewTotal = Math.Max(ReviewTotal, Completed + _reviewQueue.Count);
                    return;
                }
                if (content.Count < FlashcardApi.DueBatchSize)
                {
                    _hasMoreDue = false;
                    return;
                }
            }
        }

        private async Task RateAsync(object? parameter)
        {
            if (parameter is not ReviewRating rating || CurrentCard == null || _isRating) return;
            var card = CurrentCard;
            var key = (card.Model.DeckId, card.Model.Id);
            _isRating = true;
            ReviewError = "";
            try
            {
                // Chỉ gửi điểm lần đầu: chấm lại trong cùng ngày sẽ làm lệch lịch ôn FSRS
                if (!_graded.Contains(key))
                {
                    bool wasNew = card.IsNew;
                    var result = await FlashcardApi.ReviewAsync(new ReviewRequest
                    {
                        DeckId = card.Model.DeckId,
                        FlashCardId = card.Model.Id,
                        Rating = (int)rating
                    });
                    if (!result.IsSuccess || result.Data == null)
                    {
                        ReviewError = (string.IsNullOrWhiteSpace(result.Message) ? "Không lưu được kết quả." : result.Message)
                                      + " Thẻ được đưa xuống cuối để thử lại.";
                        _reviewQueue.AddLast(card);
                        await ShowNextCardAsync();
                        return;
                    }
                    _graded.Add(key);
                    if (wasNew) NewLearned++;
                    card.Model.ApplySchedule(result.Data);
                }

                if (rating == ReviewRating.Again)
                {
                    // Quên: luyện lại ở cuối phiên
                    AgainCount++;
                    card.IsRepeat = true;
                    card.Refresh();
                    _reviewQueue.AddLast(card);
                }
                else
                {
                    Completed++;
                }
                await ShowNextCardAsync();
            }
            finally
            {
                _isRating = false;
                CommandManager.InvalidateRequerySuggested();
            }
        }

        private async Task ExitReviewAsync()
        {
            bool graded = _graded.Count > 0;
            IsReviewing = false;
            CurrentCard = null;
            _reviewQueue.Clear();
            if (graded) await LoadAsync();      // lịch ôn và số thẻ cần học đã đổi
        }
        #endregion

        #region Tiện ích
        private void ShowNotice(string message)
        {
            Notice = message;
            _noticeTimer.Stop();
            _noticeTimer.Start();
        }

        private static string? FirstFieldError<T>(APIResponse<T> result, string field)
        {
            var text = result.GetFieldError(field);
            return string.IsNullOrEmpty(text) ? null : text;
        }

        private static string? NullIfBlank(string value) => string.IsNullOrWhiteSpace(value) ? null : value.Trim();
        #endregion
    }
}
