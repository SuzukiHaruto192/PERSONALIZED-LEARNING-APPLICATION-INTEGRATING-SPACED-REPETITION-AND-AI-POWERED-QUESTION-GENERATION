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

        public DayColumnViewModel(DateOnly date)
        {
            Date = date;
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
        private readonly Action _onChanged;

        public StudyTask Task { get; }
        public DateOnly Date { get; }

        public TaskOccurrenceViewModel(StudyPlan plan, StudyTask task, DateOnly date, Action onChanged)
        {
            _plan = plan;
            Task = task;
            Date = date;
            _onChanged = onChanged;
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
                if (value == IsDone) return;
                var key = new TaskCompletion(Task.Id, Date);
                if (value) _plan.Completions.Add(key);
                else _plan.Completions.Remove(key);

                OnPropertyChanged();
                _onChanged();
            }
        }
    }
}
