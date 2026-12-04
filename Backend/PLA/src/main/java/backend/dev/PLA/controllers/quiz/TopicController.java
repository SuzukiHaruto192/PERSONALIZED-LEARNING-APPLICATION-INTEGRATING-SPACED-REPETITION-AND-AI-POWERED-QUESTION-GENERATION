package backend.dev.PLA.controllers.quiz;

import backend.dev.PLA.dto.request.Quiz.TopicRequest;
import backend.dev.PLA.dto.request.Quiz.UpdateTopicRequest;
import backend.dev.PLA.dto.response.ApiResponse;
import backend.dev.PLA.dto.response.quiz.TopicResponse;
import backend.dev.PLA.enums.Role;
import backend.dev.PLA.security.CustomUserDetail;
import backend.dev.PLA.services.quiz.TopicService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/topics")
@Tag(name = "Topic", description = "API CRUD topic thuộc topic group")
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class TopicController {
    TopicService topicService;

    @GetMapping
    @Operation(
            summary = "Lấy danh sách topic",
            description = "Lấy tất cả topic. User thường chỉ thấy topic đang bật, ADMIN thấy cả topic đã tắt. "
                    + "Để lọc theo group, dùng GET /api/v1/topic-groups/{id}/topics")
    public ResponseEntity<ApiResponse<List<TopicResponse>>> getTopics(
            @AuthenticationPrincipal CustomUserDetail userDetail) {
        return ResponseEntity.ok(ApiResponse.<List<TopicResponse>>builder()
                .data(topicService.getTopics(isAdmin(userDetail)))
                .build());
    }

    @GetMapping("/{id}")
    @Operation(
            summary = "Lấy chi tiết topic",
            description = "Lấy topic theo id. Topic đã tắt trả 404 với user thường, ADMIN vẫn xem được")
    public ResponseEntity<ApiResponse<TopicResponse>> getTopic(
            @AuthenticationPrincipal CustomUserDetail userDetail, @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.<TopicResponse>builder()
                .data(topicService.getTopicById(id, isAdmin(userDetail)))
                .build());
    }

    // ADMIN cần thấy topic đã tắt để bật lại qua PATCH /topics/{id}/active
    public static boolean isAdmin(CustomUserDetail userDetail) {
        return userDetail != null && userDetail.getRole() == Role.ADMIN;
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping
    @Operation(summary = "Tạo topic", description = "Tạo topic mới thuộc một topic group")
    public ResponseEntity<ApiResponse<TopicResponse>> createTopic(@Validated @RequestBody TopicRequest request) {
        return ResponseEntity.ok(ApiResponse.<TopicResponse>builder()
                .data(topicService.createTopic(request))
                .build());
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{id}")
    @Operation(summary = "Cập nhật topic", description = "Cập nhật toàn bộ thông tin topic theo id")
    public ResponseEntity<ApiResponse<TopicResponse>> updateTopic(
            @PathVariable Long id, @Validated @RequestBody UpdateTopicRequest request) {
        return ResponseEntity.ok(ApiResponse.<TopicResponse>builder()
                .data(topicService.updateTopic(id, request))
                .build());
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PatchMapping("/{id}/active")
    @Operation(summary = "Bật/tắt topic", description = "Cập nhật trạng thái hoạt động (isActive) của topic")
    public ResponseEntity<ApiResponse<TopicResponse>> updateTopicActive(
            @PathVariable Long id, @RequestParam(defaultValue = "true") boolean active) {
        return ResponseEntity.ok(ApiResponse.<TopicResponse>builder()
                .data(topicService.updateTopicActive(id, active))
                .build());
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    @Operation(summary = "Xóa topic", description = "Xóa topic theo id")
    public ResponseEntity<ApiResponse<Void>> deleteTopic(@PathVariable Long id) {
        return ResponseEntity.ok(
                ApiResponse.<Void>builder().data(topicService.deleteTopic(id)).build());
    }
}
