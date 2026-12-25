using System.Globalization;
using System.Windows;
using System.Windows.Data;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using Frontend.Model;

namespace Frontend.View
{
    // 750 → "12 phút 30 giây"
    public class DurationToTextConverter : IValueConverter
    {
        public object Convert(object value, Type targetType, object parameter, CultureInfo culture)
        {
            if (value is not int seconds) return "";
            if (seconds < 0) return "—";       // không xác định (bỏ dở rồi làm tiếp)
            var t = TimeSpan.FromSeconds(seconds);
            if (t.TotalHours >= 1) return $"{(int)t.TotalHours} giờ {t.Minutes} phút";
            if (t.TotalMinutes >= 1) return $"{t.Minutes} phút {t.Seconds} giây";
            return $"{t.Seconds} giây";
        }

        public object ConvertBack(object value, Type targetType, object parameter, CultureInfo culture)
            => throw new NotSupportedException();
    }

    // TestType.Listening → "🎧"
    public class TestTypeToIconConverter : IValueConverter
    {
        public object Convert(object value, Type targetType, object parameter, CultureInfo culture)
            => value switch
            {
                TestType.Listening => "🎧",
                TestType.Reading => "📖",
                TestType.Grammar => "✏",
                TestType.Writing => "📝",
                _ => ""
            };

        public object ConvertBack(object value, Type targetType, object parameter, CultureInfo culture)
            => throw new NotSupportedException();
    }

    // Ngày làm bài → "Tháng 10/2026" (dùng để nhóm Lịch sử)
    public class MonthHeaderConverter : IValueConverter
    {
        public object Convert(object value, Type targetType, object parameter, CultureInfo culture)
            => value is DateTimeOffset d ? $"Tháng {d:MM/yyyy}" : "";

        public object ConvertBack(object value, Type targetType, object parameter, CultureInfo culture)
            => throw new NotSupportedException();
    }

    // "https://.../avatar.png" → ảnh để hiển thị; đường dẫn sai thì trả null (giao diện hiện chữ cái đầu)
    public class UrlToImageConverter : IValueConverter
    {
        public object? Convert(object value, Type targetType, object parameter, CultureInfo culture)
        {
            if (value is not string text
                || !Uri.TryCreate(text.Trim(), UriKind.Absolute, out Uri? uri)
                || (uri.Scheme != Uri.UriSchemeHttp && uri.Scheme != Uri.UriSchemeHttps))
                return null;

            try
            {
                var image = new BitmapImage();
                image.BeginInit();
                image.UriSource = uri;
                image.DecodePixelWidth = 240;
                image.EndInit();
                return image;
            }
            catch (Exception)
            {
                return null;
            }
        }

        public object ConvertBack(object value, Type targetType, object parameter, CultureInfo culture)
            => throw new NotSupportedException();
    }

    // Tỉ lệ 0 – 1 → cung tròn cho vòng điểm. ConverterParameter = "kích thước,độ dày nét", ví dụ "140,12"
    public class ProgressToArcConverter : IValueConverter
    {
        public object Convert(object value, Type targetType, object parameter, CultureInfo culture)
        {
            double ratio = value is double d ? Math.Clamp(d, 0, 1) : 0;
            var parts = (parameter as string ?? "140,12").Split(',');
            double size = double.Parse(parts[0], CultureInfo.InvariantCulture);
            double thickness = parts.Length > 1 ? double.Parse(parts[1], CultureInfo.InvariantCulture) : 12;
            double r = (size - thickness) / 2, c = size / 2;

            if (ratio <= 0.001) return Geometry.Empty;
            if (ratio >= 0.999) return new EllipseGeometry(new Point(c, c), r, r);

            double angle = ratio * 2 * Math.PI;
            var start = new Point(c, c - r);
            var end = new Point(c + r * Math.Sin(angle), c - r * Math.Cos(angle));
            var figure = new PathFigure { StartPoint = start, IsClosed = false };
            figure.Segments.Add(new ArcSegment(end, new Size(r, r), 0, ratio > 0.5, SweepDirection.Clockwise, true));
            return new PathGeometry(new[] { figure });
        }

        public object ConvertBack(object value, Type targetType, object parameter, CultureInfo culture)
            => throw new NotSupportedException();
    }
}
