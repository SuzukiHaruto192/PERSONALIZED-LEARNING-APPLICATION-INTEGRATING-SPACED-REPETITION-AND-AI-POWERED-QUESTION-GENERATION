package backend.dev.PLA.repositories.quiz;

import backend.dev.PLA.entities.quiz.QuizAttempt;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface QuizAttemptRepository extends JpaRepository<QuizAttempt, Long> {
    // Chỉ lượt đã nộp mới khoá đáp án đúng / chặn xoá quiz; lượt đang làm (submitted_at NULL) thì không
    boolean existsByQuizIdAndSubmittedAtIsNotNull(Long quizId);

    // Nạp sẵn quiz/skill để build response không bị N+1; dùng index idx_attempts_user (user_id, submitted_at DESC)
    @EntityGraph(attributePaths = {"quiz", "quiz.skill"})
    Page<QuizAttempt> findByUserIdAndSubmittedAtIsNotNull(Long userId, Pageable pageable);

    @EntityGraph(attributePaths = {"quiz", "quiz.skill"})
    List<QuizAttempt> findByQuizIdAndUserIdAndSubmittedAtIsNotNullOrderBySubmittedAtDescIdDesc(
            Long quizId, Long userId);

    @Query("SELECT a.quiz.id FROM QuizAttempt a WHERE a.id = :id AND a.user.id = :userId")
    Optional<Long> findQuizIdByIdAndUserId(@Param("id") Long id, @Param("userId") Long userId);

    // FOR UPDATE để 2 request nộp cùng một lượt không cùng chấm điểm và lưu 2 lần
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM QuizAttempt a WHERE a.id = :id")
    Optional<QuizAttempt> findByIdForUpdate(@Param("id") Long id);
}
