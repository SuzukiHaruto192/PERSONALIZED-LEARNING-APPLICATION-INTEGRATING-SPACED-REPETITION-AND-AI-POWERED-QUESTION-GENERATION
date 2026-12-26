
namespace Frontend.Model
{
    enum TestType
    {
        Listening,
        Reading,
        Grammar,
        Writing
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
        public double Score { get; set; }                       // Điểm thang 10, hoặc band 0 - 9 nếu IsBand
        public bool IsBand { get; set; }                        // đề Writing: AI chấm theo band
        public string NoScoreText { get; set; } = "Chờ chấm";   // hiện thay điểm khi HasScore = false
        public bool HasScore { get; set; } = true;              // false = bài viết chưa được chấm
        public int CorrectCount { get; set; }
        public int TotalQuestions { get; set; }

        public string ScoreLabel => !HasScore ? NoScoreText : IsBand ? $"Band {Score:0.0}" : $"{Score:0.#}/10";
        public string CorrectText => HasScore && !IsBand && TotalQuestions > 0 ? $"{CorrectCount}/{TotalQuestions} câu" : "";
    }

    // Một lượt đã bắt đầu nhưng chưa nộp (có nháp trên máy chủ)
    class InProgressAttempt
    {
        public long AttemptId { get; set; }
        public long QuizId { get; set; }
        public string QuizTitle { get; set; } = "";
        public TestType Type { get; set; }
        public string Topic { get; set; } = "";
        public DateTimeOffset StartedAt { get; set; }           // giờ máy
        public int AnsweredCount { get; set; }                  // số câu đã có trong nháp
        public int TotalQuestions { get; set; }

        public string ProgressText => TotalQuestions > 0 ? $"{AnsweredCount}/{TotalQuestions} câu" : $"{AnsweredCount} câu";
        public double ProgressValue => TotalQuestions > 0 ? AnsweredCount * 100.0 / TotalQuestions : 0;
        public string StartedText => $"Bắt đầu {StartedAt:HH:mm dd/MM/yyyy}";
    }
}
