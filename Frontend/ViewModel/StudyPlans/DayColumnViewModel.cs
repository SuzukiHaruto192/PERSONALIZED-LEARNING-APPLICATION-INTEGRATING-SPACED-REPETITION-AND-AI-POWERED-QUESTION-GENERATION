using Frontend.Model;
using System.Collections.ObjectModel;

namespace Frontend.ViewModel.StudyPlans
{
    // Một cột ngày trong lưới tuần
    class DayColumnViewModel : BaseViewModel
    {
        public DateOnly Date { get; }
        public string DayName => StudyDays.LongName(Date.DayOfWeek);
        public string DateText => StudyDays.FormatDate(Date, "dd/MM");
        public bool IsToday => Date == StudyDays.Today;
        public bool IsPast => Date < StudyDays.Today;

        public ObservableCollection<TaskOccurrenceViewModel> Tasks { get; } = new();

        // Hiện dấu "+": không thêm việc vào ngày đã qua hoặc sau khi lịch kết thúc
        public bool CanAdd { get; }

        public DayColumnViewModel(DateOnly date, DateOnly planEndDate)
        {
            Date = date;
            CanAdd = date >= StudyDays.Today && date <= planEndDate;
        }

        public bool IsEmpty => Tasks.Count == 0;
        public int DoneCount => Tasks.Count(t => t.IsDone);
        public bool IsComplete => !IsEmpty && DoneCount == Tasks.Count;
        public double Progress => IsEmpty ? 0 : DoneCount * 100.0 / Tasks.Count;

        public string SummaryText => IsEmpty
            ? "Ngày nghỉ"
            : $"{DoneCount}/{Tasks.Count} việc · {StudyDays.FormatMinutes(Tasks.Sum(t => t.Task.DurationMinutes))}";

        public void Refresh()
        {
            OnPropertyChanged(nameof(IsEmpty));
            OnPropertyChanged(nameof(DoneCount));
            OnPropertyChanged(nameof(IsComplete));
            OnPropertyChanged(nameof(Progress));
            OnPropertyChanged(nameof(SummaryText));
        }
    }

    // Một việc cần làm vào một ngày cụ thể (ô tick trong lưới tuần)
    class TaskOccurrenceViewModel : BaseViewModel
    {
        private readonly StudyPlan _plan;
        private readonly Action<TaskOccurrenceViewModel> _onToggle;

        public StudyTask Task { get; }
        public DateOnly Date { get; }

        public TaskOccurrenceViewModel(StudyPlan plan, StudyTask task, DateOnly date,
                                       Action<TaskOccurrenceViewModel> onToggle)
        {
            _plan = plan;
            Task = task;
            Date = date;
            _onToggle = onToggle;
        }

        public string Title => Task.Title;
        public string DurationText => StudyDays.FormatMinutes(Task.DurationMinutes);

        // Không cho tick trước những ngày chưa tới
        public bool CanCheck => Date <= StudyDays.Today;

        public bool IsDone
        {
            get => _plan.Completions.Contains(new TaskCompletion(Task.Id, Date));
            set
            {
                // StudyPlanViewModel gọi API rồi cập nhật Completions; ô tick luôn hiện theo Completions
                if (value != IsDone) _onToggle(this);
                OnPropertyChanged();
            }
        }

        public void Refresh() => OnPropertyChanged(nameof(IsDone));
    }
}
