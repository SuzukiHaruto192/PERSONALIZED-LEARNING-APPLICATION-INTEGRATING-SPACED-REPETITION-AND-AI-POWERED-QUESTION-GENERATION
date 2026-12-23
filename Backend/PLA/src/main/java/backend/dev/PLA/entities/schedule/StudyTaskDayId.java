package backend.dev.PLA.entities.schedule;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import java.time.LocalDate;
import lombok.*;

@Embeddable
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
public class StudyTaskDayId implements Serializable {

    @Column(name = "task_id")
    private Long taskId;

    @Column(name = "study_date")
    private LocalDate studyDate;
}
