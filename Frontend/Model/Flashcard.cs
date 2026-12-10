using Frontend.DTO.Flashcard;

namespace Frontend.Model
{
    public enum CardState { New, Learning, Review, Relearning }
    public enum ReviewRating { Again = 1, Hard = 2, Good = 3, Easy = 4 }

    // Một thẻ trong một bộ. Lịch ôn (FSRS) do Backend tính, giao diện chỉ đọc
    class Flashcard
    {
        public long Id { get; set; }
        public long DeckId { get; set; }
        public string DeckName { get; set; } = "";
        public string Term { get; set; } = "";              // mặt trước
        public string Phonetic { get; set; } = "";
        public string Meaning { get; set; } = "";           // mặt sau
        public string Example { get; set; } = "";
        public string ExampleMeaning { get; set; } = "";
        public long? SourcePassageId { get; set; }
        public DateTimeOffset AddedAt { get; set; }

        public CardState State { get; set; } = CardState.New;
        public DateOnly? NextReview { get; set; }           // null: thẻ mới chưa ôn lần nào

        public static Flashcard FromDto(DeckFlashcardDto dto)
        {
            var card = new Flashcard { Id = dto.FlashCardId, DeckId = dto.DeckId, AddedAt = dto.AddedAt ?? DateTimeOffset.Now };
            card.ApplyContent(dto.FrontContent, dto.BackContent, dto.Phonetic, dto.Example, dto.ExampleMeaning);
            card.ApplySchedule(dto);
            card.DeckName = dto.DeckName;
            card.SourcePassageId = dto.SourcePassageId;
            return card;
        }

        public void ApplyContent(string front, string back, string? phonetic, string? example, string? exampleMeaning)
        {
            Term = front;
            Meaning = back;
            Phonetic = phonetic ?? "";
            Example = example ?? "";
            ExampleMeaning = exampleMeaning ?? "";
        }

        // Cập nhật lịch ôn sau khi chấm điểm
        public void ApplySchedule(DeckFlashcardDto dto)
        {
            State = ParseState(dto.FsrsState);
            NextReview = dto.NextReviewDate;
        }

        public static CardState ParseState(string? state) => state?.ToUpperInvariant() switch
        {
            "LEARNING" => CardState.Learning,
            "REVIEW" => CardState.Review,
            "RELEARNING" => CardState.Relearning,
            _ => CardState.New
        };
    }
}
