using System.Windows;
using System.Windows.Controls;

namespace Frontend.View
{
    public partial class QuickAddFlashcardView : UserControl
    {
        public QuickAddFlashcardView()
        {
            InitializeComponent();
            // Từ đã được điền sẵn, đưa con trỏ vào ô nghĩa
            Loaded += (_, _) => meaningBox.Focus();
        }
    }
}
