package backend.dev.PLA.entities.schedule;

import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.domain.Persistable;

/**
 * Một ngày học cụ thể của công việc và trạng thái hoàn thành (bảng study_task_days), PK (task_id, study_date).
 * Cài Persistable để saveAll() gọi persist thẳng: khoá ghép luôn có sẵn nên mặc định Spring Data sẽ merge, tức SELECT
 * từng dòng trước khi INSERT.
 */
@Entity
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table(name = "study_task_days")
public class StudyTaskDay implements Persistable<StudyTaskDayId> {
    @EmbeddedId
    @Builder.Default
    private StudyTaskDayId id = new StudyTaskDayId();

    @ManyToOne(fetch = FetchType.LAZY)
    @MapsId("taskId")
    @JoinColumn(name = "task_id")
    private StudyTask task;

    @Column(name = "is_completed", nullable = false)
    @Builder.Default
    private boolean isCompleted = false;

    // true khi vừa tạo bằng builder; đọc từ DB hoặc đã lưu thì chuyển false để lần save sau là UPDATE
    @Transient
    @Builder.Default
    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private boolean isNew = true;

    @Override
    public boolean isNew() {
        return isNew;
    }

    @PostLoad
    @PostPersist
    void markNotNew() {
        this.isNew = false;
    }
}
