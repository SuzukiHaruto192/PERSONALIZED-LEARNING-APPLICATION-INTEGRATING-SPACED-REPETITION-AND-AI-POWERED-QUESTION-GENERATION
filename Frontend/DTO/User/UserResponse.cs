namespace Frontend.DTO.User
{
    public class UserResponse
    {
        public long Id { get; set; }
        public string Username { get; set; } = "";
        public string Email { get; set; } = "";
        public string PhoneNumber { get; set; } = "";
        // Điểm hiện tại, tính từ kết quả các bộ đề đã làm (0 - 10)
        public decimal? CurrentScore { get; set; }

        // Điểm mục tiêu người dùng tự đặt (0 - 10)
        public decimal? TargetScore { get; set; }
        public string? AvatarUrl { get; set; }
    }
}
