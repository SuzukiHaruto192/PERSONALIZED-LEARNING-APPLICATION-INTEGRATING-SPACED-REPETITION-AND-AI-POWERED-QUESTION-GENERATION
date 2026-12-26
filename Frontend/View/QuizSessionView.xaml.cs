using Frontend.ViewModel.LearnWithAI;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Threading;

namespace Frontend.View
{
    // DataContext (QuizSessionViewModel) do DataTemplate trong LearnWithAIUserControl gán
    public partial class QuizSessionView : UserControl
    {
        private QuizSessionViewModel? viewModel;

        public QuizSessionView()
        {
            InitializeComponent();
            DataContextChanged += (_, e) =>
            {
                Detach();
                viewModel = e.NewValue as QuizSessionViewModel;
                if (viewModel != null)
                {
                    viewModel.ScrollToQuestionRequested += ScrollToQuestion;
                    viewModel.PassageChanged += ScrollAllToTop;
                }
            };
            Unloaded += (_, _) => Detach();
        }

        private void Detach()
        {
            if (viewModel == null) return;
            viewModel.ScrollToQuestionRequested -= ScrollToQuestion;
            viewModel.PassageChanged -= ScrollAllToTop;
        }

        // Đổi đoạn (bấm tab hoặc Phần trước / Phần sau): cả đoạn văn lẫn danh sách câu hỏi về đầu
        private void ScrollAllToTop()
        {
            // Đợi danh sách câu của đoạn mới dựng xong rồi mới cuộn
            Dispatcher.BeginInvoke(DispatcherPriority.Loaded, () =>
            {
                foreach (var scroll in new[] { passageScroll, readingScroll, listeningScroll, grammarScroll, writingScroll })
                    scroll.ScrollToTop();
            });
        }

        // Cuộn tới thẻ câu hỏi khi bấm số câu ở bảng bên phải
        private void ScrollToQuestion(QuestionViewModel question)
        {
            if (viewModel == null || viewModel.IsWriting) return;     // màn hình viết bài chỉ hiện một câu
            ItemsControl list = viewModel.IsReading ? readingQuestions
                              : viewModel.IsListening ? listeningQuestions
                              : grammarQuestions;

            // Đợi danh sách dựng xong (trường hợp vừa đổi sang đoạn khác)
            Dispatcher.BeginInvoke(DispatcherPriority.Loaded, () =>
            {
                if (list.ItemContainerGenerator.ContainerFromItem(question) is FrameworkElement container)
                    container.BringIntoView(new Rect(0, 0, container.ActualWidth, Math.Min(container.ActualHeight, 400)));
            });
        }
    }
}
