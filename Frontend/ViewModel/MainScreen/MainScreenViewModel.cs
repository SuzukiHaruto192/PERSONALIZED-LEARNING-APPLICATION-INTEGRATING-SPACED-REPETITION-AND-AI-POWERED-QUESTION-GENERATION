using Frontend.DTO.Quiz;
using Frontend.Model;
using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.Globalization;
using System.Linq;
using System.Text;
using System.Threading.Tasks;
using System.Windows.Input;

namespace Frontend.ViewModel
{
    class MainScreenViewModel : BaseViewModel
    {
        public ICommand TaskCompleteCommand { get; }

        #region Properties
        public ObservableCollection<StudyScheduleViewModel> TodaySchedule {  get; } = new ObservableCollection<StudyScheduleViewModel>();
        public ObservableCollection<TestResultItemViewModel> NewestResults { get; } = new ObservableCollection<TestResultItemViewModel>();
        #endregion

        public MainScreenViewModel() 
        {
            TaskCompleteCommand = new RelayCommand(ExecuteTaskComplete);

            //Du lieu mau
            var studyScheduleData = new List<StudySchedule>()
            {
                new() { Title = "Từ vựng",   Duration = "20 phút", Frequency="Hằng ngày", IsDone = true },
                new() { Title = "Listening", Duration = "30 phút", Frequency ="Thứ 2, 3, 4" },
                new() { Title = "Writing",   Duration = "45 phút", Frequency = "Chủ nhật"},
                new() { Title = "Speaking với AI", Duration = "15 phút", Frequency="Thứ 6" }
            };

            //end du lieu mau

            foreach (var item in studyScheduleData)
            {
                TodaySchedule.Add(new StudyScheduleViewModel(item));
            }

        }

        // "Kết quả luyện thi mới nhất": 6 lượt nộp gần nhất từ Backend
        public async Task LoadNewestResultsAsync()
        {
            var result = await QuizApi.GetAttemptsAsync(0, 6);
            if (!result.IsSuccess || result.Data == null) return;   // lỗi thì giữ nguyên danh sách cũ

            NewestResults.Clear();
            foreach (var item in AttemptMapper.ToTestResults(result.Data.Content))
                NewestResults.Add(new TestResultItemViewModel(item));
        }

        private void ExecuteTaskComplete(object? parameter)
        {
            if (parameter is StudyScheduleViewModel item)
                item.IsDone = !item.IsDone;
        }
    }
}
