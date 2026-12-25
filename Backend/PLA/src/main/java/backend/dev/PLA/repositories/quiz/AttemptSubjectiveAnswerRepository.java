package backend.dev.PLA.repositories.quiz;

import backend.dev.PLA.entities.quiz.AttemptAnswerId;
import backend.dev.PLA.entities.quiz.AttemptSubjectiveAnswer;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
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
}
