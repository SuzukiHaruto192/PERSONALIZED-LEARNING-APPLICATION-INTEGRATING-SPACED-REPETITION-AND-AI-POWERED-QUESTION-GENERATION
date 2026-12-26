using System.Windows.Input;

namespace Frontend.ViewModel.StudyPlans
{
    // Hộp thoại xóa việc: chỉ xóa ngày đang chọn, hoặc xóa hẳn việc ở mọi ngày
    class TaskDeleteViewModel : BaseViewModel
    {
        public string TaskTitle { get; }
        public string DateText { get; }
        public bool HasOtherDays { get; }       // chỉ còn một ngày thì xóa ngày đó cũng là xóa hẳn việc
        public string DetailText { get; }

        public ICommand DeleteDayCommand { get; }
        public ICommand DeleteAllCommand { get; }
        public ICommand CancelCommand { get; }

        private bool _isBusy;
        public bool IsBusy { get => _isBusy; private set => SetProperty(ref _isBusy, value); }

        private string _error = "";
        public string Error { get => _error; private set => SetProperty(ref _error, value); }

        // onDeleteDay / onDeleteAll gọi API, xong thì tự đóng hộp thoại và trả về ""; lỗi thì trả về câu báo lỗi
        public TaskDeleteViewModel(TaskOccurrenceViewModel occurrence, int doneCount,
                                   Func<Task<string>> onDeleteDay, Func<Task<string>> onDeleteAll, Action onCancel)
        {
            TaskTitle = occurrence.Title;
            DateText = $"{StudyDays.LongName(occurrence.Date.DayOfWeek)}, ngày {StudyDays.FormatDate(occurrence.Date, "dd/MM/yyyy")}";

            int total = occurrence.Task.Dates.Count;
            HasOtherDays = total > 1;
            string done = doneCount > 0 ? $", gồm {doneCount} buổi đã hoàn thành" : "";
            DetailText = HasOtherDays
                ? $"Việc này có {total} buổi{done}. Xóa tất cả thì không thể khôi phục lại."
                : "Đây là buổi duy nhất của việc này nên việc sẽ bị xóa hẳn khỏi lịch.";

            DeleteDayCommand = new RelayCommand(async _ => await RunAsync(onDeleteDay), _ => !IsBusy);
            DeleteAllCommand = new RelayCommand(async _ => await RunAsync(onDeleteAll), _ => !IsBusy);
            CancelCommand = new RelayCommand(_ => onCancel(), _ => !IsBusy);
        }

        private async Task RunAsync(Func<Task<string>> delete)
        {
            IsBusy = true;
            Error = "";
            try { Error = await delete(); }
            finally
            {
                IsBusy = false;
                CommandManager.InvalidateRequerySuggested();
            }
        }
    }
}
