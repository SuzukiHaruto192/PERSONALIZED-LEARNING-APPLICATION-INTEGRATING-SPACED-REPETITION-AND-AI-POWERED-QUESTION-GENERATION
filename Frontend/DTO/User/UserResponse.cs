namespace Frontend.DTO.User
{
    public class UserResponse
    {
        public long Id { get; set; }
        public string Username { get; set; } = "";
        public string Email { get; set; } = "";
        public string PhoneNumber { get; set; } = "";
        // Điểm hiện tại: trung bình 10 bài nộp gần nhất (0 - 10), null = chưa làm bài nào
        public decimal? CurrentScore { get; set; }

        // Điểm mục tiêu người dùng tự đặt (0 - 10)
        public decimal? TargetScore { get; set; }
        // Hạn đạt mục tiêu, null = không đặt hạn
        public DateOnly? TargetDate { get; set; }
        // Ngày đặt / sửa mục tiêu gần nhất
        public DateOnly? TargetSetAt { get; set; }
        public string? AvatarUrl { get; set; }
    }
}
