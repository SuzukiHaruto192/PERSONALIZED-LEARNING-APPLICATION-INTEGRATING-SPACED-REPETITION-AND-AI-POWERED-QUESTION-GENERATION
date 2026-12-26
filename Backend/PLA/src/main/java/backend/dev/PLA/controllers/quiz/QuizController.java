package backend.dev.PLA.controllers.quiz;

import backend.dev.PLA.dto.request.Quiz.QuizRequest;
import backend.dev.PLA.dto.request.Quiz.QuizSearchRequest;
import backend.dev.PLA.dto.response.ApiResponse;
import backend.dev.PLA.dto.response.PageResponse;
import backend.dev.PLA.dto.response.quiz.QuizResponse;
import backend.dev.PLA.security.CustomUserDetail;
import backend.dev.PLA.services.ai.generation.AIGenerativeService;
import backend.dev.PLA.services.quiz.QuizService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/quizzes")
@Tag(name = "Quiz", description = "API quiz của user hiện tại: tạo bằng AI (kèm passages, câu hỏi, đáp án), xem, xoá")
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class QuizController {
    static final String REQUEST_EXAMPLE = """
            {
              "title": "Present Simple - Daily routines",
              "description": "Luyện thì hiện tại đơn qua chủ đề sinh hoạt hằng ngày",
              "skillId": 1,
              "topicId": 12,
              "customTopic": null,
              "formatId": 3,
              "questionCount": 20,
              "difficulty": 3
            }
            """;

    static final String DETAIL_RESPONSE_EXAMPLE = """
            {
              "code": 1000,
              "data": {
                "id": 1,
                "title": "Present Simple - Daily routines",
                "description": "Luyện thì hiện tại đơn qua chủ đề sinh hoạt hằng ngày",
                "skill": { "id": 2, "name": "Reading" },
                "topic": { "id": 12, "name": "Sinh hoạt hằng ngày" },
                "customTopic": null,
                "format": { "id": 5, "name": "Email" },
                "difficulty": 2,
                "status": "READY",
                "createdBy": 7,
                "createdAt": "2026-11-10T08:00:00Z",
                "questionCount": 3,
                "passages": [
                  {
                    "id": 7,
                    "quizId": 1,
                    "position": 1,
                    "content": "Tom gets up at 6 a.m. every day. He ...",
                    "audioUrl": null,
                    "questionCount": 3
                  }
                ],
                "questions": [
                  {
                    "id": 15,
                    "quizId": 1,
                    "passageId": 7,
                    "position": 1,
                    "type": "SINGLE_CHOICE",
                    "content": "What time does Tom get up?",
                    "options": [
                      { "id": 31, "questionId": 15, "position": 1, "content": "6 a.m." },
                      { "id": 32, "questionId": 15, "position": 2, "content": "7 a.m." }
                    ]
                  }
                ]
              },
              "timestamp": "2026-11-10T08:00:00Z"
            }
            """;

    static final String GENERATING_RESPONSE_EXAMPLE = """
            {
              "code": 1000,
              "data": {
                "id": 1,
                "title": "Present Simple - Daily routines",
                "description": "Luyện thì hiện tại đơn qua chủ đề sinh hoạt hằng ngày",
                "skill": { "id": 2, "name": "Reading" },
                "topic": { "id": 12, "name": "Sinh hoạt hằng ngày" },
                "customTopic": null,
                "format": { "id": 5, "name": "Email" },
                "difficulty": 2,
                "status": "GENERATING",
                "createdBy": 7,
                "createdAt": "2026-11-10T08:00:00Z",
                "questionCount": 0
              },
              "timestamp": "2026-11-10T08:00:00Z"
            }
            """;

    static final String BODY_BAD_REQUEST_DESCRIPTION = """
            Có 2 dạng lỗi 400:

            1. Sai validation của body: code = 1006 (INVALID_INPUT). Đọc map `errors` (key = field, \
            value = tên ErrorCode, mỗi field chỉ giữ lỗi đầu tiên):
            - title: QUIZ_TITLE_BLANK, QUIZ_TITLE_SIZE (key titleSizeValid, quá 200 ký tự sau trim)
            - skillId: SKILL_BLANK
            - customTopic: CUSTOM_TOPIC_SIZE, CUSTOM_TOPIC_INVALID (chuỗi vô nghĩa: dưới 2 ký tự, không có chữ cái,             ký tự lặp ≥ 4 lần, chứa URL, chữ cái < 50%, cụm ≥ 6 chữ cái không nguyên âm)
            - questionCount: QUIZ_QUESTION_COUNT_BLANK, QUIZ_QUESTION_COUNT_OUT_OF_RANGE (ngoài 20-40)
            - difficulty: QUIZ_DIFFICULTY_BLANK, QUIZ_DIFFICULTY_OUT_OF_RANGE (ngoài 1-5)
            - exactlyOneTopic: QUIZ_TOPIC_EXACTLY_ONE (có cả hoặc thiếu cả topicId và customTopic)

            2. Lỗi nghiệp vụ: không có `errors`, phân biệt bằng `code`:
            - 1071 QUIZ_SKILL_INVALID: skill không tồn tại
            - 1072 QUIZ_SKILL_TOPIC_MISMATCH: cặp (skillId, topicId) không có trong skill_topics
            - 1073 QUIZ_FORMAT_INVALID: format không tồn tại hoặc không thuộc skill
            - 1142 CUSTOM_TOPIC_INVALID: AI đánh giá customTopic không phù hợp (vô nghĩa, 18+, bạo lực, thù ghét,             phạm pháp, ra lệnh cho AI); message có thể kèm lý do. Dịch vụ AI lỗi thì bỏ qua bước này.

            Body không phải JSON hợp lệ hoặc sai kiểu field: code = 1060 (MALFORMED_REQUEST_BODY).
            """;

    static final String BODY_VALIDATION_ERROR_EXAMPLE = """
            {
              "code": 1006,
              "message": "Dữ liệu đầu vào không hợp lệ",
              "errors": {
                "title": "QUIZ_TITLE_BLANK",
                "questionCount": "QUIZ_QUESTION_COUNT_OUT_OF_RANGE",
                "exactlyOneTopic": "QUIZ_TOPIC_EXACTLY_ONE"
              },
              "path": "/api/v1/quizzes",
              "timestamp": "2026-11-10T08:00:00Z"
            }
            """;

    static final String BUSINESS_ERROR_EXAMPLE = """
            {
              "code": 1072,
              "message": "Topic không thuộc skill đã chọn",
              "path": "/api/v1/quizzes",
              "timestamp": "2026-11-10T08:00:00Z"
            }
            """;

    static final String SEARCH_BAD_REQUEST_DESCRIPTION = """
            Có 2 dạng lỗi 400:

            1. Sai query param: code = 1006 (INVALID_INPUT). Đọc map `errors`:
            - page: PAGE_INVALID (page < 0)
            - size: PAGE_SIZE_INVALID (ngoài 1-100)
            - difficulty: QUIZ_DIFFICULTY_OUT_OF_RANGE
            - status, skillId, ...: sai kiểu (vd status=ABC) thì value là thông báo lỗi chuyển kiểu

            2. sort sai định dạng hoặc field không được phép: code = 1076 (QUIZ_SORT_INVALID), không có `errors`.
            """;

    static final String SEARCH_VALIDATION_ERROR_EXAMPLE = """
            {
              "code": 1006,
              "message": "Dữ liệu đầu vào không hợp lệ",
              "errors": { "size": "PAGE_SIZE_INVALID", "page": "PAGE_INVALID" },
              "path": "/api/v1/quizzes",
              "timestamp": "2026-11-10T08:00:00Z"
            }
            """;

    static final String SORT_ERROR_EXAMPLE = """
            {
              "code": 1076,
              "message": "sort không hợp lệ, dạng field,asc|desc với field là createdAt, title, difficulty",
              "path": "/api/v1/quizzes",
              "timestamp": "2026-11-10T08:00:00Z"
            }
            """;

    QuizService quizService;
    AIGenerativeService aiGenerativeService;

    @PostMapping
    @Operation(
            summary = "Tạo quiz bằng AI (chạy nền, client polling)",
            description =
                    "Kiểm tra request, tạo quiz rỗng status GENERATING rồi trả ngay 202 kèm quiz đó (có id, chưa có"
                            + " passages / questions). Gemini sinh passages, câu hỏi và đáp án ở nền theo skill /"
                            + " topic / format, cá nhân hoá theo trình độ (users.current_score) và độ nhớ"
                            + " (user_topic_progress). difficulty (1-5, bắt buộc) là mức người dùng chọn, server chỉnh"
                            + " ±1 theo current_score và ±1 theo FSRS, kẹp trong 1-5.\n\n"
                            + "Client polling GET /api/v1/quizzes/{id} (khoảng 2-3 giây/lần) tới khi status là:\n"
                            + "- READY: đã có đủ passages, questions, options (ẩn đáp án), làm bài được.\n"
                            + "- FAILED: AI trả sai định dạng sau nhiều lần thử, không gọi được Gemini, hoặc quá"
                            + " thời gian sinh. Quiz không có nội dung, user xoá được rồi tạo lại.\n"
                            + "Trong lúc GENERATING không sửa, xoá hay làm bài được (409).\n\n"
                            + "Mỗi user chỉ có một quiz GENERATING tại một thời điểm: tạo tiếp khi quiz trước"
                            + " chưa xong trả 429 QUIZ_GENERATION_IN_PROGRESS.",
            requestBody =
                    @io.swagger.v3.oas.annotations.parameters.RequestBody(
                            content = @Content(examples = @ExampleObject(value = REQUEST_EXAMPLE))),
            responses = {
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "202",
                        content = @Content(examples = @ExampleObject(value = GENERATING_RESPONSE_EXAMPLE))),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "400",
                        description = BODY_BAD_REQUEST_DESCRIPTION,
                        content =
                                @Content(
                                        examples = {
                                            @ExampleObject(
                                                    name = "Sai validation",
                                                    value = BODY_VALIDATION_ERROR_EXAMPLE),
                                            @ExampleObject(name = "Lỗi nghiệp vụ", value = BUSINESS_ERROR_EXAMPLE)
                                        })),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "429",
                        description = "QUIZ_GENERATION_IN_PROGRESS: user đang có một quiz GENERATING, đợi quiz đó"
                                + " READY / FAILED rồi tạo tiếp"),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "503",
                        description = "AI_SERVICE_BUSY: đang có quá nhiều quiz chờ sinh, không tạo quiz nào")
            })
    public ResponseEntity<ApiResponse<QuizResponse>> createQuiz(
            @AuthenticationPrincipal CustomUserDetail userDetail, @Validated @RequestBody QuizRequest request) {
        return ResponseEntity.status(HttpStatus.ACCEPTED)
                .body(ApiResponse.success(aiGenerativeService.generateQuizByAI(request, userDetail.getId())));
    }

    @GetMapping
    @Operation(
            summary = "Danh sách quiz của tôi",
            description = "Phân trang + lọc. keyword tìm trong title, không phân biệt hoa thường. "
                    + "sort dạng field,asc|desc với field là createdAt, title, difficulty.",
            responses = {
                @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200"),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "400",
                        description = SEARCH_BAD_REQUEST_DESCRIPTION,
                        content =
                                @Content(
                                        examples = {
                                            @ExampleObject(
                                                    name = "Sai query param",
                                                    value = SEARCH_VALIDATION_ERROR_EXAMPLE),
                                            @ExampleObject(name = "Sai sort", value = SORT_ERROR_EXAMPLE)
                                        }))
            })
    public ResponseEntity<ApiResponse<PageResponse<QuizResponse>>> getQuizzes(
            @AuthenticationPrincipal CustomUserDetail userDetail,
            @ParameterObject @Validated @ModelAttribute QuizSearchRequest request) {
        return ResponseEntity.ok(ApiResponse.success(quizService.getMyQuizzes(userDetail.getId(), request)));
    }

    @GetMapping("/system")
    @Operation(
            summary = "Danh sách quiz hệ thống",
            description = "Quiz dùng chung (không thuộc user nào), user nào cũng xem và làm bài được. "
                    + "Phân trang + lọc giống GET /api/v1/quizzes.",
            responses = {
                @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200"),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "400",
                        description = SEARCH_BAD_REQUEST_DESCRIPTION,
                        content =
                                @Content(
                                        examples = {
                                            @ExampleObject(
                                                    name = "Sai query param",
                                                    value = SEARCH_VALIDATION_ERROR_EXAMPLE),
                                            @ExampleObject(name = "Sai sort", value = SORT_ERROR_EXAMPLE)
                                        }))
            })
    public ResponseEntity<ApiResponse<PageResponse<QuizResponse>>> getSystemQuizzes(
            @ParameterObject @Validated @ModelAttribute QuizSearchRequest request) {
        return ResponseEntity.ok(ApiResponse.success(quizService.getSystemQuizzes(request)));
    }

    @GetMapping("/{id}")
    @Operation(
            summary = "Chi tiết quiz",
            description = "Kèm mảng passages và questions (mỗi câu kèm options) sắp theo position. "
                    + "Dùng để polling sau khi tạo quiz bằng AI: status GENERATING → READY / FAILED. "
                    + "Luôn ẩn đáp án: không có correctText, explanation, isComplete, grammarTopic của câu hỏi và "
                    + "isCorrect của option. Đáp án chỉ xem được trong response nộp bài và lịch sử lượt làm. "
                    + "Xem được quiz của mình và quiz hệ thống; quiz không tồn tại hoặc của user khác đều trả 404.",
            responses = {
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "200",
                        content = @Content(examples = @ExampleObject(value = DETAIL_RESPONSE_EXAMPLE))),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "404",
                        description = "QUIZ_NOT_FOUND (cả quiz của user khác)")
            })
    public ResponseEntity<ApiResponse<QuizResponse>> getQuiz(
            @AuthenticationPrincipal CustomUserDetail userDetail, @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(quizService.getQuiz(userDetail.getId(), id)));
    }

    @DeleteMapping("/{id}")
    @Operation(
            summary = "Xoá quiz",
            description = "Xoá quiz kèm câu hỏi, đáp án, passage (flashcard tham chiếu passage được giữ lại). "
                    + "Chỉ người tạo được xoá; quiz hệ thống chỉ ADMIN được xoá.",
            responses = {
                @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "204"),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "403",
                        description = "Quiz hệ thống, user không phải ADMIN"),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "404",
                        description = "QUIZ_NOT_FOUND (cả quiz của user khác)"),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "409",
                        description = "QUIZ_HAS_ATTEMPTS / QUIZ_GENERATING")
            })
    public ResponseEntity<Void> deleteQuiz(
            @AuthenticationPrincipal CustomUserDetail userDetail, @PathVariable Long id) {
        quizService.deleteQuiz(userDetail.getId(), id);
        return ResponseEntity.noContent().build();
    }
}
