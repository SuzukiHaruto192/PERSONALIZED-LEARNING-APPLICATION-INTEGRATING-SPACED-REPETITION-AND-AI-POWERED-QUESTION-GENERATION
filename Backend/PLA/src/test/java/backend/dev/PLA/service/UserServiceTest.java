package backend.dev.PLA.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import backend.dev.PLA.dto.request.auth.GoalRequest;
import backend.dev.PLA.dto.request.auth.InformationUserRequest;
import backend.dev.PLA.dto.request.flashcard.SignupRequest;
import backend.dev.PLA.dto.response.user.UserResponse;
import backend.dev.PLA.entities.user.User;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.mapper.UserMapper;
import backend.dev.PLA.repositories.user.UserRepository;
import backend.dev.PLA.security.CustomUserDetail;
import backend.dev.PLA.services.auth.RefreshTokenService;
import backend.dev.PLA.services.user.UserService;
import backend.dev.PLA.support.TestClocks;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class) // không cần @SpringBootTest
class UserServiceTest {

    @Mock
    private UserRepository userRepository; // MOCK: chạm DB

    @Spy
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(); // thật

    @Spy
    private final UserMapper userMapper = Mappers.getMapper(UserMapper.class); // thật

    @Mock
    private RefreshTokenService refreshTokenService; // đổi mật khẩu thì thu hồi refresh token

    private UserService userService;

    private SignupRequest signupRequest;
    private User user;
    private InformationUserRequest informationUserRequest;
    private CustomUserDetail customUserDetail;

    @BeforeEach
    void initData() {
        userService = new UserService(
                userRepository, passwordEncoder, userMapper, refreshTokenService, TestClocks.VN_MORNING);

        signupRequest = SignupRequest.builder()
                .password("Quang2006@")
                .email("Quang123@gmail.com")
                .phoneNumber("0706101617")
                .username("Quang123")
                .build();

        user = User.builder()
                .id(1L)
                .username("Quang123")
                .password(passwordEncoder.encode("OldPass1@"))
                .email("Quang123@gmail.com")
                .phoneNumber("0706101617")
                .build();

        informationUserRequest = InformationUserRequest.builder()
                .imageUrl("1234.com")
                .targetScore(new BigDecimal("7.5"))
                .password("Quang123@")
                .oldPassword("OldPass1@")
                .phoneNumber("0706101617")
                .build();
        customUserDetail = new CustomUserDetail(user);
    }

    @Test
    void createNewUser_success() {
        // GIVEN
        when(userRepository.saveAndFlush(any(User.class))).thenReturn(user);

        // WHEN
        UserResponse response = userService.createNewUser(signupRequest);

        // THEN
        assertEquals(1L, response.getId());
        assertEquals("Quang123", response.getUsername());

        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        User saved = captor.getValue();
        assertNotEquals("Quang2006@", saved.getPassword());
        assertTrue(passwordEncoder.matches("Quang2006@", saved.getPassword()));
        // email được chuẩn hoá về chữ thường trước khi lưu
        assertEquals("quang123@gmail.com", saved.getEmail());
        assertEquals("0706101617", saved.getPhoneNumber());
    }

    @Test
    void createNewUser_trimsAndLowercasesEmailAndPhone() {
        signupRequest.setEmail("  QUANG123@Gmail.COM ");
        signupRequest.setPhoneNumber(" 0706101617  ");
        when(userRepository.saveAndFlush(any(User.class))).thenReturn(user);

        userService.createNewUser(signupRequest);

        // kiểm tra trùng và lưu đều dùng giá trị đã chuẩn hoá
        verify(userRepository).existsByEmail("quang123@gmail.com");
        verify(userRepository).existsByPhoneNumber("0706101617");
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        assertEquals("quang123@gmail.com", captor.getValue().getEmail());
        assertEquals("0706101617", captor.getValue().getPhoneNumber());
    }

    @Test
    void createNewUser_usernameExisted_throws() {
        // GIVEN: username đã tồn tại
        when(userRepository.existsByUsername("Quang123")).thenReturn(true);

        // WHEN + THEN
        AppException ex = assertThrows(AppException.class, () -> userService.createNewUser(signupRequest));
        assertEquals(ErrorCode.USER_EXISTED, ex.getErrorCode());

        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void createNewUser_emailExisted_throws() {
        // email khác hoa thường với email đã có vẫn bị coi là trùng
        when(userRepository.existsByEmail("quang123@gmail.com")).thenReturn(true);

        AppException ex = assertThrows(AppException.class, () -> userService.createNewUser(signupRequest));
        assertEquals(ErrorCode.EMAIL_EXISTED, ex.getErrorCode());
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void createNewUser_phoneExisted_throws() {
        when(userRepository.existsByPhoneNumber("0706101617")).thenReturn(true);

        AppException ex = assertThrows(AppException.class, () -> userService.createNewUser(signupRequest));
        assertEquals(ErrorCode.PHONE_EXISTED, ex.getErrorCode());
        verify(userRepository, never()).saveAndFlush(any());
    }

    // 2 request cùng lúc: cả hai qua được bước kiểm tra, request sau bị UNIQUE của DB chặn khi flush
    @ParameterizedTest
    @CsvSource({
        "'Key (username)=(Quang123) already exists.', USER_EXISTED",
        "'Key (email)=(Quang123@gmail.com) already exists.', EMAIL_EXISTED",
        "'Key (phone_number)=(0706101617) already exists.', PHONE_EXISTED"
    })
    void createNewUser_concurrentDuplicate_mapsDbErrorToErrorCode(String dbMessage, ErrorCode expected) {
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate", new RuntimeException(dbMessage)));

        AppException ex = assertThrows(AppException.class, () -> userService.createNewUser(signupRequest));
        assertEquals(expected, ex.getErrorCode());
    }

    @Test
    void createNewUser_otherIntegrityError_isRethrown() {
        DataIntegrityViolationException error = new DataIntegrityViolationException(
                "check", new RuntimeException("new row violates check constraint \"chk_users_role\""));
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(error);

        assertSame(
                error,
                assertThrows(DataIntegrityViolationException.class, () -> userService.createNewUser(signupRequest)));
    }

    @Test
    void updateUser_success() {
        // GIVEN
        when(userRepository.findById(user.getId())).thenReturn(Optional.ofNullable(user));

        // WHEN
        userService.updateUser(1L, informationUserRequest);

        // THEN
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        User saved = captor.getValue();

        assertTrue(passwordEncoder.matches("Quang123@", saved.getPassword()));
        assertEquals("0706101617", saved.getPhoneNumber());
        assertEquals("1234.com", saved.getAvatarUrl());
        assertEquals(0, new BigDecimal("7.5").compareTo(saved.getTargetScore()));
        assertEquals(LocalDate.now(TestClocks.VN_MORNING), saved.getTargetSetAt());
        assertEquals("Quang123@gmail.com", saved.getEmail()); // request không có email → giữ nguyên
    }

    @Test
    void updateGoal_setsScoreDateAndSetAt() {
        LocalDate today = LocalDate.now(TestClocks.VN_MORNING);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(userRepository.saveAndFlush(user)).thenReturn(user);

        UserResponse response = userService.updateGoal(1L, new GoalRequest(new BigDecimal("8.0"), today));

        assertEquals(new BigDecimal("8.0"), response.getTargetScore());
        assertEquals(today, response.getTargetDate());
        assertEquals(today, response.getTargetSetAt());
    }

    @Test
    void updateGoal_unchanged_keepsSetAt() {
        LocalDate setAt = LocalDate.now(TestClocks.VN_MORNING).minusDays(9);
        user.setTargetScore(new BigDecimal("8.00"));
        user.setTargetSetAt(setAt);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(userRepository.saveAndFlush(user)).thenReturn(user);

        assertEquals(
                setAt,
                userService
                        .updateGoal(1L, new GoalRequest(new BigDecimal("8"), null))
                        .getTargetSetAt());
    }

    @Test
    void updateGoal_newDateInPast_throws_butKeepingOldPastDateIsAllowed() {
        LocalDate yesterday = LocalDate.now(TestClocks.VN_MORNING).minusDays(1);
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        GoalRequest request = new GoalRequest(new BigDecimal("8"), yesterday);

        AppException ex = assertThrows(AppException.class, () -> userService.updateGoal(1L, request));
        assertEquals(ErrorCode.TARGET_DATE_IN_PAST, ex.getErrorCode());
        verify(userRepository, never()).saveAndFlush(any());

        user.setTargetDate(yesterday);
        when(userRepository.saveAndFlush(user)).thenReturn(user);
        assertEquals(yesterday, userService.updateGoal(1L, request).getTargetDate());
    }

    @Test
    void updateUser_throwsUserNotFound() {
        // GIVEN
        when(userRepository.findById(1L)).thenReturn(Optional.empty());

        // WHEN + THEN
        AppException ex = assertThrows(AppException.class, () -> userService.updateUser(1L, informationUserRequest));
        assertEquals(ErrorCode.USER_NOT_FOUND, ex.getErrorCode());

        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void updateUser_emailOfAnotherUser_throwsEmailExisted() {
        informationUserRequest.setEmail("other@gmail.com");
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(userRepository.existsByEmailAndIdNot("other@gmail.com", 1L)).thenReturn(true);

        AppException ex = assertThrows(AppException.class, () -> userService.updateUser(1L, informationUserRequest));
        assertEquals(ErrorCode.EMAIL_EXISTED, ex.getErrorCode());
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void updateUser_phoneOfAnotherUser_throwsPhoneExisted() {
        informationUserRequest.setPhoneNumber("0999999999");
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(userRepository.existsByPhoneNumberAndIdNot("0999999999", 1L)).thenReturn(true);

        AppException ex = assertThrows(AppException.class, () -> userService.updateUser(1L, informationUserRequest));
        assertEquals(ErrorCode.PHONE_EXISTED, ex.getErrorCode());
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void updateUser_keepOwnEmailAndPhone_success() {
        // Gửi lại đúng email / SĐT của chính mình: chỉ so với tài khoản khác nên không bị coi là trùng
        informationUserRequest.setEmail("Quang123@gmail.com");
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));

        userService.updateUser(1L, informationUserRequest);

        verify(userRepository).existsByEmailAndIdNot("quang123@gmail.com", 1L);
        verify(userRepository).existsByPhoneNumberAndIdNot("0706101617", 1L);
        verify(userRepository).saveAndFlush(user);
        assertEquals("quang123@gmail.com", user.getEmail());
    }

    @Test
    void updateUser_trimsAndLowercasesEmailAndPhone() {
        informationUserRequest.setEmail("  New.Mail@GMAIL.com ");
        informationUserRequest.setPhoneNumber(" 0911222333 ");
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));

        userService.updateUser(1L, informationUserRequest);

        verify(userRepository).existsByEmailAndIdNot("new.mail@gmail.com", 1L);
        verify(userRepository).existsByPhoneNumberAndIdNot("0911222333", 1L);
        ArgumentCaptor<User> captor = ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        assertEquals("new.mail@gmail.com", captor.getValue().getEmail());
        assertEquals("0911222333", captor.getValue().getPhoneNumber());
    }

    @Test
    void updateUser_emailOfAnotherUserDifferentCase_throwsEmailExisted() {
        informationUserRequest.setEmail(" OTHER@gmail.com");
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(userRepository.existsByEmailAndIdNot("other@gmail.com", 1L)).thenReturn(true);

        AppException ex = assertThrows(AppException.class, () -> userService.updateUser(1L, informationUserRequest));
        assertEquals(ErrorCode.EMAIL_EXISTED, ex.getErrorCode());
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void getUser_success() {
        Long userId = customUserDetail.getId();
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));

        UserResponse response = userService.getUser(userId);

        assertAll(
                () -> assertEquals(user.getId(), response.getId()),
                () -> assertEquals(user.getUsername(), response.getUsername()),
                () -> assertEquals(user.getEmail(), response.getEmail()),
                () -> assertEquals(user.getPhoneNumber(), response.getPhoneNumber()),
                () -> assertEquals(user.getAvatarUrl(), response.getAvatarUrl()),
                () -> assertEquals(user.getCurrentScore(), response.getCurrentScore()));
        verify(userRepository).findById(userId);
    }

    @Test
    void getUser_notFound_throwsException() {
        Long userId = 1L;

        when(userRepository.findById(userId)).thenReturn(Optional.empty());

        AppException ex = assertThrows(AppException.class, () -> userService.getUser(userId));
        assertEquals(ErrorCode.USER_NOT_FOUND, ex.getErrorCode());
        verify(userRepository).findById(userId);
    }
}
