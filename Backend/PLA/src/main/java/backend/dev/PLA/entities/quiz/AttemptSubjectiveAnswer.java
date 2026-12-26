package backend.dev.PLA.entities.quiz;

import backend.dev.PLA.enums.GradingStatus;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.*;
import org.hibernate.annotations.ColumnTransformer;

/** Câu không có đáp án cố định (Writing, sau này Speaking), chấm theo band kèm nhận xét. */
@Entity
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "attempt_subjective_answers")
public class AttemptSubjectiveAnswer {
    @EmbeddedId
    @Builder.Default
    private AttemptAnswerId id = new AttemptAnswerId();

    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("attemptId")
    @JoinColumn(name = "attempt_id")
    private QuizAttempt attempt;

    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("questionId")
    @JoinColumn(name = "question_id")
    private Question question;

    // Writing: bài viết; Speaking: transcript. Database bắt buộc có answer_text hoặc audio_url.
    @Column(name = "answer_text", columnDefinition = "TEXT")
    private String answerText;

    // Chỉ dùng cho Speaking
    @Column(name = "audio_url", length = 500)
    private String audioUrl;

    // Band 0 - 9; NULL khi chưa chấm
    @Column(name = "score", precision = 3, scale = 1)
    private BigDecimal score;

    // JSON điểm từng tiêu chí + nhận xét; NULL khi chưa chấm
    @ColumnTransformer(write = "?::jsonb")
    @Column(name = "feedback", columnDefinition = "jsonb")
    private String feedback;

    @Enumerated(EnumType.STRING)
    @Column(name = "grading_status", length = 20, nullable = false)
    @Builder.Default
    private GradingStatus gradingStatus = GradingStatus.PENDING;

    // Lúc nộp bài hoặc lúc yêu cầu chấm lại
    @Column(name = "grading_requested_at", nullable = false)
    @Builder.Default
    private Instant gradingRequestedAt = Instant.now();

    @Column(name = "graded_at")
    private Instant gradedAt;
}
