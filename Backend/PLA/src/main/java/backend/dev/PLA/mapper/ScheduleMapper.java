package backend.dev.PLA.mapper;

import backend.dev.PLA.dto.response.schedule.StudyTaskDayResponse;
import backend.dev.PLA.dto.response.schedule.StudyTaskResponse;
import backend.dev.PLA.dto.response.schedule.TaskPlanResponse;
import backend.dev.PLA.entities.schedule.StudyPlan;
import backend.dev.PLA.entities.schedule.StudyTask;
import backend.dev.PLA.entities.schedule.StudyTaskDay;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

public class ScheduleMapper {
    private ScheduleMapper() {}

    /** [5, 1, 3] -> "1,3,5" để lưu vào study_tasks.days_of_week. */
    public static String toDaysOfWeekColumn(Collection<Short> days) {
        return days.stream().sorted().map(String::valueOf).collect(Collectors.joining(","));
    }

    /** "1,3,5" -> [1, 3, 5]. */
    public static List<Short> fromDaysOfWeekColumn(String column) {
        return Arrays.stream(column.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(Short::valueOf)
                .sorted()
                .toList();
    }

    public static TaskPlanResponse toTaskPlanResponse(StudyPlan plan) {
        return TaskPlanResponse.builder()
                .id(plan.getId())
                .title(plan.getTitle())
                .description(plan.getDescription())
                .endDate(plan.getEndDate())
                .isActive(plan.isActive())
                .createdAt(plan.getCreatedAt())
                .build();
    }

    public static StudyTaskDayResponse toStudyTaskDayResponse(StudyTaskDay day) {
        return StudyTaskDayResponse.builder()
                .date(day.getId().getStudyDate())
                .isCompleted(day.isCompleted())
                .build();
    }

    /** days phải đã sắp theo ngày tăng dần. */
    public static StudyTaskResponse toStudyTaskResponse(StudyTask task, List<StudyTaskDay> days) {
        return StudyTaskResponse.builder()
                .id(task.getId())
                .planId(task.getPlan().getId())
                .title(task.getTitle())
                .durationMinutes(task.getDurationMinutes())
                .daysOfWeek(fromDaysOfWeekColumn(task.getDaysOfWeek()))
                .savedDates(days.stream()
                        .map(ScheduleMapper::toStudyTaskDayResponse)
                        .toList())
                .build();
    }
}
