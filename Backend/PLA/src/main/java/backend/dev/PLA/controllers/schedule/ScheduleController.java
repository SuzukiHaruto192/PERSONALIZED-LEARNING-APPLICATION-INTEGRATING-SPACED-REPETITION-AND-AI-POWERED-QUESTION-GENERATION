package backend.dev.PLA.controllers.schedule;

import backend.dev.PLA.dto.request.schedule.StudyTaskRequest;
import backend.dev.PLA.dto.request.schedule.TaskPlanRequest;
import backend.dev.PLA.dto.response.ApiResponse;
import backend.dev.PLA.dto.response.schedule.StudyPlanDetailResponse;
import backend.dev.PLA.dto.response.schedule.StudyTaskDayResponse;
import backend.dev.PLA.dto.response.schedule.StudyTaskResponse;
import backend.dev.PLA.dto.response.schedule.TaskPlanResponse;
import backend.dev.PLA.security.CustomUserDetail;
import backend.dev.PLA.services.schedule.ScheduleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/study-plans")
@Tag(name = "Study plan", description = "API kế hoạch học của user hiện tại")
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class ScheduleController {
    ScheduleService scheduleService;

    @PostMapping("")
    @Operation(
            summary = "Tạo kế hoạch học",
            description = "Tạo study_plans cho user hiện tại. title bắt buộc (tối đa 100 kí tự), description tối đa"
                    + " 255 kí tự, endDate (yyyy-MM-dd) bắt buộc và không được trước hôm nay"
                    + " (STUDY_PLAN_END_DATE_IN_PAST 1156), isActive không gửi thì mặc định true. Sai dữ liệu → 1006"
                    + " với errors theo từng trường.")
    public ResponseEntity<ApiResponse<TaskPlanResponse>> createPlan(
            @AuthenticationPrincipal CustomUserDetail userDetail, @Valid @RequestBody TaskPlanRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.<TaskPlanResponse>builder()
                        .message("Study plan created successfully!")
                        .data(scheduleService.savePlan(userDetail.getId(), request))
                        .build());
    }

    @GetMapping("")
    @Operation(
            summary = "Lấy danh sách kế hoạch học",
            description =
                    "Tất cả kế hoạch học của user hiện tại (cả kế hoạch isActive = false hoặc đã hết hạn), mới tạo"
                            + " đứng trước. Không kèm công việc, xem công việc ở GET /study-plans/{planId}. Chưa có kế hoạch"
                            + " nào vẫn trả 200 với danh sách rỗng.")
    public ResponseEntity<ApiResponse<List<TaskPlanResponse>>> getPlans(
            @AuthenticationPrincipal CustomUserDetail userDetail) {
        return ResponseEntity.ok(ApiResponse.<List<TaskPlanResponse>>builder()
                .data(scheduleService.getPlans(userDetail.getId()))
                .build());
    }

    @PostMapping("/{planId}/tasks")
    @Operation(
            summary = "Thêm công việc vào kế hoạch học",
            description =
                    "Lưu study_tasks vào kế hoạch planId của user hiện tại (kế hoạch không có hoặc của người"
                            + " khác → STUDY_PLAN_NOT_FOUND 1153). title bắt buộc (tối đa 100 kí tự), durationMinutes 5 - 600,"
                            + " daysOfWeek gồm các số 1 (Thứ 2) - 7 (Chủ nhật), savedDates (mảng yyyy-MM-dd, ít nhất 1 ngày)"
                            + " không có ngày nào sau end_date của kế hoạch (STUDY_TASK_DATE_AFTER_PLAN_END 1159). Mỗi ngày"
                            + " trong savedDates được lưu thành 1 dòng study_task_days. Sai dữ liệu → 1006 với errors theo từng trường.")
    public ResponseEntity<ApiResponse<StudyTaskResponse>> createTask(
            @AuthenticationPrincipal CustomUserDetail userDetail,
            @PathVariable Long planId,
            @Valid @RequestBody StudyTaskRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.<StudyTaskResponse>builder()
                        .message("Study task created successfully!")
                        .data(scheduleService.saveTask(userDetail.getId(), planId, request))
                        .build());
    }

    @GetMapping("/{planId}")
    @Operation(
            summary = "Xem chi tiết kế hoạch học",
            description = "Trả về kế hoạch (plan) và danh sách công việc (tasks) theo thứ tự tạo, mỗi công việc kèm"
                    + " savedDates (các ngày học, tăng dần). Kế hoạch không có hoặc của người khác →"
                    + " STUDY_PLAN_NOT_FOUND 1153.")
    public ResponseEntity<ApiResponse<StudyPlanDetailResponse>> getPlanDetail(
            @AuthenticationPrincipal CustomUserDetail userDetail, @PathVariable Long planId) {
        return ResponseEntity.ok(ApiResponse.<StudyPlanDetailResponse>builder()
                .data(scheduleService.getPlanDetail(userDetail.getId(), planId))
                .build());
    }

    @PutMapping("/{planId}")
    @Operation(
            summary = "Sửa kế hoạch học",
            description =
                    "Ghi đè title, description (không gửi hoặc rỗng → null) và endDate; isActive không gửi thì giữ"
                            + " nguyên. Ràng buộc dữ liệu giống lúc tạo. Nếu đổi endDate: không được trước hôm nay"
                            + " (STUDY_PLAN_END_DATE_IN_PAST 1156) và không được trước ngày học đã lưu"
                            + " (STUDY_PLAN_END_DATE_BEFORE_TASKS 1161, 409). Kế hoạch không có hoặc của người khác →"
                            + " STUDY_PLAN_NOT_FOUND 1153. Sai dữ liệu → 1006 với errors theo từng trường.")
    public ResponseEntity<ApiResponse<TaskPlanResponse>> updatePlan(
            @AuthenticationPrincipal CustomUserDetail userDetail,
            @PathVariable Long planId,
            @Valid @RequestBody TaskPlanRequest request) {
        return ResponseEntity.ok(ApiResponse.<TaskPlanResponse>builder()
                .message("Study plan updated successfully!")
                .data(scheduleService.updatePlan(userDetail.getId(), planId, request))
                .build());
    }

    @DeleteMapping("/{planId}")
    @Operation(
            summary = "Xoá kế hoạch học",
            description =
                    "Xoá kế hoạch kèm toàn bộ công việc và ngày học, không khôi phục được. Thành công → 204, không"
                            + " có body. Kế hoạch không có hoặc của người khác → STUDY_PLAN_NOT_FOUND 1153.")
    public ResponseEntity<Void> deletePlan(
            @AuthenticationPrincipal CustomUserDetail userDetail, @PathVariable Long planId) {
        scheduleService.deletePlan(userDetail.getId(), planId);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{planId}/tasks/{taskId}")
    @Operation(
            summary = "Sửa công việc trong kế hoạch học",
            description = "Ghi đè title, durationMinutes, daysOfWeek và savedDates; ràng buộc dữ liệu giống lúc thêm."
                    + " savedDates là TOÀN BỘ ngày học sau khi sửa: ngày đã có thì giữ trạng thái hoàn thành, ngày"
                    + " không gửi lên thì bị xoá, ngày mới thì chưa hoàn thành. Muốn giữ lịch sử thì phải gửi kèm cả"
                    + " các ngày đã qua. Kế hoạch không có hoặc của người khác → STUDY_PLAN_NOT_FOUND 1153; công việc"
                    + " không thuộc kế hoạch → STUDY_TASK_NOT_FOUND 1162; có ngày sau end_date →"
                    + " STUDY_TASK_DATE_AFTER_PLAN_END 1159. Sai dữ liệu → 1006 với errors theo từng trường.")
    public ResponseEntity<ApiResponse<StudyTaskResponse>> updateTask(
            @AuthenticationPrincipal CustomUserDetail userDetail,
            @PathVariable Long planId,
            @PathVariable Long taskId,
            @Valid @RequestBody StudyTaskRequest request) {
        return ResponseEntity.ok(ApiResponse.<StudyTaskResponse>builder()
                .message("Study task updated successfully!")
                .data(scheduleService.updateTask(userDetail.getId(), planId, taskId, request))
                .build());
    }

    @DeleteMapping("/{planId}/tasks/{taskId}")
    @Operation(
            summary = "Xoá công việc",
            description = "Xoá hẳn công việc kèm mọi ngày học, không khôi phục được. Chỉ xoá một ngày thì dùng"
                    + " DELETE /study-plans/{planId}/tasks/{taskId}/days/{date}. Thành công → 204, không có body. Kế"
                    + " hoạch không có hoặc của người khác → STUDY_PLAN_NOT_FOUND 1153; công việc không thuộc kế"
                    + " hoạch → STUDY_TASK_NOT_FOUND 1162.")
    public ResponseEntity<Void> deleteTask(
            @AuthenticationPrincipal CustomUserDetail userDetail,
            @PathVariable Long planId,
            @PathVariable Long taskId) {
        scheduleService.deleteTask(userDetail.getId(), planId, taskId);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/tasks/{taskId}/days/{date}/toggle")
    @Operation(
            summary = "Bật/tắt hoàn thành công việc trong một ngày",
            description = "Đổi is_completed của ngày học date (yyyy-MM-dd) của công việc taskId, không cần body."
                    + " Chưa hoàn thành → hoàn thành và ngược lại; trả về trạng thái mới. date không phải ngày học của"
                    + " công việc, hoặc công việc thuộc kế hoạch của người khác → STUDY_TASK_DAY_NOT_FOUND 1160;"
                    + " date sai định dạng → 400.")
    public ResponseEntity<ApiResponse<StudyTaskDayResponse>> toggleDayStatus(
            @AuthenticationPrincipal CustomUserDetail userDetail,
            @PathVariable Long taskId,
            @PathVariable("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate studyDate) {
        return ResponseEntity.ok(ApiResponse.<StudyTaskDayResponse>builder()
                .data(scheduleService.toggleDayStatus(userDetail.getId(), taskId, studyDate))
                .build());
    }

    @DeleteMapping("/{planId}/tasks/{taskId}/days/{date}")
    @Operation(
            summary = "Xoá công việc trong một ngày",
            description = "Xoá ngày học date (yyyy-MM-dd) của công việc taskId trong kế hoạch planId, các ngày khác giữ"
                    + " nguyên; xoá ngày cuối cùng thì xoá luôn công việc. Thành công → 204, không có body. Kế hoạch"
                    + " không có hoặc của người khác → STUDY_PLAN_NOT_FOUND 1153; công việc không thuộc kế hoạch hoặc"
                    + " không học ngày đó → STUDY_TASK_DAY_NOT_FOUND 1160; date sai định dạng → 400.")
    public ResponseEntity<Void> deleteTaskDay(
            @AuthenticationPrincipal CustomUserDetail userDetail,
            @PathVariable Long planId,
            @PathVariable Long taskId,
            @PathVariable("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate studyDate) {
        scheduleService.deleteTaskDay(userDetail.getId(), planId, taskId, studyDate);
        return ResponseEntity.noContent().build();
    }
}
