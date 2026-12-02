package backend.dev.PLA.repositories.quiz;

import backend.dev.PLA.entities.quiz.Skill;
import java.util.List;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface SkillRepository extends JpaRepository<Skill, Short> {
    boolean existsByCode(String code);

    boolean existsByCodeAndIdNot(String code, Short id);

    @EntityGraph(attributePaths = {"topics", "topics.group"})
    List<Skill> findAllByOrderByIdAsc();
}
