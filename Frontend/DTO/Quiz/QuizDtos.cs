using System.Text.Json.Serialization;

namespace Frontend.DTO.Quiz
{
    // ===== GET /api/v1/skills =====
    public class SkillDto
    {
        public short Id { get; set; }
        public string Code { get; set; } = "";          // LISTENING / READING / GRAMMAR / WRITING …
        public string Name { get; set; } = "";
        public string? Icon { get; set; }
        public List<TopicGroupDto> TopicGroups { get; set; } = new();

        // Không có trong GET /skills: frontend điền từ GET /skills/{id}/formats
        public List<FormatDto>? Formats { get; set; }
    }

    public class TopicGroupDto
    {
        public long Id { get; set; }
        public string Name { get; set; } = "";
        public string? Icon { get; set; }
        public int? OrderBy { get; set; }
        public List<TopicDto> Topics { get; set; } = new();
    }

    public class TopicDto
    {
        public long Id { get; set; }
        public string NameVi { get; set; } = "";
        public string NameEn { get; set; } = "";
        public string? Icon { get; set; }
        public string? Level { get; set; }              // CEFR: A1 … C2
        public string? CefrLevel { get; set; }          // cùng ý nghĩa, tên trường trong /progress/due và /progress/schedule
        public string? Description { get; set; }
        public bool? IsActive { get; set; }
    }

    public class FormatDto
    {
        public short Id { get; set; }
        public string Code { get; set; } = "";
        public string Name { get; set; } = "";
    }

    // { id, name } và { id, code, name }
    public class RefDto
    {
        public long Id { get; set; }
        public string? Code { get; set; }
        public string Name { get; set; } = "";
    }

    // ===== POST /api/v1/quizzes =====
    public class CreateQuizRequest
    {
        public string Title { get; set; } = "";

        [JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)]
        public string? Description { get; set; }

        public short SkillId { get; set; }

        // Đúng một trong hai: TopicId hoặc CustomTopic
        [JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)]
        public long? TopicId { get; set; }

        [JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)]
        public string? CustomTopic { get; set; }

        [JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)]
        public short? FormatId { get; set; }

        // Độ khó người dùng chọn 1 (dễ) - 5 (khó); server chỉnh ±1 theo trình độ và lịch ôn
        public short Difficulty { get; set; }

        public int QuestionCount { get; set; }          // 20 - 40
    }

    // ===== GET /api/v1/quizzes/{id} =====
    public class QuizDto
    {
        public long Id { get; set; }
        public string Title { get; set; } = "";
        public string? Description { get; set; }
        public RefDto? Skill { get; set; }
        public RefDto? Topic { get; set; }
        public string? CustomTopic { get; set; }
        public RefDto? Format { get; set; }
        public short? Difficulty { get; set; }
        public string Status { get; set; } = "";        // GENERATING / READY / FAILED
        public long QuestionCount { get; set; }
        public DateTimeOffset? CreatedAt { get; set; }
        public List<PassageDto>? Passages { get; set; }

        public const string Generating = "GENERATING";
        public const string Ready = "READY";
        public const string Failed = "FAILED";
    }

    public class PassageDto
    {
        public long Id { get; set; }
        public short Position { get; set; }
        public string? Content { get; set; }            // Reading: đoạn văn, Listening: lời thoại, Grammar: hướng dẫn
        public string? AudioUrl { get; set; }           // chỉ Listening
        public List<QuestionDto>? Questions { get; set; }
    }

    public class QuestionDto
    {
        public long Id { get; set; }
        public short Position { get; set; }
        public string Type { get; set; } = "";          // SINGLE_CHOICE / FILL_BLANK / ESSAY
        public string Content { get; set; } = "";
        public string? CorrectText { get; set; }        // chỉ có sau khi nộp bài
        public string? Explanation { get; set; }        // chỉ có sau khi nộp bài
        public RefDto? GrammarTopic { get; set; }
        public List<OptionDto> Options { get; set; } = new();

        public const string SingleChoice = "SINGLE_CHOICE";
        public const string FillBlank = "FILL_BLANK";
        public const string Essay = "ESSAY";
    }

    public class OptionDto
    {
        public long Id { get; set; }
        public short Position { get; set; }
        public string Content { get; set; } = "";
        public bool? IsCorrect { get; set; }            // chỉ có sau khi nộp bài
    }

    // ===== Lượt làm bài =====
    public class AttemptDto
    {
        public long Id { get; set; }
        public RefDto? Quiz { get; set; }
        public RefDto? Skill { get; set; }
        public RefDto? Topic { get; set; }
        public string? CustomTopic { get; set; }
        public DateTimeOffset? StartedAt { get; set; }
        public DateTimeOffset? SubmittedAt { get; set; }
        public int? CorrectCount { get; set; }
        public int? TotalQuestions { get; set; }
        public double? Score { get; set; }              // thang 10
        public double? BandScore { get; set; }          // đề Writing đã chấm: band 0 - 9
        public string? GradingStatus { get; set; }      // đề Writing: PENDING / GRADED / FAILED
        // Lịch sử theo đề (GET /quizzes/{id}/attempts): câu hỏi xếp phẳng
        public List<AttemptQuestionDto>? Questions { get; set; }

        // Nộp bài / chi tiết một lượt: câu hỏi lồng trong từng đoạn văn (kèm lời thoại Listening)
        public List<AttemptPassageDto>? Passages { get; set; }

        // Mọi cặp { câu hỏi, câu trả lời } dù backend trả dạng phẳng hay lồng trong passage
        public IEnumerable<AttemptQuestionDto> AllQuestionPairs()
            => (Questions ?? Enumerable.Empty<AttemptQuestionDto>())
               .Concat((Passages ?? new()).SelectMany(p => p.Questions ?? new()));

        // Nháp đáp án của lượt chưa nộp (trả về khi bắt đầu lại lượt dở dang)
        public List<DraftAnswerDto>? DraftAnswers { get; set; }
    }

    public class DraftAnswerDto
    {
        public long QuestionId { get; set; }
        public long? OptionId { get; set; }
        public string? AnswerText { get; set; }
    }

    public class AttemptPassageDto
    {
        public long Id { get; set; }
        public short Position { get; set; }
        public string? Content { get; set; }
        public string? AudioUrl { get; set; }
        public List<AttemptQuestionDto>? Questions { get; set; }
    }

    public class AttemptQuestionDto
    {
        public QuestionDto Question { get; set; } = new();
        public AttemptAnswerDto? Answer { get; set; }   // null = bỏ qua câu này
    }

    public class AttemptAnswerDto
    {
        public long QuestionId { get; set; }
        public long? SelectedOptionId { get; set; }
        public string? AnswerText { get; set; }
        public bool? IsCorrect { get; set; }            // null với câu ESSAY
        public string? GradingStatus { get; set; }      // chỉ câu ESSAY: PENDING / GRADED / FAILED
        public double? Score { get; set; }              // chỉ câu ESSAY đã chấm: band 0 - 9
        public EssayFeedbackDto? Feedback { get; set; }
    }

    // Trạng thái AI chấm bài viết
    public static class GradingStatuses
    {
        public const string Pending = "PENDING";
        public const string Graded = "GRADED";
        public const string Failed = "FAILED";
    }

    // Nhận xét của AI cho một bài viết, theo 4 tiêu chí IELTS Writing
    public class EssayFeedbackDto
    {
        public CriterionDto? TaskResponse { get; set; }
        public CriterionDto? CoherenceCohesion { get; set; }
        public CriterionDto? LexicalResource { get; set; }
        public CriterionDto? GrammaticalRange { get; set; }
        public string? OverallComment { get; set; }
        public List<string>? Strengths { get; set; }
        public List<string>? Improvements { get; set; }
        public List<CorrectionDto>? Corrections { get; set; }
    }

    public class CriterionDto
    {
        public double? Band { get; set; }
        public string? Comment { get; set; }
    }

    public class CorrectionDto
    {
        public string Original { get; set; } = "";
        public string Corrected { get; set; } = "";
        public string? Explanation { get; set; }
    }

    // GET /api/v1/quizzes/{id}/attempts
    public class QuizAttemptHistoryDto
    {
        public QuizDto? Quiz { get; set; }
        public List<AttemptDto> Attempts { get; set; } = new();
    }

    public class SubmitAttemptRequest
    {
        public List<AnswerRequest> Answers { get; set; } = new();
    }

    public class AnswerRequest
    {
        public long QuestionId { get; set; }

        [JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)]
        public long? OptionId { get; set; }

        [JsonIgnore(Condition = JsonIgnoreCondition.WhenWritingNull)]
        public string? AnswerText { get; set; }
    }

    // ===== GET /api/v1/progress/due =====
    public class DueTopicDto
    {
        public RefDto? Skill { get; set; }
        public TopicDto? Topic { get; set; }
        public int OverdueDays { get; set; }
    }

    // ===== GET /api/v1/progress/schedule =====
    // Một chủ đề có ngày ôn (nextReviewDate) nằm trong khoảng ngày được hỏi
    public class WeekScheduleDto
    {
        public DateOnly NextReviewDate { get; set; }
        public DueTopicDto? DueTopicProgressResponse { get; set; }
    }

    public class PageDto<T>
    {
        public List<T> Content { get; set; } = new();
        public long TotalElements { get; set; }
    }
}
