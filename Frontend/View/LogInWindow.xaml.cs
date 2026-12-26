using Frontend.ViewModel;
using System;
using System.ComponentModel;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Threading;

namespace Frontend.View
{
    public partial class LogInWindow : Window
    {
        private LogInWindowViewModel viewModel;

        // Mặt thẻ đang hiện: false = đăng nhập, true = đăng ký. Đổi ở giữa lúc lật, khi thẻ đang quay cạnh,
        // nên tách khỏi isRegisterMode (đổi ngay khi bấm)
        public static readonly DependencyProperty IsRegisterFaceProperty = DependencyProperty.Register(
            nameof(IsRegisterFace), typeof(bool), typeof(LogInWindow), new PropertyMetadata(false));

        public bool IsRegisterFace
        {
            get => (bool)GetValue(IsRegisterFaceProperty);
            set => SetValue(IsRegisterFaceProperty, value);
        }

        public LogInWindow()
        {
            InitializeComponent();

            viewModel = new LogInWindowViewModel();
            DataContext = viewModel;

            viewModel.ClearPassword += () =>
            {
                pwbPassword.Clear();
                pwbConfirmPassword.Clear();
            };

            viewModel.LoginSucceeded += () =>
            {
                new MainWindow().Show();
                Close();
            };

            viewModel.PropertyChanged += ViewModel_PropertyChanged;
            Loaded += (_, _) => txbUsername.Focus();
            InitializeMotion();
        }

        private void ViewModel_PropertyChanged(object? sender, PropertyChangedEventArgs e)
        {
            if (e.PropertyName == nameof(LogInWindowViewModel.isRegisterMode)) FlipCard();
        }

        private void ShowCurrentFace()
        {
            IsRegisterFace = viewModel.isRegisterMode;

            // Chờ ViewModel xoá / điền lại các ô xong mới đặt con trỏ. Vừa đăng ký xong thì tên đã điền sẵn: vào ô mật khẩu
            Dispatcher.BeginInvoke(DispatcherPriority.Input, () =>
            {
                if (viewModel.username == "") txbUsername.Focus();
                else pwbPassword.Focus();
            });
        }

        private void Button_Minimize(object sender, RoutedEventArgs e)
        {
            WindowState = WindowState.Minimized;
        }

        private void Button_Close(object sender, RoutedEventArgs e)
        {
            this.Close();
        }

        private void pwbPassword_PasswordChanged(object sender, RoutedEventArgs e)
        {
            viewModel.password = ((PasswordBox)sender).Password;   
        }

        private void pwbConfirmPassword_PasswordChanged(object sender, RoutedEventArgs e)
        {
            viewModel.passwordConfirm = ((PasswordBox)sender).Password;
        }
    }
}
