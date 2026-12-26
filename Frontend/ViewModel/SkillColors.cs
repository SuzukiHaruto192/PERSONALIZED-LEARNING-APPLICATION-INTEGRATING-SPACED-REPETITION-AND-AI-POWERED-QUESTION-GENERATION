namespace Frontend.ViewModel
{
    // Màu và biểu tượng của từng kỹ năng, mỗi màu chỉ mang một ý nghĩa:
    // Reading xanh ngọc, Listening tím, Grammar hồng, Writing vàng nâu. Đỏ dành cho quá hạn và điểm thấp.
    static class SkillColors
    {
        public static string Background(string? skill) => Pick(skill, "#E1F5EE", "#EEEDFE", "#FBEAF0", "#FFF4DC", "#E6F1FB");
        public static string Foreground(string? skill) => Pick(skill, "#085041", "#3C3489", "#72243E", "#8A5A00", "#0C447C");

        // Màu chuyển cho ô biểu tượng, chữ trắng bên trên (GradientConverter)
        public static string Gradient(string? skill)
            => Pick(skill, "#129480,#085041", "#7C6CF0,#3C3489", "#D94F84,#8A2350", "#A87510,#664300", "#3480E0,#0C447C");

        // Ký tự trong font Segoe MDL2 Assets
        public static string Glyph(string? skill) => Pick(skill, "\uE82D", "\uE7F6", "\uE70F", "\uE8A5", "\uE7BE");

        // skill là tên hoặc mã kỹ năng: "Reading", "READING", ...
        private static string Pick(string? skill, string reading, string listening, string grammar, string writing, string other)
        {
            if (skill == null) return other;
            if (skill.Contains("reading", StringComparison.OrdinalIgnoreCase)) return reading;
            if (skill.Contains("listening", StringComparison.OrdinalIgnoreCase)) return listening;
            if (skill.Contains("grammar", StringComparison.OrdinalIgnoreCase)) return grammar;
            if (skill.Contains("writing", StringComparison.OrdinalIgnoreCase)) return writing;
            return other;
        }
    }
}
