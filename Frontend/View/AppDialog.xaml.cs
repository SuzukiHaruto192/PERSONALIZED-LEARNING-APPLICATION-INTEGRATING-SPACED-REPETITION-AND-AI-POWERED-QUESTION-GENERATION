using System.Windows;
using System.Windows.Automation;
using System.Windows.Documents;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;

namespace Frontend.View
{
    // Hộp thông báo dùng chung, thay cho MessageBox của Windows để đúng giao diện của app:
    //   AppDialog.Success / Info / Warning / Error(nội dung, tiêu đề)          thông báo, chỉ có một nút
    //   AppDialog.Confirm(nội dung, tiêu đề, "Nộp bài", "Làm tiếp")            true nếu người dùng đồng ý
    //   AppDialog.ConfirmDanger(nội dung, tiêu đề, "Xoá đề", "Huỷ")            như trên, dùng khi xoá hoặc có thể mất dữ liệu
    // Giống MessageBox.Show: code gọi dừng lại chờ tới khi hộp đóng, và phải gọi từ luồng giao diện.
    public partial class AppDialog : Window
    {
        private const string CloseText = "Đã hiểu";

        private enum Kind { Info, Success, Warning, Error, Question, Danger }

        public static void Info(string message, string title, string buttonText = CloseText) => Open(Kind.Info, message, title, buttonText);
        public static void Success(string message, string title, string buttonText = CloseText) => Open(Kind.Success, message, title, buttonText);
        public static void Warning(string message, string title, string buttonText = CloseText) => Open(Kind.Warning, message, title, buttonText);
        public static void Error(string message, string title, string buttonText = CloseText) => Open(Kind.Error, message, title, buttonText);

        public static bool Confirm(string message, string title, string confirmText, string cancelText)
            => Open(Kind.Question, message, title, confirmText, cancelText);

        // Nút đồng ý màu đỏ; nút từ chối được chọn sẵn để lỡ bấm Enter thì không mất gì
        public static bool ConfirmDanger(string message, string title, string confirmText, string cancelText)
            => Open(Kind.Danger, message, title, confirmText, cancelText);

        private AppDialog(Kind kind, string message, string title, string confirmText, string? cancelText)
        {
            InitializeComponent();

            // Biểu tượng trong font Segoe MDL2 Assets, màu lấy theo các nhãn trạng thái đang dùng trong app
            var (glyph, color, background) = kind switch
            {
                Kind.Success => ("\uE73E", "#1E7B45", "#E3F6EA"),
                Kind.Warning => ("\uE7BA", "#8A5A00", "#FFF4DC"),
                Kind.Error => ("\uE783", "#D32F2F", "#FDECEC"),
                Kind.Danger => ("\uE7BA", "#D32F2F", "#FDECEC"),
                Kind.Question => ("\uE897", "#0B3A82", "#E6EEFB"),
                _ => ("\uE946", "#0B3A82", "#E6EEFB")
            };
            icon.Text = glyph;
            icon.Foreground = ToBrush(color);
            iconBox.Background = ToBrush(background);

            Title = txtTitle.Text = title;
            txtMessage.Text = message;
            btnConfirm.Content = confirmText;
            btnCancel.Content = cancelText;
            if (cancelText == null) btnCancel.Visibility = Visibility.Collapsed;
            if (kind == Kind.Danger) btnConfirm.Style = (Style)FindResource("DangerButton");

            var firstButton = kind == Kind.Danger ? btnCancel : btnConfirm;
            AutomationProperties.SetHelpText(firstButton, txtMessage.Text);     // để trình đọc màn hình đọc cả nội dung
            Loaded += (_, _) => firstButton.Focus();
        }

        private static bool Open(Kind kind, string message, string title, string confirmText, string? cancelText = null)
        {
            // Lọc theo assembly: chạy từ Visual Studio thì danh sách này có thêm cửa sổ của công cụ gỡ lỗi
            var windows = Application.Current.Windows.OfType<Window>()
                .Where(w => w.IsVisible && w.GetType().Assembly == typeof(AppDialog).Assembly).ToList();
            var owner = windows.LastOrDefault(w => w.IsActive) ?? windows.LastOrDefault();

            var dialog = new AppDialog(kind, message, title, confirmText, cancelText) { Owner = owner };
            if (owner == null) dialog.WindowStartupLocation = WindowStartupLocation.CenterScreen;

            // Mở đè lên một AppDialog khác thì phía sau đã tối sẵn
            var content = owner is AppDialog ? null : owner?.Content as UIElement;
            var layer = content == null ? null : AdornerLayer.GetAdornerLayer(content);
            if (content == null || layer == null) return dialog.ShowDialog() == true;

            var dim = new DimAdorner(content);
            layer.Add(dim);
            dim.BeginAnimation(OpacityProperty, new DoubleAnimation(0, 1, TimeSpan.FromMilliseconds(150)));
            try
            {
                return dialog.ShowDialog() == true;
            }
            finally
            {
                layer.Remove(dim);
            }
        }

        private static Brush ToBrush(string color) => (Brush)new BrushConverter().ConvertFromString(color)!;

        private void Confirm_Click(object sender, RoutedEventArgs e) => DialogResult = true;
        private void Cancel_Click(object sender, RoutedEventArgs e) => DialogResult = false;

        // Esc = từ chối, hoặc đóng nếu chỉ là thông báo
        protected override void OnKeyDown(KeyEventArgs e)
        {
            base.OnKeyDown(e);
            if (e.Key == Key.Escape) DialogResult = false;
        }

        // Lớp phủ làm tối cửa sổ phía sau, cùng màu với lớp phủ của các hộp thoại khác trong app
        private class DimAdorner : Adorner
        {
            private static readonly Brush Overlay = new SolidColorBrush(Color.FromArgb(0x73, 0x08, 0x2B, 0x63));

            public DimAdorner(UIElement content) : base(content) { }

            protected override void OnRender(DrawingContext drawingContext)
                => drawingContext.DrawRectangle(Overlay, null, new Rect(RenderSize));
        }
    }
}
