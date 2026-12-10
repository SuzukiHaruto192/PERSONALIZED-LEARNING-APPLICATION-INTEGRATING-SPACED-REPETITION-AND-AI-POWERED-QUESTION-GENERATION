using Frontend.Model;
using System.Windows.Input;

namespace Frontend.ViewModel.LearnWithFlashcard
{
    class FlashcardItemViewModel : BaseViewModel
    {
        public FlashcardItemViewModel(Flashcard model, Action<FlashcardItemViewModel>? onEdit = null,
                                      Action<FlashcardItemViewModel>? onDelete = null)
        {
            Model = model;
            EditCommand = new RelayCommand(_ => onEdit?.Invoke(this));
            DeleteCommand = new RelayCommand(_ => onDelete?.Invoke(this));
        }

        public Flashcard Model { get; }

        public string Term => Model.Term;
        public string Phonetic => Model.Phonetic;
        public string Meaning => Model.Meaning;
        public string Example => Model.Example;
        public string ExampleMeaning => Model.ExampleMeaning;
        public string DeckName => Model.DeckName;
        public bool HasPhonetic => !string.IsNullOrWhiteSpace(Phonetic);
        public bool HasExample => !string.IsNullOrWhiteSpace(Example);
        public bool HasExampleMeaning => !string.IsNullOrWhiteSpace(ExampleMeaning);
        public bool FromPassage => Model.SourcePassageId != null;

        public bool IsNew => Model.State == CardState.New;
        public bool IsLearning => Model.State is CardState.Learning or CardState.Relearning;
        public bool IsDue => Model.NextReview != null && Model.NextReview.Value <= DateOnly.FromDateTime(DateTime.Today);

        public string StatusText
        {
            get
            {
                if (IsNew) return "Mới";
                if (IsDue) return "Đến hạn";
                if (Model.NextReview == null) return IsLearning ? "Đang học" : "";
                int days = Model.NextReview.Value.DayNumber - DateOnly.FromDateTime(DateTime.Today).DayNumber;
                return days == 1 ? "Ôn lại ngày mai" : $"Ôn lại sau {days} ngày";
            }
        }

        #region Trong phiên ôn
        // Thẻ bị bấm "Quên" được hiện lại ở cuối phiên để luyện thêm (không gửi điểm lần nữa)
        private bool _isRepeat;
        public bool IsRepeat { get => _isRepeat; set { if (SetProperty(ref _isRepeat, value)) OnPropertyChanged(nameof(SessionBadge)); } }
        public string SessionBadge => IsRepeat ? "Ôn lại trong phiên" : IsNew ? "Thẻ mới" : "Đến hạn ôn";
        #endregion

        public ICommand EditCommand { get; }
        public ICommand DeleteCommand { get; }

        public void Refresh()
        {
            foreach (var name in new[] { nameof(Term), nameof(Phonetic), nameof(Meaning), nameof(Example), nameof(ExampleMeaning),
                                         nameof(HasPhonetic), nameof(HasExample), nameof(HasExampleMeaning),
                                         nameof(IsNew), nameof(IsLearning), nameof(IsDue), nameof(StatusText), nameof(SessionBadge) })
                OnPropertyChanged(name);
        }
    }
}
