package backend.dev.PLA.services.auth;

import backend.dev.PLA.dto.response.auth.AuthResponse;
import backend.dev.PLA.entities.auth.RefreshToken;
import backend.dev.PLA.entities.user.User;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.repositories.auth.RefreshTokenRepository;
import backend.dev.PLA.security.CustomUserDetail;
import backend.dev.PLA.security.JwtService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.experimental.NonFinal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class RefreshTokenService {
    static int TOKEN_BYTES = 32;
    static int USER_AGENT_MAX_LENGTH = 512;

    SecureRandom secureRandom = new SecureRandom();
    RefreshTokenRepository refreshTokenRepository;
    JwtService jwtService;

    // @NonFinal: field được Spring inject qua @Value sau khi tạo bean nên không thể final,
    // đồng thời không bị @RequiredArgsConstructor đưa vào constructor.
    @NonFinal
    @Value("${ldq.jwt.refresh-validity-in-seconds}")
    long refreshValiditySeconds;

    @NonFinal
    @Value("${ldq.jwt.refresh-absolute-max-seconds}")
    long familyMaxSeconds;

    @NonFinal
    @Value("${ldq.jwt.refresh-reuse-grace-seconds}")
    long reuseGraceSeconds;

    @Transactional
    public String createForLogin(User user, String userAgent) {
        Instant now = Instant.now();
        Instant familyExpiresAt = now.plusSeconds(familyMaxSeconds);
        return issue(user, UUID.randomUUID(), familyExpiresAt, now, userAgent).rawToken();
    }

    /**
     * Đổi refresh token lấy cặp token mới. noRollbackFor để việc thu hồi family khi phát hiện dùng lại
     * vẫn được commit dù method ném lỗi 401.
     */
    @Transactional(noRollbackFor = AppException.class)
    public AuthResponse rotate(String rawRefreshToken, String userAgent) {
        Instant now = Instant.now();
        RefreshToken current = refreshTokenRepository
                .findByTokenHashForUpdate(sha256Hex(rawRefreshToken))
                .orElseThrow(() -> new AppException(ErrorCode.UNAUTHENTICATED));

        if (current.getRevokedAt() != null) {
            handleRevokedTokenReuse(current, now);
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }
        if (!now.isBefore(current.getExpiresAt()) || !now.isBefore(current.getFamilyExpiresAt())) {
            throw new AppException(ErrorCode.UNAUTHENTICATED);
        }

        User user = current.getUser();
        IssuedToken next = issue(user, current.getFamilyId(), current.getFamilyExpiresAt(), now, userAgent);
        current.setRevokedAt(now);
        current.setReplacedBy(next.entity().getId());

        return AuthResponse.builder()
                .accessToken(createAccessToken(user))
                .refreshToken(next.rawToken())
                .build();
    }

    /** Thu hồi cả family của refresh token (dùng khi đăng xuất). Token không tồn tại thì bỏ qua. */
    @Transactional
    public void revokeFamilyOf(String rawRefreshToken) {
        refreshTokenRepository
                .findByTokenHashForUpdate(sha256Hex(rawRefreshToken))
                .ifPresent(token -> refreshTokenRepository.revokeFamily(token.getFamilyId(), Instant.now()));
    }

    public void revokeFamilyByUserId(Long userId) {
        refreshTokenRepository.revokeFamilyByUserId(userId, Instant.now());
    }

    private void handleRevokedTokenReuse(RefreshToken token, Instant now) {
        // Token đã bị thu hồi do đăng xuất / thu hồi family (không phải do xoay) → chỉ từ chối.
        if (token.getReplacedBy() == null) {
            return;
        }
        // Vừa xoay xong trong khoảng grace: thường là client gửi 2 request song song (2 tab, retry mạng),
        // từ chối request này nhưng không giết phiên của request đã thắng.
        boolean withinGrace = now.isBefore(token.getRevokedAt().plusSeconds(reuseGraceSeconds));
        if (!withinGrace) {
            refreshTokenRepository.revokeFamily(token.getFamilyId(), now);
        }
    }

    private IssuedToken issue(User user, UUID familyId, Instant familyExpiresAt, Instant now, String userAgent) {
        String rawToken = generateRawToken();
        Instant expiresAt = now.plusSeconds(refreshValiditySeconds);
        if (expiresAt.isAfter(familyExpiresAt)) {
            expiresAt = familyExpiresAt;
        }
        RefreshToken entity = refreshTokenRepository.save(RefreshToken.builder()
                .user(user)
                .tokenHash(sha256Hex(rawToken))
                .familyId(familyId)
                .familyExpiresAt(familyExpiresAt)
                .expiresAt(expiresAt)
                .userAgent(truncate(userAgent))
                .build());
        return new IssuedToken(rawToken, entity);
    }

    private String createAccessToken(User user) {
        CustomUserDetail principal = new CustomUserDetail(user);
        return jwtService.createAccessToken(
                new UsernamePasswordAuthenticationToken(principal, null, principal.getAuthorities()));
    }

    private String generateRawToken() {
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String sha256Hex(String raw) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 không khả dụng", e);
        }
    }

    private static String truncate(String userAgent) {
        if (userAgent == null || userAgent.length() <= USER_AGENT_MAX_LENGTH) {
            return userAgent;
        }
        return userAgent.substring(0, USER_AGENT_MAX_LENGTH);
    }

    private record IssuedToken(String rawToken, RefreshToken entity) {}
}
