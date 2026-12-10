using Frontend.ViewModel;
using System.Windows.Controls;


namespace Frontend.View
{

    public partial class MainScreenUserControl : UserControl
    {
        // DataContext (MainScreenViewModel) do DataTemplate trong MainWindow gán,
        // để dùng chung ViewModel với MainWindowViewModel (tải kết quả mới nhất từ Backend)
        public MainScreenUserControl()
        {
            InitializeComponent();
        }
    }
}
