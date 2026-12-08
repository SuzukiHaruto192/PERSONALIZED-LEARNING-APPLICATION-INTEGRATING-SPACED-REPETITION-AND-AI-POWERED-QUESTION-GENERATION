package backend.dev.PLA.controllers.quiz;

import backend.dev.PLA.dto.request.Quiz.SkillRequest;
import backend.dev.PLA.dto.response.ApiResponse;
import backend.dev.PLA.dto.response.quiz.QuizFormatResponse;
import backend.dev.PLA.dto.response.quiz.SkillResponse;
import backend.dev.PLA.security.CustomUserDetail;
import backend.dev.PLA.services.quiz.SkillService;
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
@RequestMapping("/api/v1/skills")
@Tag(name = "Skill", description = "API skill")
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class SkillController {
    SkillService skillService;

    @GetMapping
    @Operation(
            summary = "Lấy danh sách skill kèm topic group và topic",
            description = "Lấy tất cả skill (vd: GRAMMAR, VOCAB...), mỗi skill kèm các topic group và topic thuộc "
                    + "skill đó, sắp xếp theo sortOrder. User thường chỉ thấy topic đang bật, ADMIN thấy cả topic "
                    + "đã tắt. Skill chưa có topic trả topicGroups rỗng")
    public ResponseEntity<ApiResponse<List<SkillResponse>>> getSkills(
            @AuthenticationPrincipal CustomUserDetail userDetail) {
        return ResponseEntity.ok(ApiResponse.<List<SkillResponse>>builder()
                .data(skillService.getSkills(TopicController.isAdmin(userDetail)))
                .build());
    }

    @GetMapping("/{id}")
    @Operation(
            summary = "Lấy skill và các topic group con và các topic con của topic group theo id",
            description = "Trả 404 nếu skill không tồn tại")
    public ResponseEntity<ApiResponse<SkillResponse>> getSkill(@PathVariable Short id) {
        return ResponseEntity.ok(ApiResponse.<SkillResponse>builder()
                .data(skillService.getSkillById(id))
                .build());
    }

    @GetMapping("/{id}/formats")
    @Operation(
            summary = "Lấy danh sách dạng bài (quiz format) của skill",
            description = "Trả các dạng bài của skill (vd READING: Tin nhắn, Email, Truyện ngắn, Bài báo), sắp theo "
                    + "sortOrder. Dùng id làm formatId khi sinh quiz. Skill không có dạng bài (vd GRAMMAR) trả mảng "
                    + "rỗng. Trả 404 SKILL_NOT_FOUND (code 1064) nếu skill không tồn tại")
    public ResponseEntity<ApiResponse<List<QuizFormatResponse>>> getFormats(@PathVariable Short id) {
        return ResponseEntity.ok(ApiResponse.<List<QuizFormatResponse>>builder()
                .data(skillService.getFormats(id))
                .build());
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PostMapping
    @Operation(summary = "Tạo skill", description = "Tạo skill mới. Trả 400 nếu code đã tồn tại")
    public ResponseEntity<ApiResponse<SkillResponse>> createSkill(@Validated @RequestBody SkillRequest request) {
        return ResponseEntity.ok(ApiResponse.<SkillResponse>builder()
                .data(skillService.saveSkill(request))
                .build());
    }

    @PreAuthorize("hasRole('ADMIN')")
    @PutMapping("/{id}")
    @Operation(
            summary = "Cập nhật skill",
            description = "Cập nhật toàn bộ skill theo id. Trả 404 nếu không tồn tại, 400 nếu trùng code")
    public ResponseEntity<ApiResponse<SkillResponse>> updateSkill(
            @PathVariable Short id, @Validated @RequestBody SkillRequest request) {
        return ResponseEntity.ok(ApiResponse.<SkillResponse>builder()
                .data(skillService.updateSkill(id, request))
                .build());
    }

    @PreAuthorize("hasRole('ADMIN')")
    @DeleteMapping("/{id}")
    @Operation(summary = "Xóa skill", description = "Xóa skill theo id. Trả 400 nếu skill đang được sử dụng")
    public ResponseEntity<ApiResponse<Void>> deleteSkill(@PathVariable Short id) {
        return ResponseEntity.ok(
                ApiResponse.<Void>builder().data(skillService.deleteSkill(id)).build());
    }
}
