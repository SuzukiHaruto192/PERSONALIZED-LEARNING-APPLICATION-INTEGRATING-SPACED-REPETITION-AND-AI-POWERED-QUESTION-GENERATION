package backend.dev.PLA.services.flashcard;

import backend.dev.PLA.configurations.FlashCardStudySettings;
import backend.dev.PLA.dto.request.flashcard.DeckFlashCardSearchRequest;
import backend.dev.PLA.dto.request.flashcard.NewDeckRequest;
import backend.dev.PLA.dto.response.PageResponse;
import backend.dev.PLA.dto.response.flashcard.DeckFlashCardResponse;
import backend.dev.PLA.dto.response.flashcard.DeckStatsResponse;
import backend.dev.PLA.dto.response.flashcard.FlashCardDeckDetailResponse;
import backend.dev.PLA.dto.response.flashcard.FlashCardDeckResponse;
import backend.dev.PLA.entities.flashcard.FlashCardDeck;
import backend.dev.PLA.entities.user.User;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.mapper.FlashCardDeckMapper;
import backend.dev.PLA.mapper.FlashCardMapper;
import backend.dev.PLA.repositories.flashcard.DeckStatsRowView;
import backend.dev.PLA.repositories.flashcard.DeckStatsView;
import backend.dev.PLA.repositories.flashcard.FlashCardDeckRepository;
import backend.dev.PLA.repositories.flashcard.FlashCardDetailRepository;
import backend.dev.PLA.repositories.flashcard.FlashCardRepository;
import backend.dev.PLA.repositories.user.UserRepository;
import backend.dev.PLA.security.CustomUserDetail;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class FlashCardDeckService {
    FlashCardDeckRepository flashCardDeckRepository;
    FlashCardRepository flashCardRepository;
    FlashCardDetailRepository flashCardDetailRepository;
    UserRepository userRepository;
    FlashCardDeckMapper flashCardDeckMapper;
    FlashCardMapper flashCardMapper;
    FlashCardStudySettings studySettings;
    Clock clock;

    /** Deck của tôi (tạo sau đứng trước) kèm thống kê thẻ và số thẻ của phiên học hôm nay. */
    @Transactional(readOnly = true)
    public List<FlashCardDeckResponse> getMyDecks(CustomUserDetail userDetail) {
        Long userId = userDetail.getId();
        Map<Long, DeckStatsRowView> statsByDeck = getStatsByDeck(userId);

        List<FlashCardDeckResponse> decks = flashCardDeckMapper.modelsToResponses(getOwnedDecks(userId));
        decks.forEach(deck -> deck.setStats(toStatsResponse(statsByDeck.get(deck.getId()))));
        return decks;
    }

    /** Mọi deck của user, tạo sau đứng trước. */
    public List<FlashCardDeck> getOwnedDecks(Long userId) {
        return flashCardDeckRepository.findAllByUser_IdOrderByCreatedAtDesc(userId);
    }

    /** Thống kê theo deck (deck chưa có thẻ không có trong map). */
    public Map<Long, DeckStatsRowView> getStatsByDeck(Long userId) {
        return flashCardDetailRepository.countStatsByUser(userId, LocalDate.now(clock)).stream()
                .collect(Collectors.toMap(DeckStatsRowView::getDeckId, Function.identity()));
    }

    /** Số thẻ mới còn được học hôm nay của một deck theo giới hạn mỗi ngày. */
    public long newAvailableToday(DeckStatsView stats) {
        if (stats == null) {
            return 0;
        }
        long remaining = Math.max(0, studySettings.getNewCardsPerDay() - nz(stats.getNewIntroducedToday()));
        return Math.min(nz(stats.getNewCards()), remaining);
    }

    private DeckStatsResponse toStatsResponse(DeckStatsView stats) {
        if (stats == null) {
            return DeckStatsResponse.builder().build();
        }
        long newAvailable = newAvailableToday(stats);
        return DeckStatsResponse.builder()
                .totalCards(nz(stats.getTotalCards()))
                .dueToday(nz(stats.getDueToday()))
                .newCards(nz(stats.getNewCards()))
                .learning(nz(stats.getLearning()))
                .review(nz(stats.getReview()))
                .relearning(nz(stats.getRelearning()))
                .newIntroducedToday(nz(stats.getNewIntroducedToday()))
                .newAvailableToday(newAvailable)
                .studyToday(nz(stats.getDueToday()) + newAvailable)
                .build();
    }

    private static long nz(Long value) {
        return value == null ? 0 : value;
    }

    @Transactional(rollbackFor = Exception.class)
    public FlashCardDeckResponse createDeck(CustomUserDetail userDetail, NewDeckRequest request) {
        Long userId = userDetail.getId();
        String name = request.getName().trim();

        if (flashCardDeckRepository.existsByUser_IdAndName(userId, name)) {
            throw new AppException(ErrorCode.DECK_EXISTED);
        }

        User user = userRepository.getReferenceById(userId);
        FlashCardDeck deck = FlashCardDeck.builder()
                .user(user)
                .name(name)
                .description(request.getDescription())
                .build();

        try {
            return flashCardDeckMapper.modelToResponse(flashCardDeckRepository.saveAndFlush(deck));
        } catch (DataIntegrityViolationException e) {
            throw new AppException(ErrorCode.DECK_EXISTED);
        }
    }

    /** Chi tiết deck kèm thống kê thẻ theo trạng thái FSRS. */
    @Transactional(readOnly = true)
    public FlashCardDeckDetailResponse getDeckDetail(CustomUserDetail userDetail, Long deckId) {
        FlashCardDeck deck = getOwnedDeck(userDetail.getId(), deckId);
        DeckStatsView stats = flashCardDetailRepository.countStatsByDeck(deck.getId(), LocalDate.now(clock));
        return FlashCardDeckDetailResponse.builder()
                .id(deck.getId())
                .name(deck.getName())
                .description(deck.getDescription())
                .createdAt(deck.getCreatedAt())
                .stats(toStatsResponse(stats))
                .build();
    }

    /** Đổi tên / mô tả deck. Trùng tên với deck khác của tôi → DECK_EXISTED; giữ tên cũ thì cho qua. */
    @Transactional(rollbackFor = Exception.class)
    public FlashCardDeckResponse updateDeck(CustomUserDetail userDetail, Long deckId, NewDeckRequest request) {
        Long userId = userDetail.getId();
        FlashCardDeck deck = getOwnedDeck(userId, deckId);
        String name = request.getName().trim();

        if (flashCardDeckRepository.existsByUser_IdAndNameAndIdNot(userId, name, deckId)) {
            throw new AppException(ErrorCode.DECK_EXISTED);
        }
        deck.setName(name);
        deck.setDescription(request.getDescription());

        try {
            return flashCardDeckMapper.modelToResponse(flashCardDeckRepository.saveAndFlush(deck));
        } catch (DataIntegrityViolationException e) {
            // 2 request đổi tên cùng lúc: UNIQUE (user_id, name) chặn ở DB
            throw new AppException(ErrorCode.DECK_EXISTED);
        }
    }

    /** Xoá deck (flashcard_detail tự xoá theo CASCADE), sau đó dọn các thẻ không còn nằm trong deck nào. */
    @Transactional(rollbackFor = Exception.class)
    public void deleteDeck(CustomUserDetail userDetail, Long deckId) {
        FlashCardDeck deck = getOwnedDeck(userDetail.getId(), deckId);
        List<Long> flashCardIds = flashCardDetailRepository.findFlashCardIdsByDeckId(deck.getId());

        flashCardDeckRepository.deleteByIdDirectly(deck.getId());
        if (!flashCardIds.isEmpty()) {
            flashCardRepository.deleteOrphansIn(flashCardIds);
        }
    }

    /** Thẻ trong deck kèm lịch ôn, phân trang, thẻ thêm vào trước đứng trước. */
    @Transactional(readOnly = true)
    public PageResponse<DeckFlashCardResponse> getDeckFlashCards(
            CustomUserDetail userDetail, Long deckId, DeckFlashCardSearchRequest request) {
        FlashCardDeck deck = getOwnedDeck(userDetail.getId(), deckId);
        LocalDate today = LocalDate.now(clock);
        return PageResponse.of(
                flashCardDetailRepository.findPageByDeckId(
                        deck.getId(), PageRequest.of(request.getPage(), request.getSize())),
                detail -> flashCardMapper.detailToResponse(detail, today));
    }

    // Deck của người khác trả về not found để không lộ id deck đang tồn tại
    public FlashCardDeck getOwnedDeck(Long userId, Long deckId) {
        return flashCardDeckRepository
                .findByIdAndUser_Id(deckId, userId)
                .orElseThrow(() -> new AppException(ErrorCode.DECK_NOT_FOUND));
    }
}
