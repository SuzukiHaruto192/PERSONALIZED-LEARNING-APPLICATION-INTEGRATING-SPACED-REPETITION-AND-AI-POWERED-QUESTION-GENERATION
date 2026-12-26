using Frontend.ViewModel.LearnWithAI;
using System.Windows.Controls;

namespace Frontend.View
{
    // DataContext (QuizResultViewModel) do DataTemplate trong LearnWithAIUserControl gán
    public partial class QuizResultView : UserControl
    {
        public QuizResultView()
        {
            InitializeComponent();
            // Chỉ hỏi kết quả chấm bài viết khi màn hình đang hiện
            Loaded += (_, _) => (DataContext as QuizResultViewModel)?.StartPolling();
            Unloaded += (_, _) => (DataContext as QuizResultViewModel)?.StopPolling();
            DataContextChanged += (_, e) =>
            {
                (e.OldValue as QuizResultViewModel)?.StopPolling();
                if (IsLoaded) (e.NewValue as QuizResultViewModel)?.StartPolling();
            };
        }
    }
}
