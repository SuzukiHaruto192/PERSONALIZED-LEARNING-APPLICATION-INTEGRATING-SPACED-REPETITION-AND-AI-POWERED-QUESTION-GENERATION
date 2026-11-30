package backend.dev.PLA.services.user;

import backend.dev.PLA.dto.request.auth.InformationUserRequest;
import backend.dev.PLA.dto.request.flashcard.SignupRequest;
import backend.dev.PLA.dto.response.user.UserResponse;
import backend.dev.PLA.entities.auth.RefreshToken;
import backend.dev.PLA.entities.user.User;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.mapper.UserMapper;
import backend.dev.PLA.repositories.user.UserRepository;
import java.util.Locale;

import backend.dev.PLA.services.auth.RefreshTokenService;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class UserService {
    UserRepository userRepository;
    PasswordEncoder passwordEncoder;
    UserMapper userMapper;
    RefreshTokenService refreshTokenService;

    @Transactional(rollbackFor = Exception.class)
    public UserResponse createNewUser(SignupRequest signupRequest) {
        if (userRepository.existsByUsername(signupRequest.getUsername())) {
            throw new AppException(ErrorCode.USER_EXISTED);
        }
        if (userRepository.existsByEmail(normalize(signupRequest.getEmail()))) {
            throw new AppException(ErrorCode.EMAIL_EXISTED);
        }
        if (userRepository.existsByPhoneNumber(normalize(signupRequest.getPhoneNumber()))) {
            throw new AppException(ErrorCode.PHONE_EXISTED);
        }

        User user = User.builder()
                .username(signupRequest.getUsername())
                .password(passwordEncoder.encode(signupRequest.getPassword()))
                .email(normalize(signupRequest.getEmail()))
                .phoneNumber(normalize(signupRequest.getPhoneNumber()))
                .build();
        return userMapper.toResponse(saveUser(user));
    }

    @Transactional(rollbackFor = Exception.class)
    public void updateUser(Long userId, InformationUserRequest informationUserRequest) {
        User currentUser =
                userRepository.findById(userId).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));

        String newPassword = informationUserRequest.getPassword();
        if (newPassword != null && !newPassword.isBlank()) {
            String oldPassword = informationUserRequest.getOldPassword();
            if (oldPassword == null || oldPassword.isBlank()) {
                throw new AppException(ErrorCode.OLD_PASSWORD_REQUIRED);
            }
            if (!passwordEncoder.matches(oldPassword, currentUser.getPassword())) {
                throw new AppException(ErrorCode.OLD_PASSWORD_INCORRECT);
            }
            if (passwordEncoder.matches(newPassword, currentUser.getPassword())) {
                throw new AppException(ErrorCode.NEW_PASSWORD_SAME_AS_OLD);
            }
            currentUser.setPassword(passwordEncoder.encode(newPassword));
            refreshTokenService.revokeFamilyByUserId(currentUser.getId());
        }
        String newEmail = normalize(informationUserRequest.getEmail());
        if (newEmail != null && !newEmail.isBlank()) {
            if (userRepository.existsByEmailAndIdNot(newEmail, userId)) {
                throw new AppException(ErrorCode.EMAIL_EXISTED);
            }
            currentUser.setEmail(newEmail);
        }
        String newPhone = normalize(informationUserRequest.getPhoneNumber());
        if (newPhone != null && !newPhone.isBlank()) {
            if (userRepository.existsByPhoneNumberAndIdNot(newPhone, userId)) {
                throw new AppException(ErrorCode.PHONE_EXISTED);
            }
            currentUser.setPhoneNumber(newPhone);
        }
        if (informationUserRequest.getImageUrl() != null
                && !informationUserRequest.getImageUrl().isBlank()) {
            currentUser.setAvatarUrl(informationUserRequest.getImageUrl());
        }
        if (informationUserRequest.getCurrentScore() != null) {
            currentUser.setCurrentScore(informationUserRequest.getCurrentScore());
        }
        if (informationUserRequest.getTargetScore() != null) {
            currentUser.setTargetScore(informationUserRequest.getTargetScore());
        }

        saveUser(currentUser);


    }

    /**
     * Lưu và flush ngay để lỗi UNIQUE (2 request trùng username / email / SĐT cùng lúc lọt qua bước kiểm tra) ném ra
     * tại đây thay vì lúc commit, rồi đổi thành ErrorCode trùng tương ứng thay vì trả 500.
     */
    private User saveUser(User user) {
        try {
            return userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw new AppException(duplicateErrorOf(e));
        }
    }

    /**
     * Xác định cột bị trùng từ thông báo của Postgres, vd: Key (email)=(a@b.com) already exists. Lỗi ràng buộc khác
     * (không phải trùng username / email / SĐT) thì ném lại nguyên bản.
     */
    private static ErrorCode duplicateErrorOf(DataIntegrityViolationException e) {
        String message = String.valueOf(e.getMostSpecificCause().getMessage());
        if (message.contains("(username)")) {
            return ErrorCode.USER_EXISTED;
        }
        if (message.contains("(email)")) {
            return ErrorCode.EMAIL_EXISTED;
        }
        if (message.contains("(phone_number)")) {
            return ErrorCode.PHONE_EXISTED;
        }
        throw e;
    }

    @Transactional(readOnly = true)
    public UserResponse getUser(Long userId) {
        User currentUser =
                userRepository.findById(userId).orElseThrow(() -> new AppException(ErrorCode.USER_NOT_FOUND));
        return userMapper.toResponse(currentUser);
    }

    private String normalize(String value) {
        if (value == null) {
            return null;
        }
        return value.trim().toLowerCase(Locale.ROOT);
    }
}
