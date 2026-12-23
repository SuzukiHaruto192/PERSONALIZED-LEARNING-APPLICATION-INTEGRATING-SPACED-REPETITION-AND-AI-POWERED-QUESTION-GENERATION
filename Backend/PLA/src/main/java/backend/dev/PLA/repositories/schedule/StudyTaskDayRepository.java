package backend.dev.PLA.repositories.schedule;

import backend.dev.PLA.entities.schedule.StudyTaskDay;
import backend.dev.PLA.entities.schedule.StudyTaskDayId;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface StudyTaskDayRepository extends JpaRepository<StudyTaskDay, StudyTaskDayId> {
    // Ngày học của công việc thuộc kế hoạch của chính user; của người khác thì trả rỗng
    @Query("SELECT d FROM StudyTaskDay d WHERE d.id.taskId = :taskId AND d.id.studyDate = :studyDate"
            + " AND d.task.plan.user.id = :userId")
    Optional<StudyTaskDay> findOwned(
            @Param("userId") Long userId, @Param("taskId") Long taskId, @Param("studyDate") LocalDate studyDate);

    // Kế hoạch còn ngày học nào sau date không (kiểm tra khi rút ngắn end_date)
    @Query("SELECT COUNT(d) > 0 FROM StudyTaskDay d WHERE d.task.plan.id = :planId AND d.id.studyDate > :date")
    boolean existsAfter(@Param("planId") Long planId, @Param("date") LocalDate date);

    // Trả về số dòng đã xoá: 0 nghĩa là công việc không thuộc kế hoạch hoặc không học ngày đó.
    // Không kiểm tra chủ kế hoạch, caller phải kiểm tra trước.
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM StudyTaskDay d WHERE d.id.taskId = :taskId AND d.id.studyDate = :studyDate"
            + " AND d.id.taskId IN (SELECT t.id FROM StudyTask t WHERE t.plan.id = :planId)")
    int deleteDay(@Param("planId") Long planId, @Param("taskId") Long taskId, @Param("studyDate") LocalDate studyDate);

    // Lấy ngày học của nhiều công việc trong 1 query (tránh N+1 khi xem chi tiết kế hoạch)
    @Query("SELECT d FROM StudyTaskDay d WHERE d.id.taskId IN :taskIds ORDER BY d.id.taskId, d.id.studyDate")
    List<StudyTaskDay> findAllByTaskIds(@Param("taskIds") Collection<Long> taskIds);
}
