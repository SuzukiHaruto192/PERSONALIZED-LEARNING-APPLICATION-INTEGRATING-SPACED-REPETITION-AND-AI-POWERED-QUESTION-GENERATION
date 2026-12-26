package backend.dev.PLA.dto.response.user;

import lombok.AccessLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.FieldDefaults;

/** Số liệu học tập của user hiện tại trên màn hình chính. */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE)
public class StudyStatsResponse {
    // Số ngày khác nhau có nộp bài, ôn flashcard hoặc hoàn thành việc trong lịch học
    long studyDays;
    // Số lượt đã nộp của các đề do AI tạo cho user
    long aiSessions;
}
