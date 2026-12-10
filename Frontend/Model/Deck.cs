using Frontend.DTO.Flashcard;

namespace Frontend.Model
{
    // Bộ thẻ, số liệu thống kê do Backend tính
    class Deck
    {
        public long Id { get; set; }
        public string Name { get; set; } = "";
        public string Description { get; set; } = "";
        public DateTimeOffset CreatedAt { get; set; }

        public long TotalCards { get; set; }
        public long DueToday { get; set; }
        public long NewCards { get; set; }
        public long NewAvailableToday { get; set; }
        public long StudyToday { get; set; }

        public static Deck FromDto(DeckDto dto)
        {
            var deck = new Deck { Id = dto.Id, Name = dto.Name, Description = dto.Description ?? "", CreatedAt = dto.CreatedAt ?? DateTimeOffset.Now };
            deck.ApplyStats(dto.Stats);
            return deck;
        }

        public void ApplyStats(DeckStatsDto? stats)
        {
            TotalCards = stats?.TotalCards ?? 0;
            DueToday = stats?.DueToday ?? 0;
            NewCards = stats?.NewCards ?? 0;
            NewAvailableToday = stats?.NewAvailableToday ?? 0;
            StudyToday = stats?.StudyToday ?? 0;
        }
    }
}
