using Frontend.Model;
using System.Collections.ObjectModel;

namespace Frontend.ViewModel.LearnWithFlashcard
{
    class DeckViewModel : BaseViewModel
    {
        // Màu nền ô chữ cái đầu, chọn theo id để mỗi bộ giữ một màu cố định
        private static readonly string[] Accents = { "#E6EEFB", "#E3F6EA", "#FFF4D6", "#F0E9FB", "#FDECEC", "#E0F4F7" };
        private static readonly string[] AccentTexts = { "#0B3A82", "#1E7B45", "#8A6100", "#5B3A9E", "#B3261E", "#0E6E7E" };

        public Deck Model { get; }
        public ObservableCollection<FlashcardItemViewModel> Cards { get; } = new();

        // Đã tải danh sách thẻ (thẻ chỉ tải khi chọn bộ)
        public bool IsCardsLoaded { get; set; }
        public int LoadedPages { get; set; }

        private bool _hasMoreCards;
        public bool HasMoreCards { get => _hasMoreCards; set => SetProperty(ref _hasMoreCards, value); }

        public DeckViewModel(Deck model)
        {
            Model = model;
        }

        public long Id => Model.Id;
        public string Name => Model.Name;
        public string Initial => string.IsNullOrWhiteSpace(Model.Name) ? "?" : Model.Name.Trim()[..1].ToUpperInvariant();
        public string AccentBackground => Accents[(int)(Model.Id % Accents.Length)];
        public string AccentForeground => AccentTexts[(int)(Model.Id % AccentTexts.Length)];

        public long TotalCount => Model.TotalCards;
        public long DueCount => Model.DueToday;
        public long NewAvailableCount => Model.NewAvailableToday;
        public long StudyCount => Model.StudyToday;
        public bool HasStudy => Model.StudyToday > 0;
        public bool IsEmpty => Model.TotalCards == 0;

        // Dòng phụ trong danh sách bộ thẻ
        public string ListSummary => Model.TotalCards == 0
            ? "Chưa có thẻ"
            : Model.StudyToday > 0 ? $"{Model.TotalCards} thẻ · {Model.StudyToday} cần học hôm nay" : $"{Model.TotalCards} thẻ · đã học xong hôm nay";

        // Dòng phụ ở tiêu đề bộ thẻ đang chọn
        public string HeaderSummary
        {
            get
            {
                var parts = new List<string> { $"{Model.TotalCards} thẻ" };
                parts.Add($"{Model.DueToday} thẻ đến hạn ôn");
                if (Model.NewCards > 0) parts.Add($"{Model.NewAvailableToday} thẻ mới hôm nay (còn {Model.NewCards} thẻ mới)");
                return string.Join(" · ", parts);
            }
        }

        public void Refresh()
        {
            OnPropertyChanged(nameof(Name));
            OnPropertyChanged(nameof(Initial));
            OnPropertyChanged(nameof(TotalCount));
            OnPropertyChanged(nameof(DueCount));
            OnPropertyChanged(nameof(NewAvailableCount));
            OnPropertyChanged(nameof(StudyCount));
            OnPropertyChanged(nameof(HasStudy));
            OnPropertyChanged(nameof(IsEmpty));
            OnPropertyChanged(nameof(ListSummary));
            OnPropertyChanged(nameof(HeaderSummary));
        }
    }
}
