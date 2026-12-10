using System.IO;
using System.Net.Http;
using System.Security.Cryptography;
using System.Text;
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

        // Tải audio về máy trước rồi mới phát: MediaElement phát trực tiếp link https (Cloudinary chuyển .mp3 khi
        // được gọi lần đầu) hay bị treo hoặc lỗi không rõ lý do, và khi lỗi cũng không biết vì sao.
        private static readonly HttpClient Download = new() { Timeout = TimeSpan.FromSeconds(90) };
        private static readonly string CacheDir = Path.Combine(Path.GetTempPath(), "EngLearn", "audio");

        private readonly DispatcherTimer _timer = new() { Interval = TimeSpan.FromMilliseconds(250) };
        private int _loadVersion;           // bỏ qua kết quả tải cũ khi đã đổi sang bài nghe khác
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

            player.media.Source = null;
            player.playButton.IsEnabled = false;
            if (e.NewValue is string url && Uri.TryCreate(url, UriKind.Absolute, out var uri))
                _ = player.LoadAudioAsync(uri);
            else
                player.statusText.Text = "Bài nghe này chưa có audio";
        }

        private async Task LoadAudioAsync(Uri uri)
        {
            int version = ++_loadVersion;
            statusText.Text = "Đang tải audio…";
            try
            {
                string path = await GetLocalFileAsync(uri);
                if (version != _loadVersion) return;
                media.Source = new Uri(path);
                playButton.IsEnabled = true;
                statusText.Text = "🎧 Bấm phát để nghe";
            }
            catch (HttpRequestException ex)
            {
                if (version != _loadVersion) return;
                statusText.Text = ex.StatusCode is System.Net.HttpStatusCode code
                    ? $"⚠ Không tải được audio (máy chủ lưu trữ trả lỗi {(int)code})"
                    : "⚠ Không tải được audio, kiểm tra kết nối mạng";
            }
            catch (TaskCanceledException)
            {
                if (version != _loadVersion) return;
                statusText.Text = "⚠ Tải audio quá lâu, thử lại sau";
            }
            catch (IOException ex)
            {
                if (version != _loadVersion) return;
                statusText.Text = $"⚠ Không lưu được audio tạm: {ex.Message}";
            }
        }

        // Tải 1 lần, các lần sau dùng lại file trong thư mục Temp
        private static async Task<string> GetLocalFileAsync(Uri uri)
        {
            Directory.CreateDirectory(CacheDir);
            string hash = Convert.ToHexString(SHA1.HashData(Encoding.UTF8.GetBytes(uri.AbsoluteUri)));
            string ext = Path.GetExtension(uri.AbsolutePath);
            if (string.IsNullOrEmpty(ext)) ext = ".mp3";
            string path = Path.Combine(CacheDir, hash + ext);
            if (File.Exists(path) && new FileInfo(path).Length > 0) return path;

            using var response = await Download.GetAsync(uri);
            response.EnsureSuccessStatusCode();
            byte[] data = await response.Content.ReadAsByteArrayAsync();
            string temp = path + ".part";
            await File.WriteAllBytesAsync(temp, data);
            File.Move(temp, path, overwrite: true);
            return path;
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
            // Thường gặp: Windows bản "N" thiếu Media Feature Pack, hoặc Windows Media Player bị tắt
            string reason = e.ErrorException?.Message ?? "không rõ lỗi";
            statusText.Text = $"⚠ Không phát được audio: {reason}";
            statusText.ToolTip = "Nếu dùng Windows bản N, hãy cài Media Feature Pack (Settings → Apps → Optional features). "
                               + "Kiểm tra thêm Windows Media Player trong Turn Windows features on or off.";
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
