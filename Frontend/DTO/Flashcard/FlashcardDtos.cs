namespace Frontend.DTO.Flashcard
{
    // GET /decks: bộ thẻ kèm thống kê
    public class DeckDto
    {
        public long Id { get; set; }
        public string Name { get; set; } = "";
        public string? Description { get; set; }
        public DateTimeOffset? CreatedAt { get; set; }
        public DeckStatsDto? Stats { get; set; }
    }

    public class DeckStatsDto
    {
        public long TotalCards { get; set; }
        public long DueToday { get; set; }
        public long NewCards { get; set; }
        public long Learning { get; set; }
        public long Review { get; set; }
        public long Relearning { get; set; }
        public long NewIntroducedToday { get; set; }    // thẻ mới đã học hôm nay
        public long NewAvailableToday { get; set; }     // thẻ mới còn được học hôm nay
        public long StudyToday { get; set; }            // = DueToday + NewAvailableToday
    }

    // GET /decks/{id}
    public class DeckDetailDto
    {
        public long Id { get; set; }
        public string Name { get; set; } = "";
        public string? Description { get; set; }
        public DeckStatsDto? Stats { get; set; }
    }

    // Một thẻ trong một bộ, kèm lịch ôn FSRS
    public class DeckFlashcardDto
    {
        public long DeckId { get; set; }
        public string DeckName { get; set; } = "";
        public long FlashCardId { get; set; }
        public string FrontContent { get; set; } = "";
        public string BackContent { get; set; } = "";
        public string? Example { get; set; }
        public string? Phonetic { get; set; }
        public string? ExampleMeaning { get; set; }
        public long? SourcePassageId { get; set; }
        public string FsrsState { get; set; } = "NEW";      // NEW | LEARNING | REVIEW | RELEARNING
        public int Lapses { get; set; }
        public DateOnly? LastReviewDate { get; set; }
        public DateOnly? NextReviewDate { get; set; }
        public long OverdueDays { get; set; }
        public DateTimeOffset? AddedAt { get; set; }    // có thể null nếu máy chủ chưa ghi xong thời điểm thêm
    }

    // PUT /flashcards/{id}
    public class FlashcardDto
    {
        public long Id { get; set; }
        public string FrontContent { get; set; } = "";
        public string BackContent { get; set; } = "";
        public string? Example { get; set; }
        public string? Phonetic { get; set; }
        public string? ExampleMeaning { get; set; }
    }

    // Phiên học hôm nay: thẻ đến hạn trước, thẻ mới sau
    public class StudySessionDto
    {
        public long DueTotal { get; set; }
        public int DueCount { get; set; }
        public int NewCount { get; set; }
        public int NewCardsPerDay { get; set; }
        public List<DeckFlashcardDto> Cards { get; set; } = new();
    }

    public class DeckRequest
    {
        public string Name { get; set; } = "";
        public string? Description { get; set; }
    }

    public class FlashcardRequest
    {
        public long? DeckId { get; set; }                   // chỉ cần khi tạo thẻ
        public string FrontContent { get; set; } = "";
        public string BackContent { get; set; } = "";
        public string? Example { get; set; }
        public string? Phonetic { get; set; }
        public string? ExampleMeaning { get; set; }
    }

    public class ReviewRequest
    {
        public long DeckId { get; set; }
        public long FlashCardId { get; set; }
        public int Rating { get; set; }                     // 1 Again, 2 Hard, 3 Good, 4 Easy
    }
}
