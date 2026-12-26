using Frontend.ViewModel;
using Frontend.ViewModel.Account;
using Frontend.ViewModel.LearnWithAI;
using Frontend.ViewModel.LearnWithFlashcard;
using Frontend.ViewModel.MyQuizzes;
using Frontend.ViewModel.StudyPlans;
using System.Diagnostics;
using System.Windows;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Threading;

namespace Frontend.View
{
    // Lần đầu mở một trang, WPF phải đọc XAML, biên dịch code (JIT) và nạp thư viện biểu đồ nên app bị đơ.
    // Lớp này làm trước việc đó: trong lúc người dùng còn ở màn hình đăng nhập, dựng thử từng trang trong một
    // cửa sổ ẩn rồi bỏ đi. Trang dùng thật vẫn do DataTemplate trong MainWindow tạo như cũ, chỉ là nhanh hơn.
    //
    // Thêm trang mới vào MainWindow thì thêm một dòng vào Screens.
    static class ScreenPreloader
    {
        // ViewModel tạo ở đây chỉ để dựng giao diện. Constructor của ViewModel không được gọi API (chưa đăng nhập)
        private static readonly Func<FrameworkElement>[] Screens =
        {
            () => new MainScreenUserControl { DataContext = new MainScreenViewModel() },   // hiện ngay sau đăng nhập nên làm trước
            () => new LearnWithAIUserControl { DataContext = new LearnWithAIViewModel() },
            () => new StatisticsUserControl { DataContext = new StatisticsViewModel() },
            () => new LearnWithFlashcardUserControl { DataContext = new LearnWithFlashcardViewModel() },
            () => new StudyPlanUserControl { DataContext = new StudyPlanViewModel() },
            () => new MyQuizzesUserControl { DataContext = new MyQuizzesViewModel() },
            () => new AccountUserControl { DataContext = new AccountViewModel() },
            () => new QuizSessionView(),
            () => new QuizResultView(),
        };

        // Đang gõ hoặc bấm chuột thì chờ yên tay chừng này rồi mới dựng tiếp, để ô đăng nhập không bị khựng
        private static readonly TimeSpan QuietTime = TimeSpan.FromMilliseconds(400);

        private static bool _started;
        private static long _lastInput;

        // LogInWindow gọi khi hiện xong; các lần sau (đăng xuất rồi vào lại) trả về ngay.
        // Lỗi ở đây chỉ làm mất phần chuẩn bị trước, không ảnh hưởng app
        public static async Task RunAsync()
        {
            if (_started) return;
            _started = true;

            InputManager.Current.PreProcessInput += OnInput;
            try
            {
                // WindowStyle = 0: không có WS_VISIBLE nên cửa sổ này không bao giờ hiện ra
                using var hidden = new HwndSource(new HwndSourceParameters("EngLearn.Preload", 1280, 720) { WindowStyle = 0 });
                foreach (var createScreen in Screens)
                {
                    await WaitUntilQuietAsync();
                    await PreloadAsync(hidden, createScreen);
                }
            }
            catch (Exception ex)
            {
                Debug.WriteLine($"[Preload] Dừng nạp sẵn: {ex.Message}");
            }
            finally
            {
                InputManager.Current.PreProcessInput -= OnInput;
            }
        }

        private static async Task PreloadAsync(HwndSource hidden, Func<FrameworkElement> createScreen)
        {
            var watch = Stopwatch.StartNew();
            FrameworkElement? screen = null;
            try
            {
                screen = createScreen();
                hidden.RootVisual = screen;
                screen.UpdateLayout();
                long blocked = watch.ElapsedMilliseconds;

                await Task.Delay(120);      // biểu đồ vẽ trễ một nhịp sau khi trang được gắn vào cửa sổ
                Debug.WriteLine($"[Preload] {screen.GetType().Name}: {blocked} ms");
            }
            catch (Exception ex)
            {
                Debug.WriteLine($"[Preload] Bỏ qua {screen?.GetType().Name}: {ex.Message}");
            }
            finally
            {
                hidden.RootVisual = null;
            }
        }

        private static async Task WaitUntilQuietAsync()
        {
            while (Stopwatch.GetElapsedTime(_lastInput) < QuietTime)
                await Task.Delay(100);
            await Dispatcher.Yield(DispatcherPriority.ApplicationIdle);
        }

        private static void OnInput(object sender, PreProcessInputEventArgs e)
        {
            if (e.StagingItem.Input is KeyEventArgs or TextCompositionEventArgs or MouseButtonEventArgs)
                _lastInput = Stopwatch.GetTimestamp();
        }
    }
}
