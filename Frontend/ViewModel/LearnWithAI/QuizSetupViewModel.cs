using Frontend.DTO;
using Frontend.DTO.Quiz;
using System.Collections.ObjectModel;
using System.Windows.Input;

namespace Frontend.ViewModel.LearnWithAI
{
    // Một chủ đề có sẵn (chip bấm chọn)
    public class TopicOption : BaseViewModel
    {
        public long Id { get; }
        public string Name { get; }
        public string NameEn { get; }
        public string? Description { get; }
        public string? Level { get; }
        public bool HasLevel => !string.IsNullOrWhiteSpace(Level);
        public bool HasNameEn => !string.IsNullOrWhiteSpace(NameEn) && NameEn != Name;
        public string ToolTip => string.IsNullOrWhiteSpace(NameEn) ? Name : $"{Name} · {NameEn}";
        public TopicGroupOption? Group { get; set; }

        public TopicOption(TopicDto dto)
        {
            Id = dto.Id;
            Name = string.IsNullOrWhiteSpace(dto.NameVi) ? dto.NameEn : dto.NameVi;
            NameEn = dto.NameEn;
            Description = dto.Description;
            Level = dto.Level;
        }

        private bool _isSelected;
        public bool IsSelected { get => _isSelected; set => SetProperty(ref _isSelected, value); }
    }

    // Một nhóm chủ đề (tab ngang phía trên danh sách chủ đề)
    public class TopicGroupOption : BaseViewModel
    {
        public string Name { get; init; } = "";
        public string Icon { get; init; } = "";
        public List<TopicOption> Topics { get; init; } = new();
        public int Count => Topics.Count;

        private bool _isSelected;
        public bool IsSelected { get => _isSelected; set => SetProperty(ref _isSelected, value); }

        // Chủ đề đang chọn nằm trong nhóm này (hiện chấm nhỏ trên tab khi đang xem nhóm khác)
        private bool _containsSelection;
        public bool ContainsSelection { get => _containsSelection; set => SetProperty(ref _containsSelection, value); }
    }

    // Mức độ khó 1 - 5
    public class DifficultyOption
    {
        public short Value { get; init; }
        public string Name { get; init; } = "";
    }

    // Dạng bài: Id = null nghĩa là để AI tự chọn
    public class FormatOption
    {
        public short? Id { get; init; }
        public string Name { get; init; } = "";
    }

    // Form tạo đề cho một kỹ năng (kỹ năng lấy từ GET /skills)
    public class QuizSetupViewModel : BaseViewModel
    {
        public const int MinQuestions = 20;
        public const int MaxQuestions = 40;

        private readonly Func<QuizSetupViewModel, CreateQuizRequest, Task> _onStart;
        private readonly Func<bool> _isBusyElsewhere;
        private bool _titleEditedByUser;
        private bool _hasTriedStart;

        public short SkillId { get; }
        public string SkillCode { get; }
        public string SkillName { get; }

        // Đề Writing luôn có 1 bài viết (máy chủ bỏ qua questionCount) nên ẩn thanh chọn số câu
        public bool IsWriting => SkillCode == "WRITING";
        public bool CanChooseQuestionCount => !IsWriting;
        public string Icon { get; }
        public string IconBackground { get; }
        public string Caption { get; }          // dòng chữ nhỏ ở cột chọn kỹ năng
        public string Subtitle { get; }
        public string Hint { get; }

        // Đang được chọn ở cột trái
        private bool _isSelected;
        public bool IsSelected { get => _isSelected; set => SetProperty(ref _isSelected, value); }

        public ObservableCollection<TopicGroupOption> TopicGroups { get; } = new();
        public bool HasTopics => TopicGroups.Count > 0;

        public List<FormatOption> Formats { get; } = new();

        public List<DifficultyOption> Difficulties { get; } = new()
        {
            new() { Value = 1, Name = "Rất dễ" },
            new() { Value = 2, Name = "Dễ" },
            new() { Value = 3, Name = "Vừa" },
            new() { Value = 4, Name = "Khó" },
            new() { Value = 5, Name = "Rất khó" },
        };
        public bool HasFormats => Formats.Count > 0;

        public ICommand SelectTopicCommand { get; }
        public ICommand SelectGroupCommand { get; }
        public ICommand UseSuggestionCommand { get; }       // tham số: TopicOption
        public ICommand StartCommand { get; }
        public ICommand CancelWaitCommand { get; }

        public QuizSetupViewModel(SkillDto skill, Func<QuizSetupViewModel, CreateQuizRequest, Task> onStart,
                                  Func<bool> isBusyElsewhere, Action onCancelWait)
        {
            _onStart = onStart;
            _isBusyElsewhere = isBusyElsewhere;

            SkillId = skill.Id;
            SkillCode = skill.Code.ToUpperInvariant();
            SkillName = skill.Name;

            // Phần trang trí cho các kỹ năng đã biết; kỹ năng mới dùng nhánh mặc định nên không cần sửa code
            string icon;
            switch (SkillCode)
            {
                case "LISTENING":
                    icon = "🎧";
                    IconBackground = "#FDE4EC";
                    Caption = "Nghe theo chủ đề";
                    Subtitle = "Nghe hội thoại, podcast, thông báo theo chủ đề";
                    Hint = "🔊 AI soạn bài nghe kèm giọng đọc, thường mất 30 – 90 giây.";
                    break;
                case "READING":
                    icon = "📖";
                    IconBackground = "#E3F6EA";
                    Caption = "Đọc hiểu theo chủ đề";
                    Subtitle = "Đọc tin nhắn, email, truyện ngắn, bài báo theo chủ đề";
                    Hint = "📝 AI soạn đoạn văn và câu hỏi đọc hiểu, thường mất 30 – 60 giây.";
                    break;
                case "GRAMMAR":
                    icon = "✏";
                    IconBackground = "#FFF4D6";
                    Caption = "Ngữ pháp theo chủ đề";
                    Subtitle = "Luyện ngữ pháp theo chủ đề với câu trắc nghiệm và điền từ";
                    Hint = "💡 Sau khi nộp bài, mỗi câu đều có giải thích bằng tiếng Việt.";
                    break;
                case "WRITING":
                    icon = "📝";
                    IconBackground = "#F0E9FB";
                    Caption = "Viết theo chủ đề";
                    Subtitle = "Viết đoạn văn, email và bài luận theo chủ đề";
                    Hint = "📝 AI soạn một đề viết, thường mất dưới 30 giây. Nộp bài xong bạn xem được dàn ý và từ vựng gợi ý.";
                    break;
                default:
                    icon = "📘";
                    IconBackground = "#E6EEFB";
                    Caption = "Luyện theo chủ đề";
                    Subtitle = $"Luyện {SkillName} theo chủ đề";
                    Hint = "✨ AI soạn đề theo chủ đề bạn chọn.";
                    break;
            }
            Icon = string.IsNullOrWhiteSpace(skill.Icon) ? icon : skill.Icon;

            foreach (var group in skill.TopicGroups.OrderBy(g => g.OrderBy ?? int.MaxValue))
            {
                var topics = group.Topics.Where(t => t.IsActive != false).Select(t => new TopicOption(t)).ToList();
                if (topics.Count == 0) continue;
                var option = new TopicGroupOption { Name = group.Name, Icon = group.Icon ?? "", Topics = topics };
                foreach (var t in topics) t.Group = option;
                TopicGroups.Add(option);
            }
            SelectedGroup = TopicGroups.FirstOrDefault();

            BuildFormats(skill);
            _selectedFormat = Formats.FirstOrDefault();
            _selectedDifficulty = Difficulties[2];      // mặc định "Vừa"
            UpdateAutoTitle();

            SelectTopicCommand = new RelayCommand(p => { if (p is TopicOption t) SelectTopic(t); });
            UseSuggestionCommand = new RelayCommand(p => { if (p is TopicOption t) SelectTopicById(t.Id); });
            SelectGroupCommand = new RelayCommand(p => { if (p is TopicGroupOption g) SelectedGroup = g; });
            StartCommand = new RelayCommand(async _ => await ExecuteStart(), _ => !IsGenerating && !_isBusyElsewhere());
            CancelWaitCommand = new RelayCommand(_ => onCancelWait());
        }

        // Dạng bài lấy từ GET /skills/{id}/formats; kỹ năng không có dạng bài thì ẩn mục này
        private void BuildFormats(SkillDto skill)
        {
            if (skill.Formats is not { Count: > 0 }) return;

            Formats.Add(new FormatOption { Id = null, Name = "AI tự chọn" });
            foreach (var f in skill.Formats) Formats.Add(new FormatOption { Id = f.Id, Name = f.Name });
        }

        #region Lựa chọn
        private TopicGroupOption? _selectedGroup;
        public TopicGroupOption? SelectedGroup
        {
            get => _selectedGroup;
            set
            {
                if (_selectedGroup == value || value == null) return;
                if (_selectedGroup != null) _selectedGroup.IsSelected = false;
                _selectedGroup = value;
                value.IsSelected = true;
                OnPropertyChanged();
            }
        }

        public bool HasSelectedTopic => SelectedTopic != null;
        public string SelectedTopicText => SelectedTopic?.Name ?? "";

        private TopicOption? _selectedTopic;
        public TopicOption? SelectedTopic
        {
            get => _selectedTopic;
            private set
            {
                if (_selectedTopic == value) return;
                if (_selectedTopic != null)
                {
                    _selectedTopic.IsSelected = false;
                    if (_selectedTopic.Group != null) _selectedTopic.Group.ContainsSelection = false;
                }
                _selectedTopic = value;
                if (value != null)
                {
                    value.IsSelected = true;
                    if (value.Group != null) value.Group.ContainsSelection = true;
                }
                OnPropertyChanged();
                OnPropertyChanged(nameof(HasSelectedTopic));
                OnPropertyChanged(nameof(SelectedTopicText));
                OnTopicChanged();
            }
        }

        private void SelectTopic(TopicOption topic)
        {
            // Bấm lại chủ đề đang chọn thì bỏ chọn
            SelectedTopic = SelectedTopic == topic ? null : topic;
            if (SelectedTopic != null) CustomTopic = "";
        }

        public void SelectTopicById(long topicId)
        {
            var topic = TopicGroups.SelectMany(g => g.Topics).FirstOrDefault(t => t.Id == topicId);
            if (topic != null)
            {
                SelectedTopic = topic;
                if (topic.Group != null) SelectedGroup = topic.Group;
                CustomTopic = "";
            }
        }

        private string _customTopic = "";
        public string CustomTopic
        {
            get => _customTopic;
            set
            {
                if (SetProperty(ref _customTopic, value))
                {
                    if (!string.IsNullOrWhiteSpace(value)) SelectedTopic = null;
                    OnTopicChanged();
                    RefreshSuggestions();
                }
            }
        }

        // Lịch ôn lưu theo mã chủ đề nên chủ đề tự nhập không có lịch ôn: báo trước và gợi ý chủ đề có sẵn gần giống
        public bool HasCustomTopic => !string.IsNullOrWhiteSpace(CustomTopic);
        public ObservableCollection<TopicOption> SuggestedTopics { get; } = new();
        public bool HasSuggestions => SuggestedTopics.Count > 0;

        private void RefreshSuggestions()
        {
            var found = TopicSuggester.Find(CustomTopic, TopicGroups.SelectMany(g => g.Topics));
            // Gõ thêm mà gợi ý không đổi thì để nguyên, tránh nhấp nháy
            if (!found.SequenceEqual(SuggestedTopics))
            {
                SuggestedTopics.Clear();
                foreach (var topic in found) SuggestedTopics.Add(topic);
            }
            OnPropertyChanged(nameof(HasCustomTopic));
            OnPropertyChanged(nameof(HasSuggestions));
        }

        private FormatOption? _selectedFormat;
        public FormatOption? SelectedFormat
        {
            get => _selectedFormat;
            set { if (SetProperty(ref _selectedFormat, value)) UpdateAutoTitle(); }
        }

        private DifficultyOption? _selectedDifficulty;
        public DifficultyOption? SelectedDifficulty
        {
            get => _selectedDifficulty;
            set
            {
                // Không cho bỏ chọn (Ctrl + click trên ListBox)
                if (value == null) { OnPropertyChanged(); return; }
                if (SetProperty(ref _selectedDifficulty, value)) DifficultyError = "";
            }
        }

        private int _questionCount = MinQuestions;
        public int QuestionCount
        {
            get => _questionCount;
            set
            {
                int v = Math.Clamp(value, MinQuestions, MaxQuestions);
                if (SetProperty(ref _questionCount, v)) OnPropertyChanged(nameof(EstimatedTimeText));
            }
        }

        // Ước lượng khoảng 1 phút / câu
        public string EstimatedTimeText => $"khoảng {QuestionCount} phút";

        private string _title = "";
        public string Title
        {
            get => _title;
            set
            {
                if (SetProperty(ref _title, value))
                {
                    _titleEditedByUser = true;
                    if (_hasTriedStart) ValidateTitle();
                }
            }
        }

        private string TopicName => SelectedTopic?.Name ?? CustomTopic.Trim();

        private void OnTopicChanged()
        {
            UpdateAutoTitle();
            if (_hasTriedStart) ValidateTopic();
        }

        // Tự đặt tên đề cho tới khi người dùng tự sửa
        private void UpdateAutoTitle()
        {
            if (_titleEditedByUser && Title.Trim() != "") return;

            var parts = new List<string> { SkillName };
            if (SelectedFormat?.Id != null) parts.Add(SelectedFormat.Name);
            if (TopicName != "") parts.Add(TopicName);
            string auto = string.Join(" · ", parts);
            if (auto.Length > 200) auto = auto[..200];

            _title = auto;
            _titleEditedByUser = false;
            OnPropertyChanged(nameof(Title));
        }
        #endregion

        #region Trạng thái đang tạo đề (hiện ngay trong form)
        private bool _isGenerating;
        public bool IsGenerating
        {
            get => _isGenerating;
            set { if (SetProperty(ref _isGenerating, value)) OnPropertyChanged(nameof(IsEditable)); }
        }

        public bool IsEditable => !IsGenerating;

        private string _generatingText = "";
        public string GeneratingText { get => _generatingText; set => SetProperty(ref _generatingText, value); }
        #endregion

        #region Lỗi
        private string _titleError = "";
        public string TitleError { get => _titleError; set => SetProperty(ref _titleError, value); }

        private string _topicError = "";
        public string TopicError { get => _topicError; set => SetProperty(ref _topicError, value); }

        private string _difficultyError = "";
        public string DifficultyError { get => _difficultyError; set => SetProperty(ref _difficultyError, value); }

        private string _formError = "";
        public string FormError { get => _formError; set => SetProperty(ref _formError, value); }

        private bool ValidateTitle()
        {
            string t = Title.Trim();
            TitleError = t == "" ? "Vui lòng nhập tên đề" : t.Length > 200 ? "Tên đề tối đa 200 ký tự" : "";
            return TitleError == "";
        }

        private bool ValidateTopic()
        {
            if (SelectedTopic == null && string.IsNullOrWhiteSpace(CustomTopic))
                TopicError = HasTopics ? "Hãy chọn một chủ đề hoặc tự nhập chủ đề" : "Hãy nhập chủ đề bạn muốn luyện";
            else if (CustomTopic.Trim().Length > 200)
                TopicError = "Chủ đề tự nhập tối đa 200 ký tự";
            else
                TopicError = "";
            return TopicError == "";
        }

        // Lỗi trả về từ POST /quizzes
        public void ApplyServerErrors(APIResponse<QuizDto> result)
        {
            if (result.Code == ErrorCodes.InvalidInput && result.Errors != null)
            {
                TitleError = result.GetFieldError("title");
                string topic = result.GetFieldError("customTopic");
                if (topic == "") topic = result.GetFieldError("exactlyOneTopic");
                TopicError = topic;
                DifficultyError = result.GetFieldError("difficulty");
                FormError = result.GetFieldError("questionCount");

                // Trường lạ chưa hiển thị riêng: gom lỗi vào khung chung để không chỉ thấy "Dữ liệu đầu vào không hợp lệ"
                if (TitleError == "" && TopicError == "" && DifficultyError == "" && FormError == "")
                {
                    var details = result.Errors.Select(e => $"{e.Key}: {ServerErrorMessages.Translate(e.Value)}");
                    FormError = $"{result.Message}\n{string.Join("\n", details)}";
                }
                return;
            }

            FormError = result.Code switch
            {
                ErrorCodes.QuizFormatInvalid => "Dạng bài không khớp với máy chủ. Hãy chọn \"AI tự chọn\" rồi thử lại.",
                ErrorCodes.QuizSkillTopicMismatch => "Chủ đề không thuộc kỹ năng này. Hãy tải lại trang và chọn lại.",
                _ => string.IsNullOrWhiteSpace(result.Message) ? "Không tạo được đề, vui lòng thử lại." : result.Message
            };
        }
        #endregion

        private async Task ExecuteStart()
        {
            _hasTriedStart = true;
            FormError = "";
            if (!(ValidateTitle() & ValidateTopic())) return;

            var request = new CreateQuizRequest
            {
                Title = Title.Trim(),
                SkillId = SkillId,
                TopicId = SelectedTopic?.Id,
                CustomTopic = SelectedTopic == null ? CustomTopic.Trim() : null,
                FormatId = SelectedFormat?.Id,
                Difficulty = SelectedDifficulty?.Value ?? 3,
                QuestionCount = QuestionCount
            };
            await _onStart(this, request);
        }
    }
}
