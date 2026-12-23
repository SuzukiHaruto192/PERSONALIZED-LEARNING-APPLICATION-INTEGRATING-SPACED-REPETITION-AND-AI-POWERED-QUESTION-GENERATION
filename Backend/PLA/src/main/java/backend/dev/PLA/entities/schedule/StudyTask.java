package backend.dev.PLA.entities.schedule;

import jakarta.persistence.*;
import lombok.*;

/** Một công việc trong kế hoạch học (bảng study_tasks): học bao nhiêu phút, vào các thứ nào trong tuần. */
@Entity
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "study_tasks")
public class StudyTask {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id")
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "plan_id", nullable = false)
    private StudyPlan plan;

    @Column(name = "title", length = 100, nullable = false)
    private String title;

    // 5 - 600 phút (CHECK trong DB)
    @Column(name = "duration_minutes", nullable = false)
    private Short durationMinutes;

    // Các thứ lặp lại, phân tách bằng dấu phẩy: '1,3,5' = T2, T4, T6; 7 = CN (khớp DayOfWeek.getValue())
    @Column(name = "days_of_week", length = 13, nullable = false)
    private String daysOfWeek;

    // Không map study_task_days ở đây vì mỗi ngày học sinh 1 dòng, số dòng tăng theo thời gian;
    // truy vấn qua repository theo khoảng ngày
}
