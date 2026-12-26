package backend.dev.PLA.services.schedule;

import backend.dev.PLA.dto.request.schedule.StudyTaskRequest;
import backend.dev.PLA.dto.request.schedule.TaskPlanRequest;
import backend.dev.PLA.dto.response.schedule.StudyPlanDetailResponse;
import backend.dev.PLA.dto.response.schedule.StudyTaskDayResponse;
import backend.dev.PLA.dto.response.schedule.StudyTaskResponse;
import backend.dev.PLA.dto.response.schedule.TaskPlanResponse;
import backend.dev.PLA.entities.schedule.StudyPlan;
import backend.dev.PLA.entities.schedule.StudyTask;
import backend.dev.PLA.entities.schedule.StudyTaskDay;
import backend.dev.PLA.entities.schedule.StudyTaskDayId;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.mapper.ScheduleMapper;
import backend.dev.PLA.repositories.schedule.StudyPlanRepository;
import backend.dev.PLA.repositories.schedule.StudyTaskDayRepository;
import backend.dev.PLA.repositories.schedule.StudyTaskRepository;
import backend.dev.PLA.repositories.user.UserRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class ScheduleService {
    StudyPlanRepository studyPlanRepository;
    StudyTaskRepository studyTaskRepository;
    StudyTaskDayRepository studyTaskDayRepository;
    UserRepository userRepository;
    // Ngày "hôm nay" theo múi giờ nghiệp vụ (app.timezone), không theo múi giờ máy chủ
    Clock clock;

    /**
     * Tạo kế hoạch học mới (study_plans) cho user đang đăng nhập. end_date không được trước hôm nay; isActive không
     * gửi thì mặc định true; created_at do Hibernate gán lúc INSERT.
     */
    @Transactional(rollbackFor = Exception.class)
    public TaskPlanResponse savePlan(Long userId, TaskPlanRequest request) {
        if (request.getEndDate().isBefore(LocalDate.now(clock))) {
            throw new AppException(ErrorCode.STUDY_PLAN_END_DATE_IN_PAST);
        }

        StudyPlan plan = StudyPlan.builder()
                .user(userRepository.getReferenceById(userId))
                .title(request.getTitle().trim())
                .description(trimToNull(request.getDescription()))
                .endDate(request.getEndDate())
                .isActive(!Boolean.FALSE.equals(request.getIsActive()))
                .build();
        return ScheduleMapper.toTaskPlanResponse(studyPlanRepository.save(plan));
    }

    /**
     * Sửa kế hoạch học của user (ghi đè title, description, end_date; isActive không gửi thì giữ nguyên). Chỉ kiểm tra
     * end_date khi thay đổi, để kế hoạch đã hết hạn vẫn đổi tên được: ngày mới không được trước hôm nay và không được
     * trước ngày học nào đã lưu (không tự xoá ngày học của user).
     */
    @Transactional(rollbackFor = Exception.class)
    public TaskPlanResponse updatePlan(Long userId, Long planId, TaskPlanRequest request) {
        StudyPlan plan = getOwnedPlan(userId, planId);
        LocalDate endDate = request.getEndDate();
        if (!endDate.equals(plan.getEndDate())) {
            if (endDate.isBefore(LocalDate.now(clock))) {
                throw new AppException(ErrorCode.STUDY_PLAN_END_DATE_IN_PAST);
            }
            if (studyTaskDayRepository.existsAfter(planId, endDate)) {
                throw new AppException(ErrorCode.STUDY_PLAN_END_DATE_BEFORE_TASKS);
            }
        }

        plan.setTitle(request.getTitle().trim());
        plan.setDescription(trimToNull(request.getDescription()));
        plan.setEndDate(endDate);
        if (request.getIsActive() != null) {
            plan.setActive(request.getIsActive());
        }
        return ScheduleMapper.toTaskPlanResponse(plan);
    }

    /** Xoá kế hoạch học của user kèm toàn bộ công việc và ngày học. */
    @Transactional(rollbackFor = Exception.class)
    public void deletePlan(Long userId, Long planId) {
        if (studyPlanRepository.deleteOwned(userId, planId) == 0) {
            throw new AppException(ErrorCode.STUDY_PLAN_NOT_FOUND);
        }
    }

    /**
     * Thêm công việc vào kế hoạch học của user: lưu study_tasks (days_of_week ghép thành "1,3,5") rồi lưu mỗi ngày trong
     * savedDates thành 1 dòng study_task_days (is_completed = false). Ngày trùng chỉ lưu 1 lần.
     */
    @Transactional(rollbackFor = Exception.class)
    public StudyTaskResponse saveTask(Long userId, Long planId, StudyTaskRequest request) {
        StudyPlan plan = getOwnedPlan(userId, planId);
        List<LocalDate> dates =
                request.getSavedDates().stream().distinct().sorted().toList();
        if (dates.getLast().isAfter(plan.getEndDate())) {
            throw new AppException(ErrorCode.STUDY_TASK_DATE_AFTER_PLAN_END);
        }

        StudyTask task = studyTaskRepository.save(StudyTask.builder()
                .plan(plan)
                .title(request.getTitle().trim())
                .durationMinutes(request.getDurationMinutes())
                .daysOfWeek(ScheduleMapper.toDaysOfWeekColumn(request.getDaysOfWeek()))
                .build());

        List<StudyTaskDay> days = dates.stream()
                .map(date -> StudyTaskDay.builder()
                        .id(new StudyTaskDayId(task.getId(), date))
                        .task(task)
                        .build())
                .toList();
        studyTaskDayRepository.saveAll(days);

        return ScheduleMapper.toStudyTaskResponse(task, days);
    }

    /**
     * Sửa công việc trong kế hoạch của user: ghi đè title, duration_minutes, days_of_week và danh sách ngày học. Ngày có
     * trong cả danh sách cũ và mới thì giữ nguyên trạng thái hoàn thành; ngày không còn trong savedDates bị xoá (kể cả đã
     * hoàn thành); ngày mới thêm vào ở trạng thái chưa hoàn thành.
     */
    @Transactional(rollbackFor = Exception.class)
    public StudyTaskResponse updateTask(Long userId, Long planId, Long taskId, StudyTaskRequest request) {
        StudyPlan plan = getOwnedPlan(userId, planId);
        StudyTask task = studyTaskRepository
                .findByIdAndPlan_Id(taskId, planId)
                .orElseThrow(() -> new AppException(ErrorCode.STUDY_TASK_NOT_FOUND));
        Set<LocalDate> dates = new HashSet<>(request.getSavedDates());
        if (dates.stream().anyMatch(date -> date.isAfter(plan.getEndDate()))) {
            throw new AppException(ErrorCode.STUDY_TASK_DATE_AFTER_PLAN_END);
        }

        task.setTitle(request.getTitle().trim());
        task.setDurationMinutes(request.getDurationMinutes());
        task.setDaysOfWeek(ScheduleMapper.toDaysOfWeekColumn(request.getDaysOfWeek()));

        List<StudyTaskDay> days = new ArrayList<>();
        List<StudyTaskDay> removed = new ArrayList<>();
        for (StudyTaskDay day : studyTaskDayRepository.findAllByTaskIds(List.of(taskId))) {
            // remove() trả true khi ngày cũ vẫn còn trong danh sách mới; phần còn lại của dates là ngày cần thêm
            (dates.remove(day.getId().getStudyDate()) ? days : removed).add(day);
        }
        List<StudyTaskDay> added = dates.stream()
                .map(date -> StudyTaskDay.builder()
                        .id(new StudyTaskDayId(taskId, date))
                        .task(task)
                        .build())
                .toList();
        studyTaskDayRepository.deleteAll(removed);
        studyTaskDayRepository.saveAll(added);

        days.addAll(added);
        days.sort(Comparator.comparing(day -> day.getId().getStudyDate()));
        return ScheduleMapper.toStudyTaskResponse(task, days);
    }

    /** Xoá hẳn công việc trong kế hoạch của user kèm toàn bộ ngày học (cả ngày đã hoàn thành). */
    @Transactional(rollbackFor = Exception.class)
    public void deleteTask(Long userId, Long planId, Long taskId) {
        getOwnedPlan(userId, planId);
        if (studyTaskRepository.deleteInPlan(planId, taskId) == 0) {
            throw new AppException(ErrorCode.STUDY_TASK_NOT_FOUND);
        }
    }

    /** Tất cả kế hoạch học của user, mới tạo đứng trước (không kèm công việc). */
    @Transactional(readOnly = true)
    public List<TaskPlanResponse> getPlans(Long userId) {
        return studyPlanRepository.findAllByUser_IdOrderByCreatedAtDescIdDesc(userId).stream()
                .map(ScheduleMapper::toTaskPlanResponse)
                .toList();
    }

    /** Chi tiết một kế hoạch của user: thông tin kế hoạch + các công việc kèm ngày học. Tổng cộng 3 query. */
    @Transactional(readOnly = true)
    public StudyPlanDetailResponse getPlanDetail(Long userId, Long planId) {
        StudyPlan plan = getOwnedPlan(userId, planId);
        List<StudyTask> tasks = studyTaskRepository.findAllByPlan_IdOrderByIdAsc(planId);

        // Query đã ORDER BY task_id, study_date nên mỗi danh sách giữ đúng thứ tự ngày
        Map<Long, List<StudyTaskDay>> daysByTask = tasks.isEmpty()
                ? Map.of()
                : studyTaskDayRepository
                        .findAllByTaskIds(tasks.stream().map(StudyTask::getId).toList())
                        .stream()
                        .collect(Collectors.groupingBy(d -> d.getId().getTaskId()));

        return StudyPlanDetailResponse.builder()
                .plan(ScheduleMapper.toTaskPlanResponse(plan))
                .tasks(tasks.stream()
                        .map(task -> ScheduleMapper.toStudyTaskResponse(
                                task, daysByTask.getOrDefault(task.getId(), List.of())))
                        .toList())
                .build();
    }

    /**
     * Bật/tắt trạng thái hoàn thành của công việc trong ngày studyDate: false -> true, true -> false. studyDate không
     * phải ngày học của công việc, hoặc công việc không có hoặc thuộc kế hoạch của
     * người khác → STUDY_TASK_DAY_NOT_FOUND. Entity đang được quản lý nên chỉ cần set, Hibernate tự UPDATE khi commit.
     */
    @Transactional(rollbackFor = Exception.class)
    public StudyTaskDayResponse toggleDayStatus(Long userId, Long taskId, LocalDate studyDate) {
        StudyTaskDay day = studyTaskDayRepository
                .findOwned(userId, taskId, studyDate)
                .orElseThrow(() -> new AppException(ErrorCode.STUDY_TASK_DAY_NOT_FOUND));
        day.setCompleted(!day.isCompleted());
        return ScheduleMapper.toStudyTaskDayResponse(day);
    }

    /**
     * Xoá một ngày học của công việc trong kế hoạch của user; các ngày khác giữ nguyên. Xoá ngày cuối cùng thì xoá luôn
     * công việc vì công việc phải có ít nhất 1 ngày học.
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteTaskDay(Long userId, Long planId, Long taskId, LocalDate studyDate) {
        getOwnedPlan(userId, planId);
        if (studyTaskDayRepository.deleteDay(planId, taskId, studyDate) == 0) {
            throw new AppException(ErrorCode.STUDY_TASK_DAY_NOT_FOUND);
        }
        studyTaskRepository.deleteIfNoDays(taskId);
    }

    /** Kế hoạch của chính user; kế hoạch của người khác coi như không tồn tại (không lộ id). */
    private StudyPlan getOwnedPlan(Long userId, Long planId) {
        return studyPlanRepository
                .findByIdAndUser_Id(planId, userId)
                .orElseThrow(() -> new AppException(ErrorCode.STUDY_PLAN_NOT_FOUND));
    }

    private static String trimToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
