using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Threading;

namespace Frontend.View
{
    public partial class AudioPlayer : UserControl
    {
        private static readonly double[] Speeds = { 0.75, 1.0, 1.25 };

        public static readonly DependencyProperty SourceProperty = DependencyProperty.Register(
            nameof(Source), typeof(string), typeof(AudioPlayer), new PropertyMetadata(null, OnSourceChanged));

        public string? Source
        {
            get => (string?)GetValue(SourceProperty);
            set => SetValue(SourceProperty, value);
        }

        private readonly DispatcherTimer _timer = new() { Interval = TimeSpan.FromMilliseconds(250) };
        private bool _isPlaying;
        private bool _isDragging;
        private int _speedIndex = 1;

        public AudioPlayer()
        {
            InitializeComponent();
            _timer.Tick += (_, _) => UpdatePosition();
            Unloaded += (_, _) => { _timer.Stop(); media.Close(); _isPlaying = false; };
        }

        // Đổi sang bài nghe khác thì dừng và nạp lại từ đầu
        private static void OnSourceChanged(DependencyObject d, DependencyPropertyChangedEventArgs e)
        {
            var player = (AudioPlayer)d;
            player.media.Stop();
            player._isPlaying = false;
            player._timer.Stop();
            player.playGlyph.Text = "";
            player.seekSlider.Value = 0;
            player.timeText.Text = "00:00 / 00:00";
            player.statusText.Text = "🎧 Bấm phát để nghe";

            if (e.NewValue is string url && Uri.TryCreate(url, UriKind.Absolute, out var uri))
            {
                player.media.Source = uri;
                player.playButton.IsEnabled = true;
            }
            else
            {
                player.media.Source = null;
                player.playButton.IsEnabled = false;
            }
        }

        private void PlayPause_Click(object sender, RoutedEventArgs e)
        {
            if (media.Source == null) return;
            if (_isPlaying)
            {
                media.Pause();
                _isPlaying = false;
                _timer.Stop();
                playGlyph.Text = "";       // Play
                statusText.Text = "Đã tạm dừng";
            }
            else
            {
                media.SpeedRatio = Speeds[_speedIndex];
                media.Play();
                _isPlaying = true;
                _timer.Start();
                playGlyph.Text = "";       // Pause
                statusText.Text = "Đang phát…";
            }
        }

        private void Replay_Click(object sender, RoutedEventArgs e)
        {
            media.Position = TimeSpan.Zero;
            if (!_isPlaying) PlayPause_Click(sender, e);
        }

        private void Back5_Click(object sender, RoutedEventArgs e)
        {
            var target = media.Position - TimeSpan.FromSeconds(5);
            media.Position = target < TimeSpan.Zero ? TimeSpan.Zero : target;
            UpdatePosition();
        }

        private void Speed_Click(object sender, RoutedEventArgs e)
        {
            _speedIndex = (_speedIndex + 1) % Speeds.Length;
            media.SpeedRatio = Speeds[_speedIndex];
            speedText.Text = Speeds[_speedIndex].ToString("0.##", System.Globalization.CultureInfo.InvariantCulture) + "×";
        }

        private void Media_Opened(object sender, RoutedEventArgs e)
        {
            if (media.NaturalDuration.HasTimeSpan)
                seekSlider.Maximum = Math.Max(1, media.NaturalDuration.TimeSpan.TotalSeconds);
            UpdatePosition();
        }

        private void Media_Ended(object sender, RoutedEventArgs e)
        {
            media.Stop();
            _isPlaying = false;
            _timer.Stop();
            playGlyph.Text = "";
            statusText.Text = "Đã nghe xong, bấm phát để nghe lại";
            seekSlider.Value = 0;
        }

        private void Media_Failed(object? sender, ExceptionRoutedEventArgs e)
        {
            _isPlaying = false;
            _timer.Stop();
            playGlyph.Text = "";
            statusText.Text = "⚠ Không phát được audio, kiểm tra kết nối mạng rồi thử lại";
        }

        private void Seek_DragStarted(object sender, MouseButtonEventArgs e) => _isDragging = true;

        private void Seek_DragCompleted(object sender, MouseButtonEventArgs e)
        {
            _isDragging = false;
            media.Position = TimeSpan.FromSeconds(seekSlider.Value);
            UpdatePosition();
        }

        private void UpdatePosition()
        {
            var total = media.NaturalDuration.HasTimeSpan ? media.NaturalDuration.TimeSpan : TimeSpan.Zero;
            if (!_isDragging) seekSlider.Value = media.Position.TotalSeconds;
            timeText.Text = $"{media.Position:mm\\:ss} / {total:mm\\:ss}";
        }
    }
}
