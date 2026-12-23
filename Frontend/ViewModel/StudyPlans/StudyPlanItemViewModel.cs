using Frontend.Model;

namespace Frontend.ViewModel.StudyPlans
{
    // Một dòng trong danh sách lịch học bên trái
    class StudyPlanItemViewModel : BaseViewModel
    {
        public StudyPlan Model { get; private set; }

        public StudyPlanItemViewModel(StudyPlan model)
        {
            Model = model;
        }

        // Thay bằng dữ liệu mới tải về mà vẫn giữ dòng đang chọn
        public void Replace(StudyPlan model)
        {
            Model = model;
            Refresh();
        }

        public string Title => Model.Title;
        public string Description => Model.Description;
        public bool HasDescription => !string.IsNullOrWhiteSpace(Model.Description);
        public string TaskCountText => Model.Tasks.Count == 0 ? "Chưa có việc nào" : $"{Model.Tasks.Count} việc";

        public string EndDateText => Model.EndDate < StudyDays.Today
            ? $"Đã kết thúc ngày {StudyDays.FormatDate(Model.EndDate, "dd/MM/yyyy")}"
            : $"Kết thúc ngày {StudyDays.FormatDate(Model.EndDate, "dd/MM/yyyy")}";

        // Bật / tắt trong hộp thoại sửa lịch học
        public bool IsActive => Model.IsActive;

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

        // Gọi sau khi dữ liệu của lịch thay đổi
        public void Refresh()
        {
            OnPropertyChanged(nameof(Title));
            OnPropertyChanged(nameof(Description));
            OnPropertyChanged(nameof(HasDescription));
            OnPropertyChanged(nameof(TaskCountText));
            OnPropertyChanged(nameof(EndDateText));
            OnPropertyChanged(nameof(IsActive));
            OnPropertyChanged(nameof(StatusText));
        }
    }
}
