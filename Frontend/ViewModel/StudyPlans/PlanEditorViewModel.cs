using Frontend.Model;
using System.Windows.Input;

namespace Frontend.ViewModel.StudyPlans
{
    // Hộp thoại tạo / chỉnh sửa lịch học
    class PlanEditorViewModel : BaseViewModel
    {
        private bool _hasTriedSave;

        public bool IsNew { get; }
        public string DialogTitle => IsNew ? "Tạo lịch học" : "Chỉnh sửa lịch học";
        public string SaveText => IsNew ? "Tạo lịch học" : "Lưu thay đổi";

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

        private string _titleError = "";
        public string TitleError { get => _titleError; set => SetProperty(ref _titleError, value); }

        private string _descriptionError = "";
        public string DescriptionError { get => _descriptionError; set => SetProperty(ref _descriptionError, value); }

        public PlanEditorViewModel(StudyPlan? existing, Action<PlanEditorViewModel> onSave, Action onCancel)
        {
            IsNew = existing == null;
            if (existing != null)
            {
                _title = existing.Title;
                _description = existing.Description;
                _isActive = existing.IsActive;
            }

            SaveCommand = new RelayCommand(_ =>
            {
                _hasTriedSave = true;
                if (ValidateTitle() & ValidateDescription()) onSave(this);
            });
            CancelCommand = new RelayCommand(_ => onCancel());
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
    }
}
