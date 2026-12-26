package backend.dev.PLA.repositories.quiz;

import backend.dev.PLA.entities.quiz.QuizAttempt;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface QuizAttemptRepository extends JpaRepository<QuizAttempt, Long> {
    // Chỉ lượt đã nộp mới khoá đáp án đúng / chặn xoá quiz; lượt đang làm (submitted_at NULL) thì không
    boolean existsByQuizIdAndSubmittedAtIsNotNull(Long quizId);

    // Tất cả lượt đã nộp của user, phân trang. Nạp sẵn quiz/skill/topic tránh N+1
    @EntityGraph(attributePaths = {"quiz", "quiz.skill", "quiz.topic"})
    Page<QuizAttempt> findByUserIdAndSubmittedAtIsNotNull(Long userId, Pageable pageable);

    @EntityGraph(attributePaths = {"quiz", "quiz.skill", "quiz.topic"})
    List<QuizAttempt> findByUserIdAndSubmittedAtGreaterThanEqualOrderBySubmittedAtDescIdDesc(Long userId, Instant from);

    @EntityGraph(attributePaths = {"quiz", "quiz.skill", "quiz.topic"})
    List<QuizAttempt> findByQuizIdAndUserIdAndSubmittedAtIsNotNullOrderBySubmittedAtDescIdDesc(
            Long quizId, Long userId);

    // Một lượt của user (lượt của user khác coi như không tồn tại). Nạp sẵn quiz/skill/topic
    @EntityGraph(attributePaths = {"quiz", "quiz.skill", "quiz.topic"})
    Optional<QuizAttempt> findByIdAndUserId(Long id, Long userId);

    @Query("SELECT a.quiz.id FROM QuizAttempt a WHERE a.id = :id AND a.user.id = :userId")
    Optional<Long> findQuizIdByIdAndUserId(@Param("id") Long id, @Param("userId") Long userId);

    // FOR UPDATE để 2 request nộp cùng một lượt không cùng chấm điểm và lưu 2 lần
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM QuizAttempt a WHERE a.id = :id")
    Optional<QuizAttempt> findByIdForUpdate(@Param("id") Long id);

    // Tất cả lượt đang làm dở (chưa nộp) của user, mới bắt đầu trước. Nạp sẵn quiz/skill/topic tránh N+1
    @EntityGraph(attributePaths = {"quiz", "quiz.skill", "quiz.topic"})
    List<QuizAttempt> findByUserIdAndSubmittedAtIsNullOrderByStartedAtDescIdDesc(Long userId);

    // Lượt đang làm (chưa nộp) mới nhất của user với quiz; dùng để không tạo lượt mới khi đã có lượt dở dang
    Optional<QuizAttempt> findFirstByQuizIdAndUserIdAndSubmittedAtIsNullOrderByIdDesc(Long quizId, Long userId);

    // Lượt đã nộp của các đề do AI tạo cho user (đề hệ thống có created_by = NULL nên không tính)
    @Query("SELECT COUNT(a) FROM QuizAttempt a WHERE a.user.id = :userId AND a.submittedAt IS NOT NULL"
            + " AND a.quiz.createdBy.id = :userId")
    long countSubmittedOfOwnQuizzes(@Param("userId") Long userId);

    // Xoá lượt bỏ dở: chưa nộp và bắt đầu trước mốc cutoff. attempt_objective_answers tự xoá theo ON DELETE CASCADE.
    @Modifying
    @Query("DELETE FROM QuizAttempt a WHERE a.submittedAt IS NULL AND a.startedAt < :cutoff")
    int deleteAbandonedBefore(@Param("cutoff") Instant cutoff);
}
