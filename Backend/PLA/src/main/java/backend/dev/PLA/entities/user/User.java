package backend.dev.PLA.entities.user;

import backend.dev.PLA.entities.flashcard.FlashCardDeck;
import backend.dev.PLA.entities.quiz.QuizAttempt;
import backend.dev.PLA.enums.Role;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import lombok.*;

@Entity
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @Column(name = "username", length = 50, nullable = false, unique = true)
    private String username;

    @Column(name = "password", length = 255, nullable = false)
    private String password;

    @Column(name = "email", length = 255, unique = true)
    private String email;

    @Column(name = "phone_number", length = 15, unique = true)
    private String phoneNumber;

    // Trung bình các bài nộp gần nhất (thang 10), NULL = chưa làm bài nào. Chỉ StudyStatsService cập nhật bằng câu
    // UPDATE riêng; updatable = false để lưu hồ sơ không ghi đè điểm vừa tính bằng giá trị cũ
    @Column(name = "current_score", precision = 4, scale = 2, updatable = false)
    private BigDecimal currentScore;

    @Column(name = "target_score", precision = 4, scale = 2)
    private BigDecimal targetScore;

    // Hạn đạt mục tiêu, NULL = không đặt hạn
    @Column(name = "target_date")
    private LocalDate targetDate;

    // Ngày đặt / sửa mục tiêu gần nhất
    @Column(name = "target_set_at")
    private LocalDate targetSetAt;

    @Column(name = "avatar_url", length = 255)
    private String avatarUrl;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "role", length = 20, nullable = false)
    private Role role = Role.USER;

    @OneToMany(mappedBy = "user", fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true)
    private List<FlashCardDeck> flashCardDecks;

    @OneToMany(mappedBy = "user", fetch = FetchType.LAZY, cascade = CascadeType.ALL, orphanRemoval = true)
    private List<QuizAttempt> quizAttempts;
}
