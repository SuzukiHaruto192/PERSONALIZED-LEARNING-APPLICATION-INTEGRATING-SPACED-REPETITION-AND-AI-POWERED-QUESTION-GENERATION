using System.Collections.ObjectModel;
using System.ComponentModel;
using System.Runtime.CompilerServices;
using System.Windows.Data;
using System.Windows.Input;
using Frontend.DTO.Quiz;
using Frontend.Model;
using Frontend.View;
using Frontend.ViewModel.LearnWithAI;
using System.Windows;
using LiveChartsCore;
using LiveChartsCore.Defaults;
using LiveChartsCore.Kernel;
using LiveChartsCore.SkiaSharpView;
using LiveChartsCore.SkiaSharpView.Painting;
using SkiaSharp;

namespace Frontend.ViewModel
{
    enum ChartMetric { Score, Count, Duration }

    record SkillOption(TestType Type, string Display);
    record RangeOption(int Days, string Display);
    record MetricOption(ChartMetric Metric, string Display);
    record HistoryFilterOption(TestType? Type, string Display);

    class StatisticsViewModel : BaseViewModel
    {
        // Màu biểu đồ: một chuỗi dữ liệu nên chỉ cần một màu thương hiệu
        private static readonly SKColor Brand = SKColor.Parse("#0B3A82");
        private static readonly SKColor Muted = SKColor.Parse("#6B7A99");
        private static readonly SKColor GridColor = SKColor.Parse("#E3EAF6");

        private const int RecentDays = 90;          // API /attempts/recent cho tối đa 90 ngày
        private const int HistoryPageSize = 50;

        // Tab Thống kê: các lượt trong 90 ngày gần nhất, lọc 7/30/90 ngay trên máy
        private List<TestResult> _statsResults = new();
        // Tab Lịch sử: tải dần từng trang
        private readonly ObservableCollection<TestResult> _allResults = new();
        private int _nextHistoryPage;

        #region Trạng thái tải
        private bool _isLoading;
        public bool IsLoading { get => _isLoading; private set => SetProperty(ref _isLoading, value); }

        private string _loadError = "";
        public string LoadError { get => _loadError; private set => SetProperty(ref _loadError, value); }

        private bool _hasMoreHistory;
        public bool HasMoreHistory { get => _hasMoreHistory; private set => SetProperty(ref _hasMoreHistory, value); }

        private bool _isLoadingMore;
        public bool IsLoadingMore { get => _isLoadingMore; private set => SetProperty(ref _isLoadingMore, value); }

        private long _historyTotal;
        public long HistoryTotal { get => _historyTotal; private set => SetProperty(ref _historyTotal, value); }

        public ICommand ReloadCommand { get; }
        public ICommand LoadMoreHistoryCommand { get; }
        #endregion

        #region Xem lại chi tiết một bài làm (dùng lại màn Kết quả của Học với AI)
        private QuizResultViewModel? _detail;
        public QuizResultViewModel? Detail
        {
            get => _detail;
            private set { if (SetProperty(ref _detail, value)) OnPropertyChanged(nameof(IsDetailOpen)); }
        }
        public bool IsDetailOpen => Detail != null;

        private bool _isOpeningDetail;
        public bool IsOpeningDetail { get => _isOpeningDetail; private set => SetProperty(ref _isOpeningDetail, value); }

        public ICommand OpenDetailCommand { get; }      // tham số: TestResult

        // Lượt đang làm dở: hiện đầu tab Lịch sử, bấm "Làm tiếp" để mở lại đúng lượt đó
        private List<InProgressAttempt> _allInProgress = new();
        public ObservableCollection<InProgressAttempt> InProgress { get; } = new();

        private bool _hasInProgress;
        public bool HasInProgress { get => _hasInProgress; private set => SetProperty(ref _hasInProgress, value); }

        public ICommand ContinueAttemptCommand { get; }     // tham số: InProgressAttempt
        public event Action<long>? ContinueQuizRequested;   // quizId

        // MainWindow chuyển sang trang Học với AI để làm lại / tạo đề mới
        public event Action<QuizDto>? RetryQuizRequested;
        public event Action? NewQuizRequested;
        #endregion

        #region Tab
        private bool _isHistoryTab;
        public bool IsHistoryTab
        {
            get => _isHistoryTab;
            private set
            {
                if (SetProperty(ref _isHistoryTab, value))
                    OnPropertyChanged(nameof(IsStatsTab));
            }
        }
        public bool IsStatsTab => !IsHistoryTab;

        public ICommand ShowStatsTabCommand { get; }
        public ICommand ShowHistoryTabCommand { get; }
        #endregion

        #region Bộ lọc thống kê
        public IReadOnlyList<SkillOption> Skills { get; } = new[]
        {
            new SkillOption(TestType.Listening, "🎧  Listening"),
            new SkillOption(TestType.Reading,   "📖  Reading"),
            new SkillOption(TestType.Grammar,   "✏  Grammar"),
            new SkillOption(TestType.Writing,   "📝  Writing"),
        };

        public IReadOnlyList<RangeOption> Ranges { get; } = new[]
        {
            new RangeOption(7, "7 ngày"),
            new RangeOption(30, "30 ngày"),
            new RangeOption(90, "90 ngày"),
        };

        public IReadOnlyList<MetricOption> Metrics { get; } = new[]
        {
            new MetricOption(ChartMetric.Score, "Điểm"),
            new MetricOption(ChartMetric.Count, "Số đề"),
            new MetricOption(ChartMetric.Duration, "Thời gian"),
        };

        private SkillOption _selectedSkill;
        public SkillOption SelectedSkill
        {
            get => _selectedSkill;
            set { if (SetFilter(ref _selectedSkill, value)) RefreshStatistics(); }
        }

        private RangeOption _selectedRange;
        public RangeOption SelectedRange
        {
            get => _selectedRange;
            set { if (SetFilter(ref _selectedRange, value)) RefreshStatistics(); }
        }

        private MetricOption _selectedMetric;
        public MetricOption SelectedMetric
        {
            get => _selectedMetric;
            set { if (SetFilter(ref _selectedMetric, value)) RefreshStatistics(); }
        }
        #endregion

        #region Số liệu tóm tắt
        private int _testCount;
        public int TestCount 
        { 
            get => _testCount; 
            private set => SetProperty(ref _testCount, value); 
        }

        private string _totalDurationText = "";
        public string TotalDurationText 
        { 
            get => _totalDurationText; 
            private set => SetProperty(ref _totalDurationText, value); 
        }

        // Writing chấm theo band 0 - 9, kỹ năng khác thang 10
        public string ScoreUnitText => SelectedSkill.Type == TestType.Writing ? "/9" : "/10";

        private string _averageScoreText = "";
        public string AverageScoreText 
        { 
            get => _averageScoreText; 
            private set => SetProperty(ref _averageScoreText, value); 
        }
        #endregion

        #region Biểu đồ
        private ISeries[] _series = Array.Empty<ISeries>();
        public ISeries[] Series { get => _series; private set => SetProperty(ref _series, value); }

        private Axis[] _xAxes = { new Axis() };
        public Axis[] XAxes { get => _xAxes; private set => SetProperty(ref _xAxes, value); }

        private Axis[] _yAxes = { new Axis() };
        public Axis[] YAxes { get => _yAxes; private set => SetProperty(ref _yAxes, value); }

        private string _chartTitle = "";
        public string ChartTitle { get => _chartTitle; private set => SetProperty(ref _chartTitle, value); }

        private string _chartSubtitle = "";
        public string ChartSubtitle { get => _chartSubtitle; private set => SetProperty(ref _chartSubtitle, value); }

        private bool _hasChartData;
        public bool HasChartData { get => _hasChartData; private set => SetProperty(ref _hasChartData, value); }
        #endregion

        #region Lịch sử
        public IReadOnlyList<HistoryFilterOption> HistoryFilters { get; } = new[]
        {
            new HistoryFilterOption(null, "Tất cả"),
            new HistoryFilterOption(TestType.Listening, "🎧  Listening"),
            new HistoryFilterOption(TestType.Reading,   "📖  Reading"),
            new HistoryFilterOption(TestType.Grammar,   "✏  Grammar"),
            new HistoryFilterOption(TestType.Writing,   "📝  Writing"),
        };

        private HistoryFilterOption _selectedHistoryFilter;
        public HistoryFilterOption SelectedHistoryFilter
        {
            get => _selectedHistoryFilter;
            set
            {
                if (SetFilter(ref _selectedHistoryFilter, value))
                {
                    HistoryView.Refresh();
                    UpdateHistoryCount();
                    RefreshInProgress();
                }
            }
        }

        public ICollectionView HistoryView { get; }

        private int _historyCount;
        public int HistoryCount 
        { 
            get => _historyCount; 
            private set => SetProperty(ref _historyCount, value); 
        }
        #endregion

        public StatisticsViewModel()
        {
            _selectedSkill = Skills[0];
            _selectedRange = Ranges[1];          // mặc định 30 ngày
            _selectedMetric = Metrics[0];
            _selectedHistoryFilter = HistoryFilters[0];

            // View riêng cho Lịch sử: sắp xếp, nhóm theo tháng, lọc theo kỹ năng
            HistoryView = new ListCollectionView(_allResults);
            HistoryView.SortDescriptions.Add(
                new SortDescription(nameof(TestResult.CompletedAt), ListSortDirection.Descending));
            HistoryView.GroupDescriptions.Add(
                new PropertyGroupDescription(nameof(TestResult.CompletedAt), new MonthHeaderConverter()));
            HistoryView.Filter = o => o is TestResult r
                && (SelectedHistoryFilter.Type == null || r.Type == SelectedHistoryFilter.Type);

            ShowStatsTabCommand = new RelayCommand(_ => IsHistoryTab = false);
            ShowHistoryTabCommand = new RelayCommand(_ => IsHistoryTab = true);
            ReloadCommand = new RelayCommand(async _ => await LoadAsync(), _ => !IsLoading);
            LoadMoreHistoryCommand = new RelayCommand(async _ => await LoadMoreHistoryAsync(),
                                                      _ => HasMoreHistory && !IsLoadingMore && !IsLoading);
            OpenDetailCommand = new RelayCommand(async p => { if (p is TestResult r) await OpenDetailAsync(r); },
                                                 _ => !IsOpeningDetail);
            ContinueAttemptCommand = new RelayCommand(p => { if (p is InProgressAttempt a) ContinueQuizRequested?.Invoke(a.QuizId); });

            RefreshStatistics();
            UpdateHistoryCount();
        }

        // Không cho bộ lọc về trạng thái "không chọn gì" (Ctrl + click trên ListBox)
        private bool SetFilter<T>(ref T field, T value, [CallerMemberName] string? name = null) where T : class
        {
            if (value is null)
            {
                OnPropertyChanged(name);   // trả lại lựa chọn cũ cho giao diện
                return false;
            }
            return SetProperty(ref field, value, name);
        }

        private void RefreshStatistics()
        {
            int days = SelectedRange.Days;
            DateTime today = DateTime.Today;
            DateTime start = today.AddDays(-(days - 1));
            DateTime endExclusive = today.AddDays(1);

            // CompletedAt trong item ViewModel đã đổi sang giờ máy
            var items = _statsResults
                .Where(r => r.Type == SelectedSkill.Type
                         && r.CompletedAt.Date >= start
                         && r.CompletedAt.Date < endExclusive)
                .ToList();

            TestCount = items.Count;
            OnPropertyChanged(nameof(ScoreUnitText));
            TotalDurationText = FormatDuration(items.Where(r => r.DurationSeconds > 0).Sum(r => r.DurationSeconds));
            // Bài viết chưa chấm không có điểm: không tính vào trung bình
            var scored = items.Where(r => r.HasScore).ToList();
            AverageScoreText = scored.Count == 0 ? "–" : scored.Average(r => r.Score).ToString("0.0");
            HasChartData = (SelectedMetric.Metric == ChartMetric.Score ? scored : items).Count > 0;

            // 7 và 30 ngày gom theo ngày, 90 ngày gom theo tuần
            bool weekly = days > 30;
            int stepDays = weekly ? 7 : 1;
            var buckets = new List<(DateTime From, DateTime To, string Label)>();
            for (var d = start; d < endExclusive; d = d.AddDays(stepDays))
            {
                var to = d.AddDays(stepDays);
                if (to > endExclusive) to = endExclusive;
                buckets.Add((d, to, d.ToString("dd/MM")));
            }

            var points = new List<ObservablePoint>();
            for (int i = 0; i < buckets.Count; i++)
            {
                var inBucket = items
                    .Where(r => r.CompletedAt.Date >= buckets[i].From && r.CompletedAt.Date < buckets[i].To)
                    .ToList();

                switch (SelectedMetric.Metric)
                {
                    case ChartMetric.Score:
                        // Không làm bài thì không có điểm (không phải điểm 0): bỏ qua, đường nối thẳng qua
                        var scoredInBucket = inBucket.Where(r => r.HasScore).ToList();
                        if (scoredInBucket.Count > 0)
                            points.Add(new ObservablePoint(i, Math.Round(scoredInBucket.Average(r => r.Score), 1)));
                        break;
                    case ChartMetric.Count:
                        points.Add(new ObservablePoint(i, inBucket.Count));
                        break;
                    case ChartMetric.Duration:
                        points.Add(new ObservablePoint(i, Math.Round(inBucket.Where(r => r.DurationSeconds > 0).Sum(r => r.DurationSeconds) / 60.0)));
                        break;
                }
            }

            BuildChart(points, buckets.Select(b => b.Label).ToArray(), days, weekly);
        }

        private void BuildChart(List<ObservablePoint> points, string[] labels, int days, bool weekly)
        {
            var metric = SelectedMetric.Metric;
            bool isBand = SelectedSkill.Type == TestType.Writing;       // Writing chấm theo band 0 - 9
            string unit = metric switch
            {
                ChartMetric.Count => " đề",
                ChartMetric.Duration => " phút",
                _ => ""
            };

            string Tip(ChartPoint p)
            {
                int i = (int)p.Coordinate.SecondaryValue;
                string when = weekly ? $"Tuần từ {labels[i]}" : labels[i];
                return $"{when}: {p.Coordinate.PrimaryValue:0.#}{unit}";
            }

            ISeries series = metric == ChartMetric.Score
                ? new LineSeries<ObservablePoint>
                {
                    Values = points,
                    Name = isBand ? "Band trung bình" : "Điểm trung bình",
                    Stroke = new SolidColorPaint(Brand) { StrokeThickness = 2 },
                    Fill = null,
                    LineSmoothness = 0,
                    GeometrySize = 9,
                    GeometryStroke = new SolidColorPaint(Brand) { StrokeThickness = 2 },
                    GeometryFill = new SolidColorPaint(SKColors.White),
                    YToolTipLabelFormatter = p => Tip(p)
                }
                : new ColumnSeries<ObservablePoint>
                {
                    Values = points,
                    Name = metric == ChartMetric.Count ? "Số đề" : "Thời gian",
                    Fill = new SolidColorPaint(Brand),
                    Rx = 4,
                    Ry = 4,
                    MaxBarWidth = 26,
                    Padding = 2,
                    YToolTipLabelFormatter = p => Tip(p)
                };

            Series = new[] { series };

            // 30 ngày: chỉ ghi nhãn mỗi 5 ngày cho khỏi chồng chữ
            int labelStep = days == 30 ? 5 : 1;
            XAxes = new[]
            {
                new Axis
                {
                    MinLimit = -0.5,
                    MaxLimit = labels.Length - 0.5,
                    MinStep = 1,
                    ForceStepToMin = true,
                    Labeler = v =>
                    {
                        int i = (int)Math.Round(v);
                        return i >= 0 && i < labels.Length && i % labelStep == 0 ? labels[i] : "";
                    },
                    LabelsPaint = new SolidColorPaint(Muted),
                    TextSize = 12,
                    SeparatorsPaint = null
                }
            };

            YAxes = new[]
            {
                new Axis
                {
                    MinLimit = 0,
                    MaxLimit = metric == ChartMetric.Score ? (isBand ? 9 : 10) : null,
                    MinStep = metric == ChartMetric.Score ? (isBand ? 3 : 2) : 1,
                    Labeler = v => metric == ChartMetric.Duration ? $"{v:0}p" : $"{v:0.#}",
                    LabelsPaint = new SolidColorPaint(Muted),
                    TextSize = 12,
                    SeparatorsPaint = new SolidColorPaint(GridColor) { StrokeThickness = 1 }
                }
            };

            string per = weekly ? "theo tuần" : "theo ngày";
            (ChartTitle, ChartSubtitle) = metric switch
            {
                ChartMetric.Score => ($"{(isBand ? "Band" : "Điểm")} trung bình {per}",
                                      $"{(isBand ? "Thang band 9" : "Thang điểm 10")} · những ngày không làm bài được bỏ qua"),
                ChartMetric.Count => ($"Số đề đã làm {per}", ""),
                _ => ($"Thời gian học {per}", "Đơn vị: phút")
            };
        }

        private void UpdateHistoryCount()
        {
            HistoryCount = _allResults.Count(r =>
                SelectedHistoryFilter.Type == null || r.Type == SelectedHistoryFilter.Type);
        }

        private static string FormatDuration(int totalSeconds)
        {
            var t = TimeSpan.FromSeconds(totalSeconds);
            if (t.TotalHours >= 1) return $"{(int)t.TotalHours} giờ {t.Minutes} phút";
            return $"{t.Minutes} phút";
        }

        #region Tải dữ liệu từ Backend
        // Gọi mỗi lần mở trang để thấy ngay bài vừa nộp
        public async Task LoadAsync()
        {
            if (IsLoading) return;
            IsLoading = true;
            LoadError = "";
            try
            {
                var recentTask = QuizApi.GetRecentAttemptsAsync(RecentDays);
                var pageTask = QuizApi.GetAttemptsAsync(0, HistoryPageSize);
                var inProgressTask = QuizApi.GetInProgressAttemptsAsync();
                await Task.WhenAll(recentTask, pageTask, inProgressTask);
                var recent = recentTask.Result;
                var page = pageTask.Result;

                if (!recent.IsSuccess || !page.IsSuccess)
                {
                    var failed = !recent.IsSuccess ? recent.Message : page.Message;
                    LoadError = string.IsNullOrWhiteSpace(failed) ? "Không tải được kết quả học tập." : failed;
                    return;
                }

                _statsResults = AttemptMapper.ToTestResults(recent.Data);

                _allResults.Clear();
                foreach (var r in AttemptMapper.ToTestResults(page.Data?.Content)) _allResults.Add(r);
                HistoryTotal = page.Data?.TotalElements ?? _allResults.Count;
                _nextHistoryPage = 1;
                HasMoreHistory = (page.Data?.Content.Count ?? 0) == HistoryPageSize && _allResults.Count < HistoryTotal;

                // Lỗi riêng phần làm dở thì bỏ qua, không chặn cả trang
                var inProgress = inProgressTask.Result;
                _allInProgress = inProgress.IsSuccess
                    ? (inProgress.Data ?? new()).Select(AttemptMapper.ToInProgress).OfType<InProgressAttempt>().ToList()
                    : new();

                RefreshStatistics();
                UpdateHistoryCount();
                RefreshInProgress();
            }
            finally
            {
                IsLoading = false;
                CommandManager.InvalidateRequerySuggested();
            }
        }

        // Lọc theo kỹ năng giống danh sách lịch sử
        private void RefreshInProgress()
        {
            InProgress.Clear();
            foreach (var a in _allInProgress.Where(a => SelectedHistoryFilter.Type == null || a.Type == SelectedHistoryFilter.Type))
                InProgress.Add(a);
            HasInProgress = InProgress.Count > 0;
        }

        private async Task LoadMoreHistoryAsync()
        {
            if (IsLoadingMore || !HasMoreHistory) return;
            IsLoadingMore = true;
            try
            {
                var page = await QuizApi.GetAttemptsAsync(_nextHistoryPage, HistoryPageSize);
                if (!page.IsSuccess || page.Data == null)
                {
                    MessageBox.Show(page.Message, "Không tải thêm được", MessageBoxButton.OK, MessageBoxImage.Warning);
                    return;
                }

                // Có bài mới nộp giữa chừng thì trang sau có thể lặp lại lượt cũ: bỏ qua lượt đã có
                var known = _allResults.Select(r => r.AttemptId).ToHashSet();
                foreach (var r in AttemptMapper.ToTestResults(page.Data.Content))
                    if (known.Add(r.AttemptId)) _allResults.Add(r);

                _nextHistoryPage++;
                HistoryTotal = page.Data.TotalElements;
                HasMoreHistory = page.Data.Content.Count == HistoryPageSize && _allResults.Count < HistoryTotal;
                UpdateHistoryCount();
            }
            finally
            {
                IsLoadingMore = false;
                CommandManager.InvalidateRequerySuggested();
            }
        }

        // Cũng dùng cho nút "Xem chi tiết" ở Màn hình chính
        public async Task OpenDetailAsync(TestResult result)
        {
            if (result.QuizId == 0) return;
            IsOpeningDetail = true;
            try
            {
                var history = await QuizApi.GetQuizAttemptsAsync(result.QuizId);
                var attempt = history.Data?.Attempts.FirstOrDefault(a => a.Id == result.AttemptId);
                if (!history.IsSuccess || history.Data?.Quiz == null || attempt == null)
                {
                    MessageBox.Show(string.IsNullOrWhiteSpace(history.Message) ? "Không tải được bài làm này." : history.Message,
                                    "Xem lại bài làm", MessageBoxButton.OK, MessageBoxImage.Warning);
                    return;
                }

                QuizDto quiz = history.Data.Quiz;
                Detail = new QuizResultViewModel(quiz, attempt,
                    retry: () => { Detail = null; RetryQuizRequested?.Invoke(quiz); },
                    newQuiz: () => { Detail = null; NewQuizRequested?.Invoke(); },
                    back: () => Detail = null,
                    onGraded: () => _ = LoadAsync());
            }
            finally
            {
                IsOpeningDetail = false;
                CommandManager.InvalidateRequerySuggested();
            }
        }
        #endregion
    }
}