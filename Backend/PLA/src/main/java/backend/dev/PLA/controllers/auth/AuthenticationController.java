package backend.dev.PLA.controllers.auth;

import backend.dev.PLA.dto.request.auth.LoginRequest;
import backend.dev.PLA.dto.request.auth.RefreshTokenRequest;
import backend.dev.PLA.dto.response.ApiResponse;
import backend.dev.PLA.dto.response.auth.AuthResponse;
import backend.dev.PLA.services.auth.AuthenticationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.http.HttpHeaders;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/auth")
@Tag(name = "Authentication", description = "API xác thực người dùng")
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class AuthenticationController {
    AuthenticationService authenticationService;

    @Operation(
            summary = "Đăng nhập",
            description = "Xác thực tài khoản người dùng, trả về access token (JWT) và refresh token.")
    @PostMapping("/login")
    public ApiResponse<AuthResponse> login(
            @Valid @RequestBody LoginRequest loginRequest,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        return authenticationService.getToken(loginRequest, userAgent);
    }

    @Operation(
            summary = "Làm mới token",
            description = "Đổi refresh token lấy access token + refresh token mới; refresh token cũ bị thu hồi. "
                    + "Không gửi header Authorization ở request này. "
                    + "Dùng lại refresh token đã bị xoay sẽ thu hồi toàn bộ phiên đăng nhập đó.")
    @PostMapping("/refresh")
    public ApiResponse<AuthResponse> refresh(
            @Valid @RequestBody RefreshTokenRequest request,
            @RequestHeader(value = HttpHeaders.USER_AGENT, required = false) String userAgent) {
        return authenticationService.refresh(request, userAgent);
    }

    @PostMapping("/logout")
    @Operation(
            summary = "Đăng xuất",
            description = "Đánh dấu access token đã hết hạn; nếu gửi kèm refresh token thì thu hồi luôn phiên đó.")
    public ApiResponse<Void> logout(
            JwtAuthenticationToken authentication,
            @RequestBody(required = false) RefreshTokenRequest request) {
        authenticationService.logout(authentication.getToken(), request != null ? request.getRefreshToken() : null);
        return ApiResponse.<Void>builder().message("ok").build();
    }
}
