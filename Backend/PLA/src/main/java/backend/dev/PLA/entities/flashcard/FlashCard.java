package backend.dev.PLA.entities.flashcard;

import backend.dev.PLA.entities.quiz.Passage;
import backend.dev.PLA.entities.user.User;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.List;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "flashcard")
public class FlashCard {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by")
    private User createdBy;

    @Column(name = "front_content", length = 255, nullable = false)
    private String frontContent;

    @Column(name = "back_content", length = 255, nullable = false)
    private String backContent;

    @Column(name = "example", columnDefinition = "TEXT")
    private String example;

    // Phiên âm IPA, vd /ˈæp.əl/ (không bắt buộc)
    @Column(name = "phonetic", length = 100)
    private String phonetic;

    // Nghĩa tiếng Việt của câu ví dụ (không bắt buộc)
    @Column(name = "example_meaning", columnDefinition = "TEXT")
    private String exampleMeaning;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_passage_id")
    private Passage sourcePassage;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @OneToMany(mappedBy = "flashCard", cascade = CascadeType.ALL, fetch = FetchType.LAZY, orphanRemoval = true)
    private List<FlashCardDetail> flashCardDetails;
}
