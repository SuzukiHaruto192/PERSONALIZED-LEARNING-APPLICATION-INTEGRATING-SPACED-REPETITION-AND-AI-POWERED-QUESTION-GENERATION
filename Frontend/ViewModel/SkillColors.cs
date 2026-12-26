namespace Frontend.ViewModel
{
    // Màu và biểu tượng của từng kỹ năng, mỗi màu chỉ mang một ý nghĩa:
    // Reading xanh ngọc, Listening tím, Grammar hồng. Đỏ dành cho quá hạn và điểm thấp.
    static class SkillColors
    {
        public static string Background(string? skill) => Pick(skill, "#E1F5EE", "#EEEDFE", "#FBEAF0", "#E6F1FB");
        public static string Foreground(string? skill) => Pick(skill, "#085041", "#3C3489", "#72243E", "#0C447C");

        // Màu chuyển cho ô biểu tượng, chữ trắng bên trên (GradientConverter)
        public static string Gradient(string? skill)
            => Pick(skill, "#129480,#085041", "#7C6CF0,#3C3489", "#D94F84,#8A2350", "#3480E0,#0C447C");

        // Ký tự trong font Segoe MDL2 Assets
        public static string Glyph(string? skill) => Pick(skill, "\uE82D", "\uE7F6", "\uE70F", "\uE7BE");

        // skill là tên hoặc mã kỹ năng: "Reading", "READING", ...
        private static string Pick(string? skill, string reading, string listening, string grammar, string other)
        {
            if (skill == null) return other;
            if (skill.Contains("reading", StringComparison.OrdinalIgnoreCase)) return reading;
            if (skill.Contains("listening", StringComparison.OrdinalIgnoreCase)) return listening;
            if (skill.Contains("grammar", StringComparison.OrdinalIgnoreCase)) return grammar;
            return other;
        }
    }
}
