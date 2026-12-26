package backend.dev.PLA.controllers.user;

import backend.dev.PLA.dto.response.ApiResponse;
import backend.dev.PLA.dto.response.user.StudyStatsResponse;
import backend.dev.PLA.security.CustomUserDetail;
import backend.dev.PLA.services.user.StudyStatsService;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/users/me/stats")
public class StudyStatsController {
    private final StudyStatsService studyStatsService;

    @GetMapping
    @Operation(
            summary = "số liệu học tập của tôi",
            description = "studyDays: số ngày khác nhau có nộp bài, ôn flashcard hoặc hoàn thành việc trong lịch học."
                    + " aiSessions: số lượt đã nộp của các đề do AI tạo cho tôi (không tính đề hệ thống).")
    public ApiResponse<StudyStatsResponse> getStats(@AuthenticationPrincipal CustomUserDetail userDetail) {
        return ApiResponse.success(studyStatsService.getStats(userDetail.getId()));
    }
}
