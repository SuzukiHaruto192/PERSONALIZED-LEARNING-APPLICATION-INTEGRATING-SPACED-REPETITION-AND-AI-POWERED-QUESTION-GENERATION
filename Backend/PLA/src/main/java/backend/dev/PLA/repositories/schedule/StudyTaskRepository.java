package backend.dev.PLA.repositories.schedule;

import backend.dev.PLA.entities.schedule.StudyTask;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface StudyTaskRepository extends JpaRepository<StudyTask, Long> {
    List<StudyTask> findAllByPlan_IdOrderByIdAsc(Long planId);

    // Không kiểm tra chủ kế hoạch, caller phải kiểm tra trước
    Optional<StudyTask> findByIdAndPlan_Id(Long id, Long planId);

    // study_task_days tự xoá theo (ON DELETE CASCADE). Trả 0 nếu công việc không thuộc kế hoạch.
    // Không kiểm tra chủ kế hoạch, caller phải kiểm tra trước
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM StudyTask t WHERE t.id = :taskId AND t.plan.id = :planId")
    int deleteInPlan(@Param("planId") Long planId, @Param("taskId") Long taskId);

    // Xoá công việc khi không còn ngày học nào
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM StudyTask t WHERE t.id = :taskId"
            + " AND NOT EXISTS (SELECT 1 FROM StudyTaskDay d WHERE d.id.taskId = t.id)")
    int deleteIfNoDays(@Param("taskId") Long taskId);
}
