package backend.dev.PLA.repositories.flashcard;

/** Một dòng thống kê theo deck (projection cho native query {@code countStatsByUser}). */
public interface DeckStatsRowView extends DeckStatsView {
    Long getDeckId();
}
