package backend.dev.PLA.controller;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import backend.dev.PLA.entities.user.User;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.security.CustomUserDetail;
import java.sql.Date;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

/**
 * Integration test cho giới hạn thẻ mới mỗi ngày: GET /flashcards/new, ghi / xoá first_review khi review / reset và
 * stats newAvailableToday / studyToday của GET /decks. Giới hạn đặt nhỏ để dễ kiểm tra: mỗi deck 2 thẻ mới / ngày,
 * tổng 3 thẻ mới mỗi lần gọi.
 */
@SpringBootTest(properties = {"app.flashcard.new-cards-per-day=2", "app.flashcard.max-new-per-session=3"})
@AutoConfigureMockMvc
@Testcontainers
class FlashCardNewCardsIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    Clock clock;

    final JsonMapper objectMapper = new JsonMapper();

    // "Hôm nay" theo Clock nghiệp vụ của ứng dụng, không theo múi giờ máy chạy test
    LocalDate today;

    long userA;
    long userB;

    @BeforeEach
    void resetData() {
        today = LocalDate.now(clock);
        jdbc.execute("TRUNCATE users, topic_groups, flashcard RESTART IDENTITY CASCADE");
        userA = insertUser("userA");
        userB = insertUser("userB");
    }

    // ===================== GET /flashcards/new =====================

    @Nested
    class NewCards {
        @Test
        void oneDeck_perDeckLimit_oldestAddedFirst_noReviewedCards() throws Exception {
            long deck = insertDeck(userA, "deck", "2026-01-01T00:00:00Z");
            long c1 = insertCard(userA, "c1");
            long c2 = insertCard(userA, "c2");
            long c3 = insertCard(userA, "c3");
            insertNewDetail(deck, c3, "2026-01-03T00:00:00Z");
            insertNewDetail(deck, c1, "2026-01-01T00:00:00Z");
            insertNewDetail(deck, c2, "2026-01-02T00:00:00Z");
            // Thẻ đã ôn không phải thẻ mới
            insertReviewedDetail(deck, insertCard(userA, "reviewed"), today);

            mockMvc.perform(get("/api/v1/flashcards/new")
                            .param("deckId", String.valueOf(deck))
                            .with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(1000))
                    .andExpect(jsonPath("$.data", hasSize(2)))
                    .andExpect(jsonPath("$.data[*].flashCardId").value(contains((int) c1, (int) c2)))
                    .andExpect(jsonPath("$.data[0].deckId").value(deck))
                    .andExpect(jsonPath("$.data[0].fsrsState").value("NEW"));
        }

        @Test
        void allDecks_sessionLimit_newestDeckFirst_onlyMyDecks() throws Exception {
            long oldDeck = insertDeck(userA, "old", "2026-01-01T00:00:00Z");
            long newDeck = insertDeck(userA, "new", "2026-02-01T00:00:00Z");
            long o1 = insertCard(userA, "o1");
            long o2 = insertCard(userA, "o2");
            long n1 = insertCard(userA, "n1");
            long n2 = insertCard(userA, "n2");
            long n3 = insertCard(userA, "n3");
            insertNewDetail(oldDeck, o1, "2026-01-01T00:00:00Z");
            insertNewDetail(oldDeck, o2, "2026-01-02T00:00:00Z");
            insertNewDetail(newDeck, n1, "2026-02-01T00:00:00Z");
            insertNewDetail(newDeck, n2, "2026-02-02T00:00:00Z");
            insertNewDetail(newDeck, n3, "2026-02-03T00:00:00Z");
            long deckB = insertDeck(userB, "deck", "2026-03-01T00:00:00Z");
            insertNewDetail(deckB, insertCard(userB, "other"), "2026-03-01T00:00:00Z");

            // Deck mới: 2 thẻ (giới hạn deck), deck cũ: chỉ còn 1 thẻ vì tổng tối đa 3
            mockMvc.perform(get("/api/v1/flashcards/new").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(3)))
                    .andExpect(jsonPath("$.data[*].flashCardId").value(contains((int) n1, (int) n2, (int) o1)));
        }

        @Test
        void dailyLimitReached_returnsEmpty() throws Exception {
            long deck = insertDeck(userA, "deck", "2026-01-01T00:00:00Z");
            insertNewDetail(deck, insertCard(userA, "n1"), "2026-01-01T00:00:00Z");
            insertNewDetail(deck, insertCard(userA, "n2"), "2026-01-01T00:00:00Z");
            // 2 thẻ đã học lần đầu hôm nay = đủ giới hạn 2 thẻ mới / ngày
            insertIntroducedToday(deck, insertCard(userA, "t1"));
            insertIntroducedToday(deck, insertCard(userA, "t2"));

            mockMvc.perform(get("/api/v1/flashcards/new")
                            .param("deckId", String.valueOf(deck))
                            .with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(0)));
            mockMvc.perform(get("/api/v1/flashcards/new").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(0)));
        }

        @Test
        void noDeck_returnsEmpty() throws Exception {
            mockMvc.perform(get("/api/v1/flashcards/new").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(0)));
        }

        @Test
        void deckOfAnotherUser_orMissing_returns1046() throws Exception {
            long deckB = insertDeck(userB, "deck", "2026-01-01T00:00:00Z");
            insertNewDetail(deckB, insertCard(userB, "b"), "2026-01-01T00:00:00Z");

            mockMvc.perform(get("/api/v1/flashcards/new")
                            .param("deckId", String.valueOf(deckB))
                            .with(as(userA)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.DECK_NOT_FOUND.getCode()));
            mockMvc.perform(get("/api/v1/flashcards/new")
                            .param("deckId", "9999")
                            .with(as(userA)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.DECK_NOT_FOUND.getCode()));
        }

        @Test
        void unauthenticated_returns401() throws Exception {
            mockMvc.perform(get("/api/v1/flashcards/new")).andExpect(status().isUnauthorized());
        }
    }

    // ===================== first_review =====================

    @Nested
    class FirstReview {
        @Test
        void reviewNewCard_setsFirstReview_andCountsTowardDailyLimit() throws Exception {
            long deck = insertDeck(userA, "deck", "2026-01-01T00:00:00Z");
            long c1 = insertCard(userA, "c1");
            long c2 = insertCard(userA, "c2");
            long c3 = insertCard(userA, "c3");
            insertNewDetail(deck, c1, "2026-01-01T00:00:00Z");
            insertNewDetail(deck, c2, "2026-01-02T00:00:00Z");
            insertNewDetail(deck, c3, "2026-01-03T00:00:00Z");

            review(deck, c1, 3);
            assertEquals(today, firstReview(deck, c1));

            // c1 đã học hôm nay: chỉ còn 1 suất thẻ mới
            mockMvc.perform(get("/api/v1/flashcards/new")
                            .param("deckId", String.valueOf(deck))
                            .with(as(userA)))
                    .andExpect(jsonPath("$.data[*].flashCardId").value(contains((int) c2)));

            // Review lại thẻ đã qua NEW không đổi first_review
            jdbc.update(
                    "UPDATE flashcard_detail SET first_review = ? WHERE deck_id = ? AND flashcard_id = ?",
                    Date.valueOf(today.minusDays(3)),
                    deck,
                    c1);
            review(deck, c1, 3);
            assertEquals(today.minusDays(3), firstReview(deck, c1));
        }

        @Test
        void reset_clearsFirstReview() throws Exception {
            long deck = insertDeck(userA, "deck", "2026-01-01T00:00:00Z");
            long card = insertCard(userA, "apple");
            insertNewDetail(deck, card, "2026-01-01T00:00:00Z");
            review(deck, card, 3);

            mockMvc.perform(post("/api/v1/decks/{deckId}/flashcards/{id}/reset", deck, card)
                            .with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.fsrsState").value("NEW"));
            assertNull(firstReview(deck, card));
        }
    }

    // ===================== GET /decks stats =====================

    @Nested
    class DeckStats {
        @Test
        void emptyDeck_zeroStats_andNewAvailableCountsDailyLimit() throws Exception {
            long full = insertDeck(userA, "full", "2026-01-01T00:00:00Z");
            insertDeck(userA, "empty", "2026-02-01T00:00:00Z");
            insertNewDetail(full, insertCard(userA, "n1"), "2026-01-01T00:00:00Z");
            insertNewDetail(full, insertCard(userA, "n2"), "2026-01-01T00:00:00Z");
            insertNewDetail(full, insertCard(userA, "n3"), "2026-01-01T00:00:00Z");
            insertReviewedDetail(full, insertCard(userA, "due"), today.minusDays(1));
            insertReviewedDetail(full, insertCard(userA, "future"), today.plusDays(4));
            insertIntroducedToday(full, insertCard(userA, "t1"));

            mockMvc.perform(get("/api/v1/decks").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data", hasSize(2)))
                    // Deck tạo sau đứng trước: deck rỗng có stats toàn 0
                    .andExpect(jsonPath("$.data[0].name").value("empty"))
                    .andExpect(jsonPath("$.data[0].stats.totalCards").value(0))
                    .andExpect(jsonPath("$.data[0].stats.dueToday").value(0))
                    .andExpect(jsonPath("$.data[0].stats.newCards").value(0))
                    .andExpect(jsonPath("$.data[0].stats.newIntroducedToday").value(0))
                    .andExpect(jsonPath("$.data[0].stats.newAvailableToday").value(0))
                    .andExpect(jsonPath("$.data[0].stats.studyToday").value(0))
                    .andExpect(jsonPath("$.data[1].name").value("full"))
                    .andExpect(jsonPath("$.data[1].stats.totalCards").value(6))
                    .andExpect(jsonPath("$.data[1].stats.dueToday").value(1))
                    .andExpect(jsonPath("$.data[1].stats.newCards").value(3))
                    .andExpect(jsonPath("$.data[1].stats.newIntroducedToday").value(1))
                    // min(3 thẻ mới, 2 - 1 đã học hôm nay) = 1; studyToday = 1 đến hạn + 1 mới
                    .andExpect(jsonPath("$.data[1].stats.newAvailableToday").value(1))
                    .andExpect(jsonPath("$.data[1].stats.studyToday").value(2));
        }
    }

    // ===================== helpers =====================

    void review(long deckId, long cardId, int rating) throws Exception {
        mockMvc.perform(post("/api/v1/flashcards/review")
                        .with(as(userA))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("deckId", deckId, "flashCardId", cardId, "rating", rating))))
                .andExpect(status().isOk());
    }

    LocalDate firstReview(long deckId, long cardId) {
        Date value = jdbc.queryForObject(
                "SELECT first_review FROM flashcard_detail WHERE deck_id = ? AND flashcard_id = ?",
                Date.class,
                deckId,
                cardId);
        return value == null ? null : value.toLocalDate();
    }

    RequestPostProcessor as(long userId) {
        return user(new CustomUserDetail(User.builder()
                .id(userId)
                .username("user" + userId)
                .password("x")
                .build()));
    }

    long insertUser(String username) {
        return jdbc.queryForObject(
                "INSERT INTO users (username, password) VALUES (?, 'x') RETURNING id", Long.class, username);
    }

    long insertDeck(long userId, String name, String createdAt) {
        return jdbc.queryForObject(
                "INSERT INTO flashcard_decks (user_id, name, created_at) VALUES (?, ?, ?::timestamptz) RETURNING id",
                Long.class,
                userId,
                name,
                createdAt);
    }

    long insertCard(long createdBy, String front) {
        return jdbc.queryForObject(
                "INSERT INTO flashcard (created_by, front_content, back_content) VALUES (?, ?, ?) RETURNING id",
                Long.class,
                createdBy,
                front,
                "back of " + front);
    }

    void insertNewDetail(long deckId, long cardId, String addedAt) {
        jdbc.update(
                "INSERT INTO flashcard_detail (deck_id, flashcard_id, added_at) VALUES (?, ?, ?::timestamptz)",
                deckId,
                cardId,
                addedAt);
    }

    void insertReviewedDetail(long deckId, long cardId, LocalDate nextReview) {
        jdbc.update(
                "INSERT INTO flashcard_detail (deck_id, flashcard_id, stability, difficulty, fsrs_state, last_review, "
                        + "next_review, first_review) VALUES (?, ?, 5.0, 5.0, 'REVIEW', ?, ?, ?)",
                deckId,
                cardId,
                Date.valueOf(nextReview.minusDays(5)),
                Date.valueOf(nextReview),
                Date.valueOf(today.minusDays(30)));
    }

    // Thẻ mới đã học lần đầu hôm nay (đang LEARNING, hẹn ôn ngày mai)
    void insertIntroducedToday(long deckId, long cardId) {
        jdbc.update(
                "INSERT INTO flashcard_detail (deck_id, flashcard_id, stability, difficulty, fsrs_state, last_review, "
                        + "next_review, first_review) VALUES (?, ?, 1.0, 5.0, 'LEARNING', ?, ?, ?)",
                deckId,
                cardId,
                Date.valueOf(today),
                Date.valueOf(today.plusDays(1)),
                Date.valueOf(today));
    }
}
