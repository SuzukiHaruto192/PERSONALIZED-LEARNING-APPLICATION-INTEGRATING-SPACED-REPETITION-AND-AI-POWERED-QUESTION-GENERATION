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
                if (viewModel != null) viewModel.ScrollToQuestionRequested -= ScrollToQuestion;
                viewModel = e.NewValue as QuizSessionViewModel;
                if (viewModel != null) viewModel.ScrollToQuestionRequested += ScrollToQuestion;
            };
            Unloaded += (_, _) => { if (viewModel != null) viewModel.ScrollToQuestionRequested -= ScrollToQuestion; };
        }

        // Cuộn tới thẻ câu hỏi khi bấm số câu ở bảng bên phải
        private void ScrollToQuestion(QuestionViewModel question)
        {
            if (viewModel == null) return;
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
