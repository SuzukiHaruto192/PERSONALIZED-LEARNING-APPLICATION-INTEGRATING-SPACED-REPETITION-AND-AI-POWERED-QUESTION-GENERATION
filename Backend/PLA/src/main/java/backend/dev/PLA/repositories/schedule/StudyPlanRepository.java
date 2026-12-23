package backend.dev.PLA.repositories.schedule;

import backend.dev.PLA.entities.schedule.StudyPlan;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface StudyPlanRepository extends JpaRepository<StudyPlan, Long> {
    Optional<StudyPlan> findByIdAndUser_Id(Long id, Long userId);

    // id DESC để thứ tự ổn định khi trùng created_at
    List<StudyPlan> findAllByUser_IdOrderByCreatedAtDescIdDesc(Long userId);

    // study_tasks và study_task_days tự xoá theo (ON DELETE CASCADE). Trả 0 nếu không có hoặc của người khác
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM StudyPlan p WHERE p.id = :planId AND p.user.id = :userId")
    int deleteOwned(@Param("userId") Long userId, @Param("planId") Long planId);
}
