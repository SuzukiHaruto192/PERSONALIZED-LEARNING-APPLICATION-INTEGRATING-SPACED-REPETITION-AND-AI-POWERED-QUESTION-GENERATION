package backend.dev.PLA.repositories.quiz;

import backend.dev.PLA.entities.quiz.AttemptAnswerId;
import backend.dev.PLA.entities.quiz.AttemptObjectiveAnswer;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface AttemptObjectiveAnswerRepository extends JpaRepository<AttemptObjectiveAnswer, AttemptAnswerId> {

    // Câu trả lời của nhiều lượt làm trong một query, sắp theo position câu hỏi
    @Query("""
            SELECT a FROM AttemptObjectiveAnswer a
            JOIN a.question q
            WHERE a.attempt.id IN :attemptIds
            ORDER BY q.position
            """)
    List<AttemptObjectiveAnswer> findByAttemptIds(@Param("attemptIds") Collection<Long> attemptIds);
}
