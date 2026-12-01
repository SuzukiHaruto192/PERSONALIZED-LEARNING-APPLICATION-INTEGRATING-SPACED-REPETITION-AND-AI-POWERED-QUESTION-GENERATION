package backend.dev.PLA.repositories.quiz;

import backend.dev.PLA.entities.quiz.Quiz;
import backend.dev.PLA.enums.QuizStatus;
import java.time.Instant;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface QuizRepository extends JpaRepository<Quiz, Long>, JpaSpecificationExecutor<Quiz> {
    Quiz findByTitle(String title);

    boolean existsByCreatedByIdAndStatus(Long userId, QuizStatus status);

    // Nạp sẵn skill/topic/format để build response không bị N+1
    @EntityGraph(attributePaths = {"createdBy", "skill", "topic", "format"})
    Optional<Quiz> findWithRefsById(Long id);

    // FOR UPDATE (không phải FOR NO KEY UPDATE) xung đột với khoá KEY SHARE mà FK của quiz_attempts lấy khi insert,
    // nên không có attempt mới chen vào giữa lúc kiểm tra và lúc xoá
    @Query(value = "SELECT * FROM quizzes WHERE id = :id FOR UPDATE", nativeQuery = true)
    Optional<Quiz> findByIdForUpdate(@Param("id") Long id);

    // FOR SHARE xung đột với FOR UPDATE của các thao tác sửa quiz/câu hỏi/đáp án, nên đáp án đúng không bị đổi
    // giữa lúc chấm điểm và lúc lưu lượt làm. Nhiều lượt nộp cùng lúc không chặn nhau.
    @Query(value = "SELECT * FROM quizzes WHERE id = :id FOR SHARE", nativeQuery = true)
    Optional<Quiz> findByIdForShare(@Param("id") Long id);

    @Override
    @EntityGraph(attributePaths = {"createdBy", "skill", "topic", "format"})
    Page<Quiz> findAll(Specification<Quiz> spec, Pageable pageable);

    // Chỉ đổi khi vẫn GENERATING: không ghi đè quiz đã READY (worker lưu xong trước) hoặc đã FAILED
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Quiz q SET q.status = backend.dev.PLA.enums.QuizStatus.FAILED
            WHERE q.id = :id AND q.status = backend.dev.PLA.enums.QuizStatus.GENERATING
            """)
    int markFailedIfGenerating(@Param("id") Long id);

    // Quiz GENERATING quá lâu (app tắt / crash giữa chừng, task bị mất) → FAILED để user xoá được
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            UPDATE Quiz q SET q.status = backend.dev.PLA.enums.QuizStatus.FAILED
            WHERE q.status = backend.dev.PLA.enums.QuizStatus.GENERATING AND q.createdAt < :cutoff
            """)
    int markStaleGeneratingFailed(@Param("cutoff") Instant cutoff);
}
