using Frontend.Model;

namespace Frontend.ViewModel.StudyPlans
{
    // Một dòng trong danh sách lịch học bên trái
    class StudyPlanItemViewModel : BaseViewModel
    {
        public StudyPlan Model { get; }

        public StudyPlanItemViewModel(StudyPlan model)
        {
            Model = model;
        }

        public string Title => Model.Title;
        public string Description => Model.Description;
        public bool HasDescription => !string.IsNullOrWhiteSpace(Model.Description);
        public string TaskCountText => Model.Tasks.Count == 0 ? "Chưa có việc nào" : $"{Model.Tasks.Count} việc lặp lại";

        // Bật/tắt "Đang áp dụng"
        public event Action<StudyPlanItemViewModel>? ActiveChanged;
        public bool IsActive
        {
            get => Model.IsActive;
            set
            {
                if (Model.IsActive == value) return;
                Model.IsActive = value;
                OnPropertyChanged();
                OnPropertyChanged(nameof(StatusText));
                ActiveChanged?.Invoke(this);
            }
        }

        public string StatusText => IsActive ? "Đang áp dụng" : "Tạm dừng";

        // % hoàn thành của tuần đang xem
        private double _weekProgress;
        public double WeekProgress { get => _weekProgress; private set => SetProperty(ref _weekProgress, value); }

        private string _weekProgressText = "";
        public string WeekProgressText { get => _weekProgressText; private set => SetProperty(ref _weekProgressText, value); }

        public void UpdateWeek(DateOnly weekStart)
        {
            var (done, total, _) = StudyDays.CountWeek(Model, weekStart);
            WeekProgress = total == 0 ? 0 : done * 100.0 / total;
            WeekProgressText = total == 0 ? "—" : $"{WeekProgress:0}%";
        }

        // Gọi sau khi sửa tên, mô tả hoặc danh sách việc
        public void Refresh()
        {
            OnPropertyChanged(nameof(Title));
            OnPropertyChanged(nameof(Description));
            OnPropertyChanged(nameof(HasDescription));
            OnPropertyChanged(nameof(TaskCountText));
        }
    }
}
