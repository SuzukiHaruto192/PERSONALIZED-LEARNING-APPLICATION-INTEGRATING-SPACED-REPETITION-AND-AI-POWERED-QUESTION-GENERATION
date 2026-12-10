using Frontend.DTO.Quiz;

namespace Frontend.DTO.Flashcard
{
    // Các API flashcard và bộ thẻ
    static class FlashcardApi
    {
        public const int MaxPageSize = 100;

        public static Task<APIResponse<List<DeckDto>>> GetDecksAsync()
            => APIClient.GetAsync<List<DeckDto>>("/api/v1/decks");

        public static Task<APIResponse<DeckDetailDto>> GetDeckAsync(long deckId)
            => APIClient.GetAsync<DeckDetailDto>($"/api/v1/decks/{deckId}");

        public static Task<APIResponse<DeckDto>> CreateDeckAsync(DeckRequest request)
            => APIClient.PostAsync<DeckDto>("/api/v1/decks", request);

        public static Task<APIResponse<DeckDto>> UpdateDeckAsync(long deckId, DeckRequest request)
            => APIClient.PutAsync<DeckDto>($"/api/v1/decks/{deckId}", request);

        public static Task<APIResponse<object>> DeleteDeckAsync(long deckId)
            => APIClient.DeleteAsync($"/api/v1/decks/{deckId}");

        // Thẻ trong bộ, thẻ thêm vào trước đứng trước
        public static Task<APIResponse<PageDto<DeckFlashcardDto>>> GetDeckCardsAsync(long deckId, int page, int size = MaxPageSize)
            => APIClient.GetAsync<PageDto<DeckFlashcardDto>>($"/api/v1/decks/{deckId}/flashcards?page={page}&size={size}");

        public static Task<APIResponse<DeckFlashcardDto>> CreateCardAsync(FlashcardRequest request)
            => APIClient.PostAsync<DeckFlashcardDto>("/api/v1/flashcards", request);

        // Tạo thẻ từ từ được bôi đen trong đoạn văn / lời thoại của đề
        public static Task<APIResponse<DeckFlashcardDto>> CreateCardFromPassageAsync(long passageId, FlashcardRequest request)
            => APIClient.PostAsync<DeckFlashcardDto>($"/api/v1/passages/{passageId}/flashcards", request);

        // Sửa nội dung, không đổi lịch ôn. Id trả về có thể khác id cũ (thẻ dùng chung được tách bản sao)
        public static Task<APIResponse<FlashcardDto>> UpdateCardAsync(long flashCardId, FlashcardRequest request)
            => APIClient.PutAsync<FlashcardDto>($"/api/v1/flashcards/{flashCardId}", request);

        // Gỡ thẻ khỏi một bộ (mất lịch ôn của thẻ trong bộ này)
        public static Task<APIResponse<object>> RemoveCardFromDeckAsync(long deckId, long flashCardId)
            => APIClient.DeleteAsync($"/api/v1/decks/{deckId}/flashcards/{flashCardId}");

        // Phiên học hôm nay của một bộ, hoặc của mọi bộ khi deckId = null
        public static Task<APIResponse<StudySessionDto>> GetStudySessionAsync(long? deckId)
            => APIClient.GetAsync<StudySessionDto>(deckId == null ? "/api/v1/flashcards/study" : $"/api/v1/decks/{deckId}/study");

        public static Task<APIResponse<DeckFlashcardDto>> ReviewAsync(ReviewRequest request)
            => APIClient.PostAsync<DeckFlashcardDto>("/api/v1/flashcards/review", request);
    }
}
