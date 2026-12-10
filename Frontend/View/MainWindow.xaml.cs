
using Frontend.DTO;
using Frontend.View;
using Frontend.ViewModel;
using System.Text;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Data;
using System.Windows.Documents;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Navigation;
using System.Windows.Shapes;

namespace Frontend
{
    public partial class MainWindow : Window
    {
        private MainWindowViewModel _viewModel;

        public MainWindow()
        {
            InitializeComponent();

            _viewModel = new MainWindowViewModel();
            DataContext = _viewModel;

            _viewModel.LoggedOut += BackToLogin;

            // Refresh token cũng hết hạn: báo một lần rồi quay về màn hình đăng nhập
            APIClient.SessionExpired += OnSessionExpired;
            Closed += (_, _) => APIClient.SessionExpired -= OnSessionExpired;
        }

        private bool _isLeaving;

        private void OnSessionExpired()
        {
            if (_isLeaving) return;
            MessageBox.Show("Phiên đăng nhập đã hết hạn, vui lòng đăng nhập lại.", "Hết phiên đăng nhập",
                            MessageBoxButton.OK, MessageBoxImage.Warning);
            BackToLogin();
        }

        private void BackToLogin()
        {
            if (_isLeaving) return;
            _isLeaving = true;
            new LogInWindow().Show();
            Close();
        }
    }
}