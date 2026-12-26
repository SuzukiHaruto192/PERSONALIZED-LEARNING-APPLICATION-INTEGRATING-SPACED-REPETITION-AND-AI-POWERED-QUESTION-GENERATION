using Frontend.Model;

namespace Frontend.DTO.Quiz
{
    // AttemptDto (backend) → TestResult (dùng cho Thống kê và Màn hình chính)
    static class AttemptMapper
    {
        // Lâu hơn mức này thường là bỏ dở rồi quay lại làm tiếp: không tính thời gian
        private static readonly TimeSpan MaxReasonableDuration = TimeSpan.FromHours(3);

        public static TestResult? ToTestResult(AttemptDto attempt)
        {
            if (attempt.SubmittedAt is not DateTimeOffset submitted) return null;   // chưa nộp

            TestType? type = (attempt.Skill?.Code ?? attempt.Skill?.Name ?? "").ToUpperInvariant() switch
            {
                "LISTENING" => TestType.Listening,
                "READING" => TestType.Reading,
                "GRAMMAR" => TestType.Grammar,
                "WRITING" => TestType.Writing,
                _ => null
            };
            if (type == null) return null;

            int duration = -1;
            if (attempt.StartedAt is DateTimeOffset started)
            {
                var span = submitted - started;
                if (span >= TimeSpan.Zero && span <= MaxReasonableDuration) duration = (int)span.TotalSeconds;
            }

            int total = attempt.TotalQuestions ?? 0;
            int correct = attempt.CorrectCount ?? 0;
            double score = attempt.Score ?? (attempt.CorrectCount == null && attempt.BandScore != null ? attempt.BandScore.Value
                                             : total == 0 ? 0 : Math.Round(correct * 10.0 / total, 1));

            string topic = attempt.Topic?.Name ?? attempt.CustomTopic ?? attempt.Quiz?.Name ?? "";

            return new TestResult
            {
                AttemptId = attempt.Id,
                QuizId = attempt.Quiz?.Id ?? 0,
                QuizTitle = attempt.Quiz?.Name ?? "",
                Type = type.Value,
                Topic = topic,
                CompletedAt = submitted.ToLocalTime(),
                DurationSeconds = duration,
                Score = score,
                IsBand = attempt.Score == null && attempt.CorrectCount == null,
                // Đề Writing chưa chấm xong: backend không trả điểm nào
                HasScore = attempt.BandScore != null || attempt.Score != null || attempt.CorrectCount != null,
                NoScoreText = attempt.GradingStatus switch
                {
                    GradingStatuses.Pending => "Chờ chấm",
                    GradingStatuses.Failed => "Chấm lỗi",
                    _ => "Bỏ trống"
                },
                CorrectCount = correct,
                TotalQuestions = total
            };
        }

        public static InProgressAttempt? ToInProgress(AttemptDto attempt)
        {
            if (attempt.SubmittedAt != null || attempt.Quiz == null) return null;
            TestType? type = (attempt.Skill?.Code ?? attempt.Skill?.Name ?? "").ToUpperInvariant() switch
            {
                "LISTENING" => TestType.Listening,
                "READING" => TestType.Reading,
                "GRAMMAR" => TestType.Grammar,
                "WRITING" => TestType.Writing,
                _ => null
            };
            if (type == null) return null;

            return new InProgressAttempt
            {
                AttemptId = attempt.Id,
                QuizId = attempt.Quiz.Id,
                QuizTitle = attempt.Quiz.Name,
                Type = type.Value,
                Topic = attempt.Topic?.Name ?? attempt.CustomTopic ?? attempt.Quiz.Name,
                StartedAt = (attempt.StartedAt ?? DateTimeOffset.Now).ToLocalTime(),
                AnsweredCount = attempt.DraftAnswers?.Count ?? 0,
                TotalQuestions = attempt.TotalQuestions ?? 0
            };
        }

        public static List<TestResult> ToTestResults(IEnumerable<AttemptDto>? attempts)
            => (attempts ?? Enumerable.Empty<AttemptDto>()).Select(ToTestResult).OfType<TestResult>().ToList();
    }
}
