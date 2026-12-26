package backend.dev.PLA.controllers.user;

import backend.dev.PLA.dto.request.auth.GoalRequest;
import backend.dev.PLA.dto.request.auth.InformationUserRequest;
import backend.dev.PLA.dto.request.flashcard.SignupRequest;
import backend.dev.PLA.dto.response.ApiResponse;
import backend.dev.PLA.dto.response.user.UserResponse;
import backend.dev.PLA.security.CustomUserDetail;
import backend.dev.PLA.services.user.UserService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/users")
public class UserController {
    private final UserService userService;

    @PostMapping("")
    @Operation(summary = "sign up", description = "tạo 1 người dùng mới")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<UserResponse> signup(@Valid @RequestBody SignupRequest signupRequest) {
        return ApiResponse.<UserResponse>builder()
                .message("signup successfully!")
                .data(userService.createNewUser(signupRequest))
                .build();
    }

    @PatchMapping("/me")
    @Operation(
            summary = "chỉnh sửa thông tin người dùng",
            description = "người dùng tự chỉnh sửa thông tin của chính mình (user lấy từ token)")
    public ApiResponse<Void> updateProfile(
            @AuthenticationPrincipal CustomUserDetail userDetail,
            @Valid @RequestBody InformationUserRequest informationUserRequest) {
        userService.updateUser(userDetail.getId(), informationUserRequest);
        return ApiResponse.<Void>builder()
                .message("update user detail successfully!")
                .build();
    }

    @PutMapping("/me/goal")
    @Operation(
            summary = "đặt mục tiêu",
            description =
                    "Ghi đè điểm mục tiêu (0 - 10, bắt buộc) và hạn đạt (yyyy-MM-dd, null = không đặt hạn). Hạn mới"
                            + " không được trước hôm nay (TARGET_DATE_IN_PAST 1164); giữ nguyên hạn cũ đã qua thì vẫn được."
                            + " targetSetAt được đặt lại thành hôm nay khi điểm hoặc hạn thay đổi.")
    public ApiResponse<UserResponse> updateGoal(
            @AuthenticationPrincipal CustomUserDetail userDetail, @Valid @RequestBody GoalRequest request) {
        return ApiResponse.<UserResponse>builder()
                .message("update goal successfully!")
                .data(userService.updateGoal(userDetail.getId(), request))
                .build();
    }

    @GetMapping("/me")
    @Operation(summary = "thông tin người dùng hiện tại", description = "user lấy từ token")
    public ApiResponse<UserResponse> getUser(@AuthenticationPrincipal CustomUserDetail userDetail) {
        return ApiResponse.<UserResponse>builder()
                .data(userService.getUser(userDetail.getId()))
                .build();
    }
}
