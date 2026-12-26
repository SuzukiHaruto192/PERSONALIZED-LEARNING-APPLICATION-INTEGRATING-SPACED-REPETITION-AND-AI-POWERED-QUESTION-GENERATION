using System.Globalization;
using System.Windows.Data;
using System.Windows.Media;

namespace Frontend.View
{
    // "#2C9A5F,#17633A" → nền chuyển màu từ góc trên trái xuống góc dưới phải
    public class GradientConverter : IValueConverter
    {
        public object? Convert(object value, Type targetType, object parameter, CultureInfo culture)
        {
            if (value is not string text) return null;
            var colors = text.Split(',');
            if (colors.Length != 2) return null;

            var brush = new LinearGradientBrush(
                (Color)ColorConverter.ConvertFromString(colors[0]),
                (Color)ColorConverter.ConvertFromString(colors[1]), 45);
            brush.Freeze();
            return brush;
        }

        public object ConvertBack(object value, Type targetType, object parameter, CultureInfo culture)
            => throw new NotSupportedException();
    }
}
