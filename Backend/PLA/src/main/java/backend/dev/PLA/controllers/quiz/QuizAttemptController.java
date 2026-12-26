package backend.dev.PLA.controllers.quiz;

import backend.dev.PLA.dto.request.Quiz.AttemptRequest;
import backend.dev.PLA.dto.request.Quiz.AttemptSearchRequest;
import backend.dev.PLA.dto.request.Quiz.DraftAttemptRequest;
import backend.dev.PLA.dto.request.Quiz.RecentAttemptRequest;
import backend.dev.PLA.dto.response.ApiResponse;
import backend.dev.PLA.dto.response.PageResponse;
import backend.dev.PLA.dto.response.quiz.AttemptResponse;
import backend.dev.PLA.dto.response.quiz.QuizAttemptHistoryResponse;
import backend.dev.PLA.security.CustomUserDetail;
import backend.dev.PLA.services.quiz.QuizAttemptService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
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
@Tag(name = "Quiz attempt", description = "API lịch sử làm bài quiz của user hiện tại")
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class QuizAttemptController {
    static final String SUBMIT_REQUEST_EXAMPLE = """
            {
              "answers": [
                { "questionId": 15, "optionId": 31 },
                { "questionId": 16, "answerText": "goes" },
                { "questionId": 17 }
              ]
            }
            """;

    static final String ATTEMPT_DETAIL_RESPONSE_EXAMPLE = """
            {
              "code": 1000,
              "data": {
                "id": 3,
                "quiz": { "id": 1, "name": "Present Simple - Daily routines" },
                "skill": { "id": 2, "code": "READING", "name": "Reading" },
                "topic": { "id": 5, "name": "Thói quen hằng ngày" },
                "customTopic": null,
                "startedAt": "2026-11-18T08:00:00Z",
                "submittedAt": "2026-11-18T08:12:30Z",
                "correctCount": 2,
                "totalQuestions": 3,
                "score": 6.7,
                "passages": [
                  {
                    "id": 7, "position": 1, "content": "Every morning, Anna goes to school by bus...",
                    "audioUrl": null, "questionCount": 2,
                    "questions": [
                      {
                        "question": {
                          "id": 15, "position": 1, "type": "SINGLE_CHOICE",
                          "content": "She ___ to school every day.", "correctText": null,
                          "explanation": "Chủ ngữ ngôi thứ 3 số ít nên động từ thêm -es",
                          "options": [
                            { "id": 30, "position": 1, "content": "go", "isCorrect": false },
                            { "id": 31, "position": 2, "content": "goes", "isCorrect": true }
                          ],
                          "isComplete": true
                        },
                        "answer": { "attemptId": 3, "questionId": 15, "selectedOptionId": 31, "answerText": null, "isCorrect": true }
                      },
                      {
                        "question": {
                          "id": 16, "position": 2, "type": "FILL_BLANK",
                          "content": "He ___ (go) home at 6.", "correctText": "goes", "options": [], "isComplete": true
                        },
                        "answer": { "attemptId": 3, "questionId": 16, "selectedOptionId": null, "answerText": "goes", "isCorrect": true }
                      }
                    ]
                  },
                  {
                    "id": 8, "position": 2, "content": "Transcript của đoạn nghe", "audioUrl": "https://example.com/a.mp3",
                    "questionCount": 1,
                    "questions": [
                      {
                        "question": {
                          "id": 17, "position": 3, "type": "SINGLE_CHOICE", "content": "They ___ coffee.",
                          "options": [
                            { "id": 34, "position": 1, "content": "drinks", "isCorrect": false },
                            { "id": 35, "position": 2, "content": "drink", "isCorrect": true }
                          ],
                          "isComplete": true
                        },
                        "answer": null
                      }
                    ]
                  }
                ]
              },
              "timestamp": "2026-11-18T08:00:00Z"
            }
            """;

    static final String START_RESPONSE_EXAMPLE = """
            {
              "code": 1000,
              "data": {
                "id": 3,
                "quiz": { "id": 1, "name": "Present Simple - Daily routines" },
                "skill": { "id": 2, "code": "READING", "name": "Reading" },
                "topic": { "id": 5, "name": "Thói quen hằng ngày" },
                "customTopic": null,
                "startedAt": "2026-11-18T08:00:00Z",
                "submittedAt": null,
                "correctCount": null,
                "totalQuestions": 3,
                "score": null,
                "draftAnswers": []
              },
              "timestamp": "2026-11-18T08:00:00Z"
            }
            """;

    static final String SUBMIT_BAD_REQUEST_DESCRIPTION = """
            Có 2 dạng lỗi 400:

            1. Sai validation của body: code = 1006 (INVALID_INPUT). Đọc map `errors`:
            - answers: ATTEMPT_ANSWERS_EMPTY
            - answers[i].questionId: ATTEMPT_QUESTION_ID_BLANK
            - answers[i].answerText: ATTEMPT_ANSWER_TEXT_SIZE

            2. Lỗi nghiệp vụ: không có `errors`, phân biệt bằng `code`:
            - 1108 ATTEMPT_QUESTION_NOT_IN_QUIZ: questionId không thuộc quiz
            - 1109 ATTEMPT_QUESTION_DUPLICATED: một câu được trả lời 2 lần
            - 1110 ATTEMPT_OPTION_NOT_IN_QUESTION: optionId không thuộc câu hỏi
            - 1111 ATTEMPT_ANSWER_TYPE_MISMATCH: SINGLE_CHOICE gửi answerText hoặc FILL_BLANK / ESSAY gửi optionId
            """;

    static final String DRAFT_RESPONSE_EXAMPLE = """
            {
              "code": 1000,
              "data": {
                "id": 3,
                "quiz": { "id": 1, "name": "Present Simple - Daily routines" },
                "skill": { "id": 2, "code": "READING", "name": "Reading" },
                "topic": { "id": 5, "name": "Thói quen hằng ngày" },
                "customTopic": null,
                "startedAt": "2026-11-18T08:00:00Z",
                "submittedAt": null,
                "correctCount": null,
                "totalQuestions": 3,
                "score": null,
                "draftAnswers": [
                  { "questionId": 15, "optionId": 31, "answerText": null },
                  { "questionId": 16, "optionId": null, "answerText": "goes" }
                ]
              },
              "timestamp": "2026-11-18T08:05:00Z"
            }
            """;

    static final String DRAFT_BAD_REQUEST_DESCRIPTION = """
            Có 2 dạng lỗi 400:

            1. Sai validation của body: code = 1006 (INVALID_INPUT). Đọc map `errors`:
            - answers[i].questionId: ATTEMPT_QUESTION_ID_BLANK
            - answers[i].answerText: ATTEMPT_ANSWER_TEXT_SIZE

            2. Lỗi nghiệp vụ: không có `errors`, phân biệt bằng `code`:
            - 1108 ATTEMPT_QUESTION_NOT_IN_QUIZ: questionId không thuộc quiz
            - 1109 ATTEMPT_QUESTION_DUPLICATED: một câu xuất hiện 2 lần
            - 1110 ATTEMPT_OPTION_NOT_IN_QUESTION: optionId không thuộc câu hỏi
            - 1111 ATTEMPT_ANSWER_TYPE_MISMATCH: SINGLE_CHOICE gửi answerText hoặc FILL_BLANK / ESSAY gửi optionId
            """;

    QuizAttemptService quizAttemptService;

    @GetMapping("/attempts")
    @Operation(
            summary = "Tất cả lịch sử làm bài của tôi",
            description =
                    "Phân trang, lượt nộp mới nhất trước. Mỗi lượt chỉ gồm thông tin tổng quát (không có answers); "
                            + "xem chi tiết từng câu qua GET /api/v1/quizzes/attempts/{attemptId}. Lấy theo số ngày gần "
                            + "nhất (không phân trang) dùng GET /api/v1/quizzes/attempts/recent.",
            responses = {
                @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200"),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "400",
                        description = "code 1006, errors.page = PAGE_INVALID / errors.size = PAGE_SIZE_INVALID")
            })
    public ResponseEntity<ApiResponse<PageResponse<AttemptResponse>>> getMyAttempts(
            @AuthenticationPrincipal CustomUserDetail userDetail,
            @ParameterObject @Validated @ModelAttribute AttemptSearchRequest request) {
        return ResponseEntity.ok(ApiResponse.success(quizAttemptService.getMyAttempts(userDetail.getId(), request)));
    }

    @GetMapping("/attempts/in-progress")
    @Operation(
            summary = "Các lượt đang làm dở của tôi",
            description = "Lượt đã bắt đầu nhưng chưa nộp, mới bắt đầu trước, không phân trang. Mỗi lượt gồm thông tin "
                    + "tổng quát (quiz, skill, topic, startedAt, totalQuestions) và draftAnswers (nháp đã lưu, [] nếu "
                    + "chưa có) để hiện số câu đã làm. Làm tiếp bằng POST /api/v1/quizzes/{quizId}/attempts: server trả "
                    + "lại đúng lượt này kèm nháp. Lượt bỏ dở quá ATTEMPT_ABANDON_AFTER_DAYS ngày bị xoá tự động.",
            responses = {@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200")})
    public ResponseEntity<ApiResponse<List<AttemptResponse>>> getInProgressAttempts(
            @AuthenticationPrincipal CustomUserDetail userDetail) {
        return ResponseEntity.ok(ApiResponse.success(quizAttemptService.getInProgressAttempts(userDetail.getId())));
    }

    @GetMapping("/attempts/recent")
    @Operation(
            summary = "Lịch sử làm bài của tôi trong N ngày gần nhất",
            description =
                    "Các lượt đã nộp trong `days` ngày lịch gần nhất, tính cả hôm nay theo múi giờ app (mặc định 90, "
                            + "tối đa 90; vd days=30 lấy từ 0h của ngày hôm nay - 29), "
                            + "không phân trang, lượt nộp mới nhất trước. Mỗi lượt chỉ gồm thông tin tổng quát "
                            + "(không có answers); xem chi tiết từng câu qua GET /api/v1/quizzes/attempts/{attemptId}.",
            responses = {
                @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200"),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "400",
                        description =
                                "code 1006, errors.days = ATTEMPT_DAYS_INVALID (days ngoài 1..90) hoặc days sai kiểu")
            })
    public ResponseEntity<ApiResponse<List<AttemptResponse>>> getRecentAttempts(
            @AuthenticationPrincipal CustomUserDetail userDetail,
            @ParameterObject @Validated @ModelAttribute RecentAttemptRequest request) {
        return ResponseEntity.ok(
                ApiResponse.success(quizAttemptService.getRecentAttempts(userDetail.getId(), request)));
    }

    @GetMapping("/attempts/{attemptId}")
    @Operation(
            summary = "Chi tiết một lượt làm bài của tôi",
            description = "Lượt đã nộp: trả thông tin tổng quát kèm passages[] sắp theo position (luôn có content, "
                    + "kể cả transcript của passage Listening); mỗi passage có questions[] = cặp { question (kèm "
                    + "options và đáp án đúng), answer } cho các câu thuộc passage, sắp theo position; answer = null "
                    + "là câu chưa trả lời. Không có questions[] phẳng ở cấp ngoài. Lượt chưa nộp trả lỗi 409 "
                    + "ATTEMPT_NOT_SUBMITTED.",
            responses = {
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "200",
                        content = @Content(examples = @ExampleObject(value = ATTEMPT_DETAIL_RESPONSE_EXAMPLE))),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "404",
                        description =
                                "ATTEMPT_NOT_FOUND (code 1133): không có lượt này hoặc lượt của user khác; QUIZ_NOT_FOUND: không còn quyền xem quiz"),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "409",
                        description = "ATTEMPT_NOT_SUBMITTED (code 1140): lượt làm chưa nộp")
            })
    public ResponseEntity<ApiResponse<AttemptResponse>> getAttempt(
            @AuthenticationPrincipal CustomUserDetail userDetail, @PathVariable Long attemptId) {
        return ResponseEntity.ok(ApiResponse.success(quizAttemptService.getAttempt(userDetail.getId(), attemptId)));
    }

    @GetMapping("/{id}/attempts")
    @Operation(
            summary = "Lịch sử làm bài của một quiz",
            description = "Trả quiz chi tiết (passages, questions kèm options và đáp án đúng) cùng các lượt làm của "
                    + "user hiện tại, mới nhất trước. Mỗi lượt có questions[] = cặp { question (kèm options), "
                    + "answer } cho mọi câu của quiz, sắp theo position; answer = null là câu chưa trả lời.",
            responses = {
                @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200"),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "404",
                        description =
                                "QUIZ_NOT_FOUND (cả quiz của user khác) / QUIZ_NO_ATTEMPTS (code 1131): user hiện tại chưa nộp lượt"
                                        + " nào cho quiz này")
            })
    public ResponseEntity<ApiResponse<QuizAttemptHistoryResponse>> getQuizAttempts(
            @AuthenticationPrincipal CustomUserDetail userDetail, @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.success(quizAttemptService.getQuizAttempts(userDetail.getId(), id)));
    }

    @PostMapping("/{id}/attempts")
    @Operation(
            summary = "Bắt đầu làm bài (tạo lượt làm)",
            description = "Gọi khi user bấm bắt đầu làm quiz. Tạo lượt làm cho user hiện tại với startedAt = giờ "
                    + "server, submittedAt = null; trả id lượt làm để nộp qua POST "
                    + "/api/v1/quizzes/attempts/{attemptId}/submit. Lượt chưa nộp không hiện trong lịch sử và không "
                    + "khoá đáp án đúng của quiz. Đã có lượt dở thì trả lại lượt đó kèm draftAnswers (nháp đã lưu qua PUT "
                    + "/api/v1/quizzes/attempts/{attemptId}/draft); lượt mới có draftAnswers = []. Không cần body.",
            responses = {
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "201",
                        content = @Content(examples = @ExampleObject(value = START_RESPONSE_EXAMPLE))),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "404",
                        description = "QUIZ_NOT_FOUND (cả quiz của user khác)"),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "409",
                        description = "QUIZ_NOT_READY (GENERATING / FAILED) / QUIZ_HAS_NO_QUESTIONS")
            })
    public ResponseEntity<ApiResponse<AttemptResponse>> startAttempt(
            @AuthenticationPrincipal CustomUserDetail userDetail, @PathVariable Long id) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success(quizAttemptService.startAttempt(userDetail.getId(), id)));
    }

    @PutMapping("/attempts/{attemptId}/draft")
    @Operation(
            summary = "Lưu tạm đáp án của lượt đang làm",
            description = "Lưu nháp đáp án của lượt chưa nộp để khôi phục khi user quay lại (gọi khi user chọn / điền "
                    + "đáp án hoặc định kỳ). Ghi đè toàn bộ nháp cũ nên phải gửi đủ các câu đã làm; answers rỗng = xoá "
                    + "nháp. Body cùng dạng với nộp bài nhưng không chấm điểm, không lộ đáp án đúng. Câu bỏ trống cả "
                    + "optionId và answerText không được lưu. Nháp đã lưu được trả lại trong draftAnswers của POST "
                    + "/api/v1/quizzes/{id}/attempts khi tiếp tục lượt dở; nộp bài thì nháp bị xoá. Client vẫn phải gửi "
                    + "đủ answers khi nộp (server không tự lấy nháp để chấm).",
            requestBody =
                    @io.swagger.v3.oas.annotations.parameters.RequestBody(
                            content = @Content(examples = @ExampleObject(value = SUBMIT_REQUEST_EXAMPLE))),
            responses = {
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "200",
                        content = @Content(examples = @ExampleObject(value = DRAFT_RESPONSE_EXAMPLE))),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "400",
                        description = DRAFT_BAD_REQUEST_DESCRIPTION),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "404",
                        description =
                                "ATTEMPT_NOT_FOUND (code 1133): không có lượt này hoặc lượt của user khác; QUIZ_NOT_FOUND: không còn quyền xem quiz"),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "409",
                        description = "ATTEMPT_ALREADY_SUBMITTED (code 1134) / QUIZ_NOT_READY")
            })
    public ResponseEntity<ApiResponse<AttemptResponse>> saveDraft(
            @AuthenticationPrincipal CustomUserDetail userDetail,
            @PathVariable Long attemptId,
            @Validated @RequestBody DraftAttemptRequest request) {
        return ResponseEntity.ok(
                ApiResponse.success(quizAttemptService.saveDraft(userDetail.getId(), attemptId, request)));
    }

    @PostMapping("/attempts/{attemptId}/submit")
    @Operation(
            summary = "Nộp bài cho lượt đã bắt đầu",
            description = "Chấm điểm và lưu câu trả lời cho lượt làm của user hiện tại (lấy từ token, không nhận "
                    + "userId từ body); submittedAt = giờ server lúc nộp. Mỗi lượt chỉ nộp được một lần. "
                    + "SINGLE_CHOICE gửi optionId, FILL_BLANK gửi answerText (so không phân biệt hoa thường / khoảng "
                    + "trắng thừa), ESSAY gửi answerText (AI chấm ở nền: gradingStatus = PENDING, isCorrect = null; polling "
                    + "GET /api/v1/quizzes/attempts/{attemptId} tới khi GRADED kèm band 0-9 và feedback, hoặc FAILED; đề toàn "
                    + "ESSAY thì correctCount và score = null), bỏ trống cả hai = bỏ qua câu. totalQuestions là tổng số câu của quiz. "
                    + "Response có passages[] (sắp theo position, kèm transcript), mỗi passage có questions[] = cặp "
                    + "{ question (kèm options và đáp án đúng), answer } sắp theo position (cùng shape với GET "
                    + "/api/v1/quizzes/attempts/{attemptId}); answer = null là câu không gửi lên. "
                    + "Sau khi quiz có lượt làm thì không sửa được đáp án đúng / loại câu / xoá câu hỏi. "
                    + "Nếu quiz có topic_id: cập nhật lịch ôn FSRS (user_topic_progress) của cặp (skill, topic) "
                    + "của quiz cho user nộp bài. Điểm thang 10 = correctCount × 10 / totalQuestions, làm tròn 1 chữ "
                    + "số thập phân (HALF_UP), đổi sang rating: ≥7.5 → 4, ≥5 → 3, ≥2.5 → 2, còn lại → 1. "
                    + "Tiến độ chỉ được lưu, không trả trong response. Quiz dùng custom_topic hoặc cặp (skill, "
                    + "topic) đã bị gỡ khỏi skill_topics thì không cập nhật tiến độ (vẫn lưu lượt làm). "
                    + "Lỗi khi lưu tiến độ trả 9999 và không lưu lượt làm.",
            requestBody =
                    @io.swagger.v3.oas.annotations.parameters.RequestBody(
                            content = @Content(examples = @ExampleObject(value = SUBMIT_REQUEST_EXAMPLE))),
            responses = {
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "200",
                        content = @Content(examples = @ExampleObject(value = ATTEMPT_DETAIL_RESPONSE_EXAMPLE))),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "400",
                        description = SUBMIT_BAD_REQUEST_DESCRIPTION),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "404",
                        description =
                                "ATTEMPT_NOT_FOUND (code 1133): không có lượt này hoặc lượt của user khác; QUIZ_NOT_FOUND: không còn quyền xem quiz"),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "409",
                        description =
                                "ATTEMPT_ALREADY_SUBMITTED (code 1134) / QUIZ_NOT_READY / " + "QUIZ_HAS_NO_QUESTIONS")
            })
    public ResponseEntity<ApiResponse<AttemptResponse>> submitAttempt(
            @AuthenticationPrincipal CustomUserDetail userDetail,
            @PathVariable Long attemptId,
            @Validated @RequestBody AttemptRequest request) {
        return ResponseEntity.ok(
                ApiResponse.success(quizAttemptService.submitAttempt(userDetail.getId(), attemptId, request)));
    }

    @PostMapping("/attempts/{attemptId}/regrade")
    @Operation(
            summary = "Chấm lại bài viết chấm lỗi",
            description = "Chỉ dùng khi bài viết (ESSAY) có gradingStatus = FAILED: chuyển về PENDING và AI chấm lại ở "
                    + "nền. Trả chi tiết lượt làm như GET /api/v1/quizzes/attempts/{attemptId}; client polling tiếp API "
                    + "đó. Bài đã có band không chấm lại được.",
            responses = {
                @io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200"),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "404",
                        description = "ATTEMPT_NOT_FOUND (code 1133): không có lượt này hoặc lượt của user khác"),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "409",
                        description = "ATTEMPT_NOTHING_TO_GRADE (code 1162): không có bài viết nào đang FAILED")
            })
    public ResponseEntity<ApiResponse<AttemptResponse>> regradeAttempt(
            @AuthenticationPrincipal CustomUserDetail userDetail, @PathVariable Long attemptId) {
        return ResponseEntity.ok(ApiResponse.success(quizAttemptService.regrade(userDetail.getId(), attemptId)));
    }

    @GetMapping("/attempts/{attemptId}/draft")
    @Operation(
            summary = "Lấy nháp đáp án của lượt đang làm",
            description = "Trả thông tin lượt chưa nộp của user hiện tại kèm draftAnswers[] { questionId, optionId, "
                    + "answerText } đã lưu qua PUT /api/v1/quizzes/attempts/{attemptId}/draft; draftAnswers = [] nếu "
                    + "chưa có nháp. Không trả đề (passage / câu hỏi) và không lộ đáp án đúng: client lấy đề riêng rồi "
                    + "điền lại lựa chọn theo questionId.",
            responses = {
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "200",
                        content = @Content(examples = @ExampleObject(value = DRAFT_RESPONSE_EXAMPLE))),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "404",
                        description =
                                "ATTEMPT_NOT_FOUND (code 1133): không có lượt này hoặc lượt của user khác; QUIZ_NOT_FOUND: không còn quyền xem quiz"),
                @io.swagger.v3.oas.annotations.responses.ApiResponse(
                        responseCode = "409",
                        description = "ATTEMPT_ALREADY_SUBMITTED (code 1134): lượt làm đã nộp")
            })
    public ResponseEntity<ApiResponse<AttemptResponse>> getAttemptDraft(
            @AuthenticationPrincipal CustomUserDetail userDetail, @PathVariable Long attemptId) {
        return ResponseEntity.ok(ApiResponse.success(quizAttemptService.getDraft(userDetail.getId(), attemptId)));
    }
}
