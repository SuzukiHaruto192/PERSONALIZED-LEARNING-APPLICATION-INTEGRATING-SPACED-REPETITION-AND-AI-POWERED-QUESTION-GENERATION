
namespace Frontend.Model
{
    enum TestType
    {
        Listening,
        Reading,
        Grammar
    }

    // Một lượt làm bài đã nộp (lấy từ GET /api/v1/quizzes/attempts...)
    class TestResult
    {
        public long AttemptId { get; set; }
        public long QuizId { get; set; }
        public string QuizTitle { get; set; } = "";
        public TestType Type { get; set; }
        public string Topic { get; set; } = "";
        public DateTimeOffset CompletedAt { get; set; }         // Ngày nộp bài (giờ máy)
        public int DurationSeconds { get; set; }                // Thời gian làm bài (giây), -1 = không xác định
        public double Score { get; set; }                       // Điểm thang 10
        public int CorrectCount { get; set; }
        public int TotalQuestions { get; set; }

        public string CorrectText => TotalQuestions > 0 ? $"{CorrectCount}/{TotalQuestions} câu" : "";
    }
}
