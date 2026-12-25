using Frontend.ViewModel;
using System.ComponentModel;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Shapes;
using System.Windows.Threading;
using Path = System.Windows.Shapes.Path;

namespace Frontend.View
{
    // Chuyển động của màn hình đăng nhập / đăng ký, tách khỏi phần xử lý ở LogInWindow.xaml.cs:
    //   1. Mở màn hình: đường cong trí nhớ vẽ dần từ trái sang, mốc ôn nảy lên khi nét vẽ chạm tới, chồng thẻ xoè ra
    //   2. Sau đó: chấm trắng trôi xuống theo đường quên, tới mốc ôn thì bật lại lên đỉnh
    //   3. Đổi đăng nhập / đăng ký: lật thẻ
    //   4. Nhập thiếu hoặc sai mật khẩu: thẻ lắc nhẹ
    public partial class LogInWindow
    {
        private static readonly TimeSpan RevealTime = TimeSpan.FromSeconds(1.5);

        // false: luôn chạy chuyển động. true: Windows tắt "Animation effects" thì hiện ngay ở trạng thái cuối
        private static readonly bool FollowWindowsSetting = false;

        private static bool MotionEnabled => !FollowWindowsSetting || SystemParameters.ClientAreaAnimation;

        private Ellipse[] reviewDots = Array.Empty<Ellipse>();
        private Storyboard? memoryLoop;     // khác null khi chấm trắng đang chạy
        private bool shakeOnError;          // vừa bấm nút chính, lỗi hiện ra thì lắc thẻ
        private bool isClosed;

        private void InitializeMotion()
        {
            reviewDots = memoryCurve.Children.OfType<Ellipse>().OrderBy(Grid.GetColumn).ToArray();
            foreach (var dot in reviewDots) dot.RenderTransform = new ScaleTransform();

            if (MotionEnabled) Loaded += (_, _) => HideBeforeIntro();
            ContentRendered += async (_, _) =>
            {
                if (MotionEnabled)
                {
                    PlayIntro();
                    await Task.Delay(RevealTime + TimeSpan.FromMilliseconds(100));
                    memoryCurve.Clip = null;
                }

                // Dựng sẵn các trang chiếm luồng giao diện từng nhịp, chạy cùng lúc thì chuyển động bị giật
                await ScreenPreloader.RunAsync();
                if (MotionEnabled && !isClosed) StartMemoryDot();
            };

            // Đổi kích thước cửa sổ thì đường đi của chấm trắng cũng đổi
            memoryCurve.SizeChanged += (_, _) => { if (memoryLoop != null) StartMemoryDot(); };

            btnMain.Click += (_, _) =>
            {
                shakeOnError = true;
                // Bấm lại khi lỗi cũ còn nguyên: ViewModel không báo thay đổi nên tự kiểm tra
                Dispatcher.BeginInvoke(DispatcherPriority.Input, ShakeIfError);
            };
            viewModel.PropertyChanged += ShakeOnNewError;

            Closed += (_, _) =>
            {
                isClosed = true;
                StopMemoryDot();        // không gỡ thì đồng hồ lặp vẫn chạy ngầm sau khi vào app
            };
        }

        #region 1. Mở màn hình
        private void HideBeforeIntro()
        {
            memoryCurve.Clip = new RectangleGeometry(new Rect(0, 0, 0, 0));
            foreach (var dot in reviewDots) SetScale(dot, 0);
            backCardTilt.Angle = middleCardTilt.Angle = 0;
        }

        private void PlayIntro()
        {
            // Mốc ôn nhô ra ngoài mép trái 11px nên khung lộ dần bắt đầu từ -20
            const double Bleed = 20;
            double fullWidth = memoryCurve.ActualWidth + Bleed * 2;
            var hidden = new Rect(-Bleed, -Bleed, 0, memoryCurve.ActualHeight + Bleed * 2);
            var shown = hidden;
            shown.Width = fullWidth;

            var reveal = new RectangleGeometry(hidden);
            memoryCurve.Clip = reveal;
            reveal.BeginAnimation(RectangleGeometry.RectProperty, new RectAnimation(hidden, shown, RevealTime)
            {
                EasingFunction = new SineEase { EasingMode = EasingMode.EaseInOut }
            });

            double x = Bleed;
            for (int i = 0; i < reviewDots.Length; i++)
            {
                // Nghịch đảo của SineEase EaseInOut: lúc nào khung lộ dần đi tới toạ độ x
                double arrival = Math.Acos(1 - 2 * x / fullWidth) / Math.PI;
                PopIn(reviewDots[i], RevealTime * arrival);
                x += memoryCurve.ColumnDefinitions[i].ActualWidth;
            }

            FanOutCards();
        }

        private static void PopIn(Ellipse dot, TimeSpan start)
        {
            var pop = new DoubleAnimationUsingKeyFrames();
            pop.KeyFrames.Add(new DiscreteDoubleKeyFrame(0, TimeSpan.Zero));
            pop.KeyFrames.Add(new DiscreteDoubleKeyFrame(0, start));
            pop.KeyFrames.Add(new EasingDoubleKeyFrame(1, start + TimeSpan.FromMilliseconds(380),
                                                       new BackEase { EasingMode = EasingMode.EaseOut, Amplitude = 0.9 }));
            SetScale(dot, 1);
            dot.RenderTransform.BeginAnimation(ScaleTransform.ScaleXProperty, pop);
            dot.RenderTransform.BeginAnimation(ScaleTransform.ScaleYProperty, pop);
        }

        private static void SetScale(Ellipse dot, double scale)
        {
            var transform = (ScaleTransform)dot.RenderTransform;
            transform.ScaleX = transform.ScaleY = scale;
        }

        // Hai thẻ dưới xoè ra từ sau thẻ trên cùng
        private void FanOutCards()
        {
            FanOut(middleCardTilt, -3, 420);
            FanOut(backCardTilt, -6, 560);
        }

        private static void FanOut(RotateTransform card, double angle, int milliseconds)
        {
            card.Angle = angle;
            card.BeginAnimation(RotateTransform.AngleProperty, new DoubleAnimation(0, angle, TimeSpan.FromMilliseconds(milliseconds))
            {
                EasingFunction = new BackEase { EasingMode = EasingMode.EaseOut, Amplitude = 0.6 }
            });
        }
        #endregion

        #region 2. Chấm trắng chạy theo đường cong
        private void StartMemoryDot()
        {
            StopMemoryDot();
            double height = memoryCurve.RowDefinitions[1].ActualHeight;
            double speed = memoryCurve.ActualWidth / 14;        // px mỗi giây: đi hết bề ngang trong 14 giây
            if (height <= 0 || speed <= 0) return;

            const double RiseSeconds = 0.3;
            const double RestSeconds = 2.5;
            const double LastPart = 0.2;                        // đoạn cuối đi 20% rồi mờ dần, trước khi chui vào sau thẻ

            var x = new DoubleAnimationUsingKeyFrames();
            var y = new DoubleAnimationUsingKeyFrames();
            var loop = new Storyboard { RepeatBehavior = RepeatBehavior.Forever };

            double time = 0, left = 0;
            var segments = memoryCurve.Children.OfType<Path>().OrderBy(Grid.GetColumn).ToArray();
            for (int i = 0; i < segments.Length; i++)
            {
                double width = memoryCurve.ColumnDefinitions[i].ActualWidth;
                bool isLast = i == segments.Length - 1;

                // Tới mốc ôn: bật từ đáy lên đỉnh, chấm vàng ở mốc đó phồng lên
                if (i > 0)
                {
                    time += RiseSeconds;
                    x.KeyFrames.Add(new LinearDoubleKeyFrame(left, Seconds(time)));
                    y.KeyFrames.Add(new EasingDoubleKeyFrame(0, Seconds(time), new CubicEase { EasingMode = EasingMode.EaseOut }));
                    AddPulse(loop, reviewDots[i], time - 0.08);
                }

                // Trôi xuống theo đúng đường cong Bezier của đoạn này
                double start = time;
                foreach (Point p in SampleCurve(segments[i]))
                {
                    if (isLast && p.X > LastPart) break;
                    time = start + width * p.X / speed;
                    x.KeyFrames.Add(new LinearDoubleKeyFrame(left + width * p.X, Seconds(time)));
                    y.KeyFrames.Add(new LinearDoubleKeyFrame(height * p.Y, Seconds(time)));
                }
                left += width;
            }

            var opacity = new DoubleAnimationUsingKeyFrames();
            opacity.KeyFrames.Add(new DiscreteDoubleKeyFrame(0, TimeSpan.Zero));
            opacity.KeyFrames.Add(new LinearDoubleKeyFrame(1, Seconds(0.25)));
            opacity.KeyFrames.Add(new LinearDoubleKeyFrame(1, Seconds(time - 0.7)));
            opacity.KeyFrames.Add(new LinearDoubleKeyFrame(0, Seconds(time)));

            Add(loop, x, memoryDot, UIElement.RenderTransformProperty, TranslateTransform.XProperty);
            Add(loop, y, memoryDot, UIElement.RenderTransformProperty, TranslateTransform.YProperty);
            Add(loop, opacity, memoryDot, UIElement.OpacityProperty);
            loop.Duration = Seconds(time + RestSeconds);

            memoryLoop = loop;
            loop.Begin(this, isControllable: true);
        }

        private void StopMemoryDot()
        {
            memoryLoop?.Remove(this);
            memoryLoop = null;
        }

        // Các điểm trên đường cong của một đoạn, toạ độ 0 – 1. Lấy thẳng từ XAML nên sửa hình thì chấm vẫn chạy đúng
        private static IEnumerable<Point> SampleCurve(Path segment)
        {
            const int Steps = 24;
            var curve = ((PathGeometry)segment.Data).Figures[0].Segments.OfType<BezierSegment>().First();
            for (int i = 0; i <= Steps; i++)
            {
                double t = (double)i / Steps, u = 1 - t;        // điểm đầu của Bezier luôn là (0,0)
                yield return new Point(
                    3 * u * u * t * curve.Point1.X + 3 * u * t * t * curve.Point2.X + t * t * t * curve.Point3.X,
                    3 * u * u * t * curve.Point1.Y + 3 * u * t * t * curve.Point2.Y + t * t * t * curve.Point3.Y);
            }
        }

        private static void AddPulse(Storyboard loop, Ellipse dot, double start)
        {
            foreach (var axis in new[] { ScaleTransform.ScaleXProperty, ScaleTransform.ScaleYProperty })
            {
                var pulse = new DoubleAnimationUsingKeyFrames();
                pulse.KeyFrames.Add(new DiscreteDoubleKeyFrame(1, TimeSpan.Zero));
                pulse.KeyFrames.Add(new DiscreteDoubleKeyFrame(1, Seconds(start)));
                pulse.KeyFrames.Add(new EasingDoubleKeyFrame(1.6, Seconds(start + 0.14), new QuadraticEase { EasingMode = EasingMode.EaseOut }));
                pulse.KeyFrames.Add(new EasingDoubleKeyFrame(1, Seconds(start + 0.6), new QuadraticEase { EasingMode = EasingMode.EaseInOut }));
                Add(loop, pulse, dot, UIElement.RenderTransformProperty, axis);
            }
        }

        private static void Add(Storyboard storyboard, Timeline animation, DependencyObject target, params DependencyProperty[] path)
        {
            Storyboard.SetTarget(animation, target);
            Storyboard.SetTargetProperty(animation,
                new PropertyPath(string.Join(".", path.Select((_, i) => $"({i})")), path.Cast<object>().ToArray()));
            storyboard.Children.Add(animation);
        }

        private static TimeSpan Seconds(double value) => TimeSpan.FromSeconds(value);
        #endregion

        #region 3. Lật thẻ
        // Ép bề ngang chồng thẻ về 0, đổi mặt thẻ, rồi mở ra lại
        private void FlipCard()
        {
            shakeOnError = false;
            if (!MotionEnabled)
            {
                ShowCurrentFace();
                return;
            }

            var fold = new DoubleAnimation(0, TimeSpan.FromMilliseconds(140))
            {
                EasingFunction = new QuadraticEase { EasingMode = EasingMode.EaseIn }
            };
            fold.Completed += (_, _) =>
            {
                ShowCurrentFace();
                cardFlip.BeginAnimation(ScaleTransform.ScaleXProperty, new DoubleAnimation(1, TimeSpan.FromMilliseconds(220))
                {
                    EasingFunction = new QuadraticEase { EasingMode = EasingMode.EaseOut }
                });
                FanOutCards();
            };
            cardFlip.BeginAnimation(ScaleTransform.ScaleXProperty, fold);
        }
        #endregion

        #region 4. Lắc thẻ khi có lỗi
        private bool HasError => viewModel.usernameError != "" || viewModel.passwordError != "" || viewModel.passwordConfirmError != ""
                              || viewModel.emailError != "" || viewModel.phoneNumberError != "";

        // Chỉ lắc cho lần bấm nút, không lắc khi lỗi đổi trong lúc đang gõ sửa
        private void ShakeOnNewError(object? sender, PropertyChangedEventArgs e)
        {
            if (e.PropertyName?.EndsWith("Error") == true) ShakeIfError();
        }

        private void ShakeIfError()
        {
            if (!shakeOnError || !HasError) return;
            shakeOnError = false;
            if (!MotionEnabled) return;

            var shake = new DoubleAnimationUsingKeyFrames();
            double[] offsets = { -10, 8, -5, 3, 0 };
            for (int i = 0; i < offsets.Length; i++)
                shake.KeyFrames.Add(new EasingDoubleKeyFrame(offsets[i], TimeSpan.FromMilliseconds(75 * (i + 1)),
                                                             new SineEase { EasingMode = EasingMode.EaseInOut }));
            cardShake.BeginAnimation(TranslateTransform.XProperty, shake);
        }
        #endregion
    }
}
