package backend.dev.PLA.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import backend.dev.PLA.entities.quiz.Quiz;
import backend.dev.PLA.entities.user.User;
import backend.dev.PLA.enums.QuizStatus;
import backend.dev.PLA.enums.Role;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.repositories.quiz.QuizRepository;
import backend.dev.PLA.repositories.user.UserRepository;
import backend.dev.PLA.services.quiz.QuizAccessService;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class QuizAccessServiceTest {
    static final long OWNER = 1L;
    static final long OTHER = 2L;
    static final long ADMIN = 3L;

    @Mock
    QuizRepository quizRepository;

    @Mock
    UserRepository userRepository;

    QuizAccessService service;

    Quiz ownQuiz;
    Quiz systemQuiz;

    @BeforeEach
    void init() {
        service = new QuizAccessService(quizRepository, userRepository);
        ownQuiz = Quiz.builder()
                .id(10L)
                .createdBy(User.builder().id(OWNER).build())
                .status(QuizStatus.READY)
                .build();
        systemQuiz = Quiz.builder().id(20L).status(QuizStatus.READY).build();
    }

    // ===================== Xem / làm bài =====================

    @Test
    void view_ownQuiz_ok_otherUsersQuiz_notFound() {
        assertDoesNotThrow(() -> service.checkViewable(ownQuiz, OWNER));
        // Quiz của user khác trả 404 như không tồn tại
        assertEquals(
                ErrorCode.QUIZ_NOT_FOUND,
                assertThrows(AppException.class, () -> service.checkViewable(ownQuiz, OTHER))
                        .getErrorCode());
    }

    @Test
    void view_systemQuiz_anyUser_ok() {
        assertDoesNotThrow(() -> service.checkViewable(systemQuiz, OWNER));
        assertDoesNotThrow(() -> service.checkViewable(systemQuiz, OTHER));
    }

    @Test
    void findViewableQuiz_systemQuiz_returnsQuiz() {
        when(quizRepository.findById(20L)).thenReturn(Optional.of(systemQuiz));

        assertSame(systemQuiz, service.findViewableQuiz(OTHER, 20L));
    }

    // ===================== Sửa / xoá =====================

    @Test
    void write_ownQuiz_ok_withoutLoadingRole() {
        assertDoesNotThrow(() -> service.checkWritable(ownQuiz, OWNER));
        verify(userRepository, never()).findById(anyLong());
    }

    @Test
    void write_otherUsersQuiz_notFoundEvenForAdmin() {
        // Quiz của user khác: admin cũng không sửa được (chỉ quiz hệ thống mới dành cho admin), trả 404 như không tồn
        // tại
        assertEquals(
                ErrorCode.QUIZ_NOT_FOUND,
                assertThrows(AppException.class, () -> service.checkWritable(ownQuiz, ADMIN))
                        .getErrorCode());
        assertEquals(
                ErrorCode.QUIZ_NOT_FOUND,
                assertThrows(AppException.class, () -> service.checkWritable(ownQuiz, OTHER))
                        .getErrorCode());
        verify(userRepository, never()).findById(anyLong());
    }

    @Test
    void write_systemQuiz_adminOnly() {
        when(userRepository.findById(ADMIN))
                .thenReturn(
                        Optional.of(User.builder().id(ADMIN).role(Role.ADMIN).build()));
        when(userRepository.findById(OTHER))
                .thenReturn(Optional.of(User.builder().id(OTHER).role(Role.USER).build()));

        assertDoesNotThrow(() -> service.checkWritable(systemQuiz, ADMIN));
        assertEquals(
                ErrorCode.ACCESS_DENIED,
                assertThrows(AppException.class, () -> service.checkWritable(systemQuiz, OTHER))
                        .getErrorCode());
    }

    @Test
    void write_systemQuiz_userNotFound_denied() {
        when(userRepository.findById(99L)).thenReturn(Optional.empty());

        assertEquals(
                ErrorCode.ACCESS_DENIED,
                assertThrows(AppException.class, () -> service.checkWritable(systemQuiz, 99L))
                        .getErrorCode());
    }

    @Test
    void findWritableQuiz_systemQuizGenerating_adminGetsQuizGenerating() {
        systemQuiz.setStatus(QuizStatus.GENERATING);
        when(quizRepository.findByIdForUpdate(20L)).thenReturn(Optional.of(systemQuiz));
        when(userRepository.findById(ADMIN))
                .thenReturn(
                        Optional.of(User.builder().id(ADMIN).role(Role.ADMIN).build()));

        assertEquals(
                ErrorCode.QUIZ_GENERATING,
                assertThrows(AppException.class, () -> service.findWritableQuiz(ADMIN, 20L))
                        .getErrorCode());
    }
}
