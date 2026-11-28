package backend.dev.PLA.services.quiz;

import backend.dev.PLA.entities.quiz.Quiz;
import backend.dev.PLA.enums.QuizStatus;
import backend.dev.PLA.enums.Role;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.repositories.quiz.QuizRepository;
import backend.dev.PLA.repositories.user.UserRepository;
import java.util.Objects;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springframework.stereotype.Service;

/**
 * Kiểm tra quyền trên quiz, dùng chung cho quiz và các bảng con (passages, questions, options).
 *
 * <p>Quiz hệ thống (created_by = null) là quiz dùng chung: mọi user xem và làm bài được, chỉ ADMIN được sửa / xoá.
 * Quiz của user chỉ người tạo xem, làm bài, sửa, xoá được.
 */
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class QuizAccessService {
    QuizRepository quizRepository;
    UserRepository userRepository;

    /** Quiz tồn tại và user xem được (người tạo, hoặc quiz hệ thống); không thì 404. */
    public Quiz findViewableQuiz(Long userId, Long quizId) {
        Quiz quiz = quizRepository.findById(quizId).orElseThrow(() -> new AppException(ErrorCode.QUIZ_NOT_FOUND));
        checkViewable(quiz, userId);
        return quiz;
    }

    /**
     * Quiz tồn tại và user xem được (404), user được sửa (403: người tạo, hoặc ADMIN với quiz hệ thống) và không đang
     * GENERATING (409). Khoá dòng tới hết transaction, nên phải gọi trong một transaction ghi.
     */
    public Quiz findWritableQuiz(Long userId, Long quizId) {
        Quiz quiz =
                quizRepository.findByIdForUpdate(quizId).orElseThrow(() -> new AppException(ErrorCode.QUIZ_NOT_FOUND));
        checkWritable(quiz, userId);
        if (quiz.getStatus() == QuizStatus.GENERATING) {
            throw new AppException(ErrorCode.QUIZ_GENERATING);
        }
        return quiz;
    }

    /**
     * Xem / làm bài: người tạo hoặc quiz hệ thống. Quiz của user khác trả 404 QUIZ_NOT_FOUND như không tồn tại (giống
     * deck, lượt làm bài), để không dò được id nào là quiz có thật.
     */
    public void checkViewable(Quiz quiz, Long userId) {
        if (!isOwner(quiz, userId) && !isSystemQuiz(quiz)) {
            throw new AppException(ErrorCode.QUIZ_NOT_FOUND);
        }
    }

    /**
     * Sửa / xoá: người tạo; quiz hệ thống chỉ ADMIN. Quiz của user khác trả 404 (như checkViewable); quiz hệ thống mà
     * không phải ADMIN trả 403 ACCESS_DENIED vì user vẫn xem được quiz đó.
     */
    public void checkWritable(Quiz quiz, Long userId) {
        if (isOwner(quiz, userId)) {
            return;
        }
        if (!isSystemQuiz(quiz)) {
            throw new AppException(ErrorCode.QUIZ_NOT_FOUND);
        }
        if (!isAdmin(userId)) {
            throw new AppException(ErrorCode.ACCESS_DENIED);
        }
    }

    public boolean isOwner(Quiz quiz, Long userId) {
        return quiz.getCreatedBy() != null && Objects.equals(quiz.getCreatedBy().getId(), userId);
    }

    public boolean isSystemQuiz(Quiz quiz) {
        return quiz.getCreatedBy() == null;
    }

    // Đọc role từ DB thay vì từ token: chỉ chạy khi ghi vào quiz hệ thống nên không tốn thêm query ở luồng thường
    private boolean isAdmin(Long userId) {
        return userRepository
                .findById(userId)
                .map(user -> user.getRole() == Role.ADMIN)
                .orElse(false);
    }
}
