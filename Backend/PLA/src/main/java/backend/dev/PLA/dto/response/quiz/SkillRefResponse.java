package backend.dev.PLA.dto.response.quiz;

import lombok.*;
import lombok.experimental.FieldDefaults;

/**
 * Tham chiếu skill kèm code. code (LISTENING / READING / GRAMMAR...) cố định, dùng để client lọc theo kỹ năng; name
 * admin sửa được nên chỉ để hiển thị.
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
@FieldDefaults(level = AccessLevel.PRIVATE)
public class SkillRefResponse {
    Long id;
    String code;
    String name;
}
