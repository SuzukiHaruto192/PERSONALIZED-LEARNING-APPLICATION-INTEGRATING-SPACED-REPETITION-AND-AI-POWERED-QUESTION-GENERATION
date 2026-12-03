namespace Frontend.DTO.Auth
{
    // Khớp với AuthResponse của backend (data của POST /api/v1/auth/login và /auth/refresh)
    public class AuthResponse
    {
        public string AccessToken { get; set; } = "";
        public string RefreshToken { get; set; } = "";
    }
}
