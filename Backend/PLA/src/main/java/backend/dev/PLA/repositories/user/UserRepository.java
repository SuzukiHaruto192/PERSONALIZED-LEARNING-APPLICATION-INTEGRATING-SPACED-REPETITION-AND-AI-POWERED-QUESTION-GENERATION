package backend.dev.PLA.repositories.user;

import backend.dev.PLA.entities.user.User;
import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    User findByUsername(String username);

    Long findIdByUsername(String username);

    boolean existsByUsername(String username);

    boolean existsByEmail(String email);

    boolean existsByPhoneNumber(String phoneNumber);

    // Dùng khi cập nhật: trùng với tài khoản khác, bỏ qua chính user đang sửa
    boolean existsByEmailAndIdNot(String email, Long id);

    boolean existsByPhoneNumberAndIdNot(String phoneNumber, Long id);

    // current_score = trung bình (thang 10) của `limit` bài nộp gần nhất; chưa có bài nào thì về NULL
    @Modifying
    @Query(nativeQuery = true, value = """
            UPDATE users
            SET current_score = (
                SELECT ROUND(AVG(recent.score), 2)
                FROM (
                    SELECT a.correct_count * 10.0 / a.total_questions AS score
                    FROM quiz_attempts a
                    WHERE a.user_id = :userId
                      AND a.submitted_at IS NOT NULL
                      AND a.correct_count IS NOT NULL
                      AND a.total_questions > 0
                    ORDER BY a.submitted_at DESC, a.id DESC
                    LIMIT :limit
                ) recent
            )
            WHERE id = :userId
            """)
    int refreshCurrentScore(@Param("userId") Long userId, @Param("limit") int limit);

    // Ngày đã có thì bỏ qua
    @Modifying
    @Query(nativeQuery = true, value = """
            INSERT INTO user_study_days (user_id, study_date) VALUES (:userId, :date)
            ON CONFLICT DO NOTHING
            """)
    int recordStudyDay(@Param("userId") Long userId, @Param("date") LocalDate date);

    // Ngày nộp bài / ôn thẻ, gộp với ngày có việc đã hoàn thành trong lịch học (không tính ngày chưa tới)
    @Query(nativeQuery = true, value = """
            SELECT COUNT(*) FROM (
                SELECT s.study_date FROM user_study_days s WHERE s.user_id = :userId
                UNION
                SELECT d.study_date
                FROM study_task_days d
                JOIN study_tasks t ON t.id = d.task_id
                JOIN study_plans p ON p.id = t.plan_id
                WHERE p.user_id = :userId AND d.is_completed AND d.study_date <= :today
            ) days
            """)
    long countStudyDays(@Param("userId") Long userId, @Param("today") LocalDate today);
}
