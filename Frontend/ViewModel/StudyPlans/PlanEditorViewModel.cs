using Frontend.DTO;
using Frontend.DTO.StudyPlans;
using Frontend.Model;
using System.Windows.Input;

namespace Frontend.ViewModel.StudyPlans
{
    // Hộp thoại tạo / sửa lịch học
    class PlanEditorViewModel : BaseViewModel
    {
        private bool _hasTriedSave;
        private readonly bool _isEditing;
        private readonly DateTime? _originalEndDate;    // null khi tạo mới

        public string DialogTitle => _isEditing ? "Sửa lịch học" : "Tạo lịch học";
        public string SaveText => IsSaving ? "Đang lưu…" : _isEditing ? "Lưu thay đổi" : "Tạo lịch học";

        public ICommand SaveCommand { get; }
        public ICommand CancelCommand { get; }

        private string _title = "";
        public string Title
        {
            get => _title;
            set { if (SetProperty(ref _title, value) && _hasTriedSave) ValidateTitle(); }
        }

        private string _description = "";
        public string Description
        {
            get => _description;
            set { if (SetProperty(ref _description, value) && _hasTriedSave) ValidateDescription(); }
        }

        private bool _isActive = true;
        public bool IsActive { get => _isActive; set => SetProperty(ref _isActive, value); }

        // Ngày kết thúc: mỗi ngày học là một dòng ở backend nên giới hạn 1 năm
        public DateTime MinEndDate { get; private set; } = DateTime.Today;
        public DateTime MaxEndDate { get; private set; } = DateTime.Today.AddYears(1);

        private DateTime? _endDate = DateTime.Today.AddMonths(3);
        public DateTime? EndDate
        {
            get => _endDate;
            set { if (SetProperty(ref _endDate, value) && _hasTriedSave) ValidateEndDate(); }
        }

        private bool _isSaving;
        public bool IsSaving
        {
            get => _isSaving;
            private set { if (SetProperty(ref _isSaving, value)) OnPropertyChanged(nameof(SaveText)); }
        }

        private string _titleError = "";
        public string TitleError { get => _titleError; set => SetProperty(ref _titleError, value); }

        private string _descriptionError = "";
        public string DescriptionError { get => _descriptionError; set => SetProperty(ref _descriptionError, value); }

        private string _endDateError = "";
        public string EndDateError { get => _endDateError; set => SetProperty(ref _endDateError, value); }

        // Lỗi chung khi lưu (mất mạng, lỗi máy chủ, …)
        private string _saveError = "";
        public string SaveError { get => _saveError; private set => SetProperty(ref _saveError, value); }

        // onSave gọi API, xong thì tự đóng hộp thoại; lỗi thì báo lại qua ShowServerError.
        // plan = null là tạo mới, khác null là sửa lịch đó
        public PlanEditorViewModel(StudyPlan? plan, Func<PlanEditorViewModel, Task> onSave, Action onCancel)
        {
            if (plan != null)
            {
                _isEditing = true;
                _title = plan.Title;
                _description = plan.Description;
                _isActive = plan.IsActive;

                // Lịch đã kết thúc vẫn giữ được ngày cũ, nên ngày cũ phải nằm trong khoảng chọn được
                DateTime endDate = plan.EndDate.ToDateTime(TimeOnly.MinValue);
                _originalEndDate = _endDate = endDate;
                if (endDate < MinEndDate) MinEndDate = endDate;
                if (endDate > MaxEndDate) MaxEndDate = endDate;
            }

            SaveCommand = new RelayCommand(async _ =>
            {
                _hasTriedSave = true;
                SaveError = "";
                if (!(ValidateTitle() & ValidateDescription() & ValidateEndDate())) return;

                IsSaving = true;
                try { await onSave(this); }
                finally
                {
                    IsSaving = false;
                    CommandManager.InvalidateRequerySuggested();
                }
            }, _ => !IsSaving);
            CancelCommand = new RelayCommand(_ => onCancel(), _ => !IsSaving);
        }

        public StudyPlanRequest ToRequest() => new()
        {
            Title = Title.Trim(),
            Description = string.IsNullOrWhiteSpace(Description) ? null : Description.Trim(),
            EndDate = DateOnly.FromDateTime(EndDate!.Value),
            IsActive = IsActive
        };

        public void ShowServerError<T>(APIResponse<T> result)
        {
            TitleError = result.GetFieldError("title");
            DescriptionError = result.GetFieldError("description");
            EndDateError = result.Code is ErrorCodes.StudyPlanEndDateInPast or ErrorCodes.StudyPlanEndDateBeforeTasks
                ? result.Message
                : result.GetFieldError("endDate");

            bool shownOnField = TitleError != "" || DescriptionError != "" || EndDateError != "";
            SaveError = shownOnField ? "" : StudyPlanViewModel.MessageOf(result, "Không lưu được lịch học.");
        }

        private bool ValidateTitle()
        {
            string value = Title.Trim();
            if (value == "") TitleError = "Vui lòng nhập tên lịch học";
            else if (value.Length > 100) TitleError = "Tên lịch học tối đa 100 ký tự";
            else TitleError = "";
            return TitleError == "";
        }

        private bool ValidateDescription()
        {
            DescriptionError = Description.Trim().Length > 255 ? "Mô tả tối đa 255 ký tự" : "";
            return DescriptionError == "";
        }

        private bool ValidateEndDate()
        {
            if (EndDate == null) EndDateError = "Vui lòng chọn ngày kết thúc";
            else if (EndDate.Value.Date == _originalEndDate) EndDateError = "";     // không đổi ngày thì luôn hợp lệ
            else if (EndDate.Value.Date < DateTime.Today) EndDateError = "Ngày kết thúc không được trước hôm nay";
            else if (EndDate.Value.Date > MaxEndDate) EndDateError = "Lịch học kéo dài tối đa 1 năm";
            else EndDateError = "";
            return EndDateError == "";
        }
    }
}
