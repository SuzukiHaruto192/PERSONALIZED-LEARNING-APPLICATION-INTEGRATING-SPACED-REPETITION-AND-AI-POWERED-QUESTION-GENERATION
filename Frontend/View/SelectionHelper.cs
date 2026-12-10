using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;

namespace Frontend.View
{
    // Cho TextBox chỉ đọc (đoạn văn, lời thoại) đẩy chữ đang bôi đen về ViewModel:
    //   local:SelectionHelper.Enable="True"
    //   local:SelectionHelper.SelectedText="{Binding SelectedPhrase, Mode=OneWayToSource}"
    public static class SelectionHelper
    {
        public static readonly DependencyProperty SelectedTextProperty = DependencyProperty.RegisterAttached(
            "SelectedText", typeof(string), typeof(SelectionHelper), new PropertyMetadata(""));

        public static string GetSelectedText(DependencyObject obj) => (string)obj.GetValue(SelectedTextProperty);
        public static void SetSelectedText(DependencyObject obj, string value) => obj.SetValue(SelectedTextProperty, value);

        public static readonly DependencyProperty EnableProperty = DependencyProperty.RegisterAttached(
            "Enable", typeof(bool), typeof(SelectionHelper), new PropertyMetadata(false, OnEnableChanged));

        public static bool GetEnable(DependencyObject obj) => (bool)obj.GetValue(EnableProperty);
        public static void SetEnable(DependencyObject obj, bool value) => obj.SetValue(EnableProperty, value);

        private static void OnEnableChanged(DependencyObject d, DependencyPropertyChangedEventArgs e)
        {
            if (d is not TextBox box) return;
            box.SelectionChanged -= OnSelectionChanged;
            box.PreviewMouseWheel -= OnPreviewMouseWheel;
            box.LostKeyboardFocus -= OnLostFocus;
            if (e.NewValue is true)
            {
                box.SelectionChanged += OnSelectionChanged;
                box.PreviewMouseWheel += OnPreviewMouseWheel;
                box.LostKeyboardFocus += OnLostFocus;
            }
        }

        private static void OnSelectionChanged(object sender, RoutedEventArgs e)
        {
            var box = (TextBox)sender;
            SetSelectedText(box, box.SelectedText.Trim());
        }

        // Bấm nút "Lưu vào flashcard" làm TextBox mất focus nhưng vẫn phải giữ chữ đã chọn,
        // nên chỉ xoá khi người dùng bấm sang một ô chữ khác
        private static void OnLostFocus(object sender, KeyboardFocusChangedEventArgs e)
        {
            if (e.NewFocus is TextBox other && other != sender)
                SetSelectedText((TextBox)sender, "");
        }

        // TextBox nuốt sự kiện cuộn chuột nên vùng cuộn bên ngoài không cuộn được khi rê chuột lên đoạn văn
        private static void OnPreviewMouseWheel(object sender, MouseWheelEventArgs e)
        {
            if (e.Handled) return;
            e.Handled = true;
            var parent = VisualTreeHelper.GetParent((DependencyObject)sender) as UIElement;
            parent?.RaiseEvent(new MouseWheelEventArgs(e.MouseDevice, e.Timestamp, e.Delta)
            {
                RoutedEvent = UIElement.MouseWheelEvent,
                Source = sender
            });
        }
    }
}
