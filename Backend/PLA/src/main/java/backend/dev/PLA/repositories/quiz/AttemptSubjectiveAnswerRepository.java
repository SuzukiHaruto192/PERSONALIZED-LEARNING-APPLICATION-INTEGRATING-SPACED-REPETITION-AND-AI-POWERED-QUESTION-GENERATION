package backend.dev.PLA.repositories.quiz;

import backend.dev.PLA.dto.ai.EssayGrade;
import backend.dev.PLA.entities.quiz.AttemptAnswerId;
import backend.dev.PLA.entities.quiz.AttemptSubjectiveAnswer;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface AttemptSubjectiveAnswerRepository extends JpaRepository<AttemptSubjectiveAnswer, AttemptAnswerId> {

    // Bài viết của nhiều lượt làm trong một query, sắp theo position câu hỏi
    @Query("""
            SELECT a FROM AttemptSubjectiveAnswer a
            JOIN a.question q
            WHERE a.attempt.id IN :attemptIds
            ORDER BY q.position
            """)
    List<AttemptSubjectiveAnswer> findByAttemptIds(@Param("attemptIds") Collection<Long> attemptIds);

    // Chỉ band và trạng thái, cho danh sách lượt làm
    @Query("""
            SELECT new backend.dev.PLA.dto.ai.EssayGrade(a.id.attemptId, a.score, a.gradingStatus)
            FROM AttemptSubjectiveAnswer a
            WHERE a.id.attemptId IN :attemptIds
            """)
    List<EssayGrade> findGradesByAttemptIds(@Param("attemptIds") Collection<Long> attemptIds);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE AttemptSubjectiveAnswer a SET a.gradingStatus = backend.dev.PLA.enums.GradingStatus.FAILED
            WHERE a.id.attemptId = :attemptId AND a.id.questionId = :questionId
              AND a.gradingStatus = backend.dev.PLA.enums.GradingStatus.PENDING
            """)
    int markFailedIfPending(@Param("attemptId") Long attemptId, @Param("questionId") Long questionId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE AttemptSubjectiveAnswer a SET a.gradingStatus = backend.dev.PLA.enums.GradingStatus.FAILED
            WHERE a.gradingStatus = backend.dev.PLA.enums.GradingStatus.PENDING AND a.gradingRequestedAt < :cutoff
            """)
    int markStalePendingFailed(@Param("cutoff") Instant cutoff);
}
