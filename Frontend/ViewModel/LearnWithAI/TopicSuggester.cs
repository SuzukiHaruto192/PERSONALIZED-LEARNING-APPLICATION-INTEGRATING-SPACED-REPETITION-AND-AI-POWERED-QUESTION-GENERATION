using System.Globalization;
using System.Text;

namespace Frontend.ViewModel.LearnWithAI
{
    // Tìm chủ đề có sẵn gần giống chủ đề người dùng tự nhập: "khoa học" -> "Khoa học và phát minh"
    static class TopicSuggester
    {
        private const int MinLength = 3;

        // Từ nối, không dùng để so trùng
        private static readonly HashSet<string> StopWords = new()
        {
            "và", "va", "các", "cac", "của", "cua", "về", "ve", "cho", "với", "voi", "một", "mot", "những", "nhung",
            "and", "the", "of", "in", "a", "an", "to", "for", "at", "on"
        };

        public static List<TopicOption> Find(string input, IEnumerable<TopicOption> topics, int max = 3)
        {
            string text = Normalize(input);
            if (text.Length < MinLength) return new();
            // Gõ có dấu thì so có dấu, để "bán" không khớp với "bạn"; gõ không dấu thì bỏ dấu cả hai bên
            bool ignoreMarks = RemoveMarks(text) == text;

            return topics
                .Select(t => (Topic: t, Score: ScoreOf(text, t, ignoreMarks)))
                .Where(x => x.Score > 0)
                .OrderByDescending(x => x.Score)
                .ThenBy(x => x.Topic.Name.Length)
                .Take(max)
                .Select(x => x.Topic)
                .ToList();
        }

        private static double ScoreOf(string text, TopicOption topic, bool ignoreMarks)
        {
            double name = Math.Max(NameScore(text, Prepare(topic.Name, ignoreMarks)), NameScore(text, Prepare(topic.NameEn, ignoreMarks)));
            if (name > 0) return name;
            // Mô tả dài nên chỉ tính khi chứa nguyên cụm từ hai chữ trở lên
            return text.Contains(' ') && Padded(Prepare(topic.Description, ignoreMarks)).Contains(Padded(text)) ? 0.3 : 0;
        }

        private static double NameScore(string text, string name)
        {
            if (name == "") return 0;
            if (name == text) return 3;
            // Đang gõ dở vẫn khớp: "khoa h" là đầu của "khoa học ..."
            if ((" " + name).Contains(" " + text)) return 2;
            if (Padded(text).Contains(Padded(name))) return 1.5;

            var words = text.Split(' ').Where(w => !StopWords.Contains(w)).Distinct().ToList();
            var nameWords = name.Split(' ').ToHashSet();
            int matched = words.Count(nameWords.Contains);
            double ratio = words.Count == 0 ? 0 : (double)matched / words.Count;
            return matched >= 2 && ratio >= 0.6 ? ratio : 0;
        }

        private static string Padded(string s) => $" {s} ";

        private static string Prepare(string? s, bool ignoreMarks)
        {
            string text = Normalize(s ?? "");
            return ignoreMarks ? RemoveMarks(text) : text;
        }

        // Chữ thường, bỏ dấu câu, gộp khoảng trắng
        private static string Normalize(string s)
        {
            var sb = new StringBuilder();
            foreach (char c in s.Normalize(NormalizationForm.FormC).ToLowerInvariant())
                sb.Append(char.IsLetterOrDigit(c) ? c : ' ');
            return string.Join(' ', sb.ToString().Split(' ', StringSplitOptions.RemoveEmptyEntries));
        }

        private static string RemoveMarks(string s)
        {
            var sb = new StringBuilder();
            foreach (char c in s.Normalize(NormalizationForm.FormD))
                if (CharUnicodeInfo.GetUnicodeCategory(c) != UnicodeCategory.NonSpacingMark) sb.Append(c == 'đ' ? 'd' : c);
            return sb.ToString().Normalize(NormalizationForm.FormC);
        }
    }
}
