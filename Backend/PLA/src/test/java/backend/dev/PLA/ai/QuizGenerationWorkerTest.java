package backend.dev.PLA.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import backend.dev.PLA.dto.ai.GeneratedQuestion;
import backend.dev.PLA.dto.ai.GeneratedQuiz;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.services.ai.generation.GeneratedQuizSaveService;
import backend.dev.PLA.services.ai.generation.QuizGenerationWorker;
import backend.dev.PLA.services.ai.generation.QuizOutputValidator;
import backend.dev.PLA.services.ai.generation.QuizPromptService;
import backend.dev.PLA.services.tts.QuizAudioService;
import backend.dev.PLA.support.TestClocks;
import com.google.genai.errors.ClientException;
import com.google.genai.errors.ServerException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.converter.BeanOutputConverter;

/** Phần chạy nền: gọi LLM, thử lại khi sai định dạng, ghi READY hoặc đánh FAILED. Gọi thẳng, không qua proxy @Async. */
class QuizGenerationWorkerTest {
    private static final int QUESTION_COUNT = 25;
    private static final Long QUIZ_ID = 99L;
    private static final String PROMPT = "prompt";

    ChatClient chatClient = mock(ChatClient.class, RETURNS_DEEP_STUBS);
    ChatClient.ChatClientRequestSpec requestSpec = mock(ChatClient.ChatClientRequestSpec.class, RETURNS_DEEP_STUBS);
    GeneratedQuizSaveService saveService = mock(GeneratedQuizSaveService.class);
    QuizAudioService audioService = mock(QuizAudioService.class);
    QuizGenerationWorker worker;

    @BeforeEach
    void setUp() {
        // Prompt service và validator là logic thuần nên dùng bản thật, chỉ mock ChatClient và bước lưu
        BeanOutputConverter<GeneratedQuiz> converter = new BeanOutputConverter<>(GeneratedQuiz.class);
        worker = new QuizGenerationWorker(
                chatClient,
                new QuizPromptService(converter, TestClocks.VN_MORNING),
                new QuizOutputValidator(converter),
                saveService,
                audioService);
        when(chatClient.prompt()).thenReturn(requestSpec);
        when(requestSpec.messages(anyList())).thenReturn(requestSpec);
        when(saveService.fill(eq(QUIZ_ID), any(), anyList())).thenReturn(true);
    }

    static String validJson(int count) {
        String questions = IntStream.range(0, count)
                .mapToObj(i -> (i % 2 == 0 ? """
                          {"type":"SINGLE_CHOICE","content":"He ___ to school.","correctText":null,
                           "explanation":"Chủ ngữ số ít ngôi thứ ba nên động từ thêm s; dạng nguyên mẫu và dạng V-ing đều sai vì không hợp thì hiện tại đơn.","options":[
                             {"content":"go","isCorrect":false},{"content":"goes","isCorrect":true},
                             {"content":"going","isCorrect":false}]}""" : """
                          {"type":"FILL_BLANK","content":"She ___ (like) tea.","correctText":"likes",
                           "explanation":"Chủ ngữ số ít ngôi thứ ba nên động từ thêm s; dạng nguyên mẫu và dạng V-ing đều sai vì không hợp thì hiện tại đơn.","options":[]}""").replaceFirst("___", "___ (" + i + ")"))
                .collect(Collectors.joining(","));
        // Cấu trúc quiz → passages → questions → options; Grammar dùng passage làm hướng dẫn cho nhóm câu
        return "{\"description\":\"Luyện thì\",\"passages\":[{\"content\":"
                + "\"Choose the correct form of the verb.\",\"questions\":[" + questions + "]}]}";
    }

    @Test
    void validOnFirstCall_fillsQuiz_withoutMarkingFailed() {
        when(requestSpec.call().content()).thenReturn(validJson(QUESTION_COUNT));
        ArgumentCaptor<GeneratedQuiz> saved = ArgumentCaptor.forClass(GeneratedQuiz.class);

        worker.generate(QUIZ_ID, PROMPT, QUESTION_COUNT, "GRAMMAR");

        verify(saveService).fill(eq(QUIZ_ID), saved.capture(), anyList());
        List<GeneratedQuestion> questions =
                saved.getValue().getPassages().get(0).getQuestions();
        assertThat(questions).hasSize(QUESTION_COUNT);
        assertThat(questions.get(0).getOptions()).hasSize(3);
        assertThat(questions.get(1).getCorrectText()).isEqualTo("likes");
        verify(chatClient, times(1)).prompt();
        verify(saveService, never()).markFailed(anyLong());
    }

    @Test
    @SuppressWarnings("unchecked")
    void invalidThenValid_retriesWithErrorsInContext() {
        when(requestSpec.call().content()).thenReturn("not json", validJson(QUESTION_COUNT));
        // Chụp lại bản sao danh sách message ở mỗi lần gọi (worker dùng chung một list)
        List<List<Message>> calls = new ArrayList<>();
        when(requestSpec.messages(anyList())).thenAnswer(inv -> {
            calls.add(new ArrayList<>((List<Message>) inv.getArgument(0)));
            return requestSpec;
        });

        worker.generate(QUIZ_ID, PROMPT, QUESTION_COUNT, "GRAMMAR");

        verify(saveService).fill(eq(QUIZ_ID), any(), anyList());
        assertThat(calls).hasSize(2);
        assertThat(calls.get(0).get(0).getText()).isEqualTo(PROMPT);
        assertThat(calls.get(1)).hasSize(3); // prompt gốc + câu trả lời sai + yêu cầu sửa
        assertThat(calls.get(1).get(2).getText()).contains("<validation_errors>", "<error>Không parse được JSON");
    }

    @Test
    void wrongQuestionCountEveryTime_marksFailed_withoutFilling() {
        when(requestSpec.call().content()).thenReturn(validJson(3));

        worker.generate(QUIZ_ID, PROMPT, QUESTION_COUNT, "GRAMMAR");

        verify(chatClient, times(3)).prompt();
        verify(saveService, never()).fill(anyLong(), any(), anyList());
        verify(saveService).markFailed(QUIZ_ID);
    }

    @Test
    void llmCallThrows_marksFailed_withoutRetry() {
        // Lỗi không phải 5xx / 429 (sai key, model không tồn tại...) không tự hết: không thử lại
        when(requestSpec.call()).thenThrow(new RuntimeException("401 API key not valid"));

        worker.generate(QUIZ_ID, PROMPT, QUESTION_COUNT, "GRAMMAR");

        verify(chatClient, times(1)).prompt(); // không thử lại
        verify(saveService, never()).fill(anyLong(), any(), anyList());
        verify(saveService).markFailed(QUIZ_ID);
    }

    // Worker không chờ thật giữa các lần gọi lại, chỉ ghi lại thời gian chờ
    private QuizGenerationWorker workerRecordingPauses(List<Long> pauses) {
        BeanOutputConverter<GeneratedQuiz> converter = new BeanOutputConverter<>(GeneratedQuiz.class);
        return new QuizGenerationWorker(
                chatClient,
                new QuizPromptService(converter, TestClocks.VN_MORNING),
                new QuizOutputValidator(converter),
                saveService,
                audioService) {
            @Override
            protected void pause(long millis) {
                pauses.add(millis);
            }
        };
    }

    // Lỗi 503 "high demand": Spring AI bọc ServerException của SDK trong RuntimeException
    private static RuntimeException gemini503() {
        return new RuntimeException("Failed to generate content", mock(ServerException.class));
    }

    // Lỗi 429: Spring AI bọc ClientException của SDK (message bắt đầu bằng mã HTTP) trong RuntimeException
    private static RuntimeException gemini429(String message) {
        ClientException cause = mock(ClientException.class);
        when(cause.getMessage()).thenReturn(message);
        return new RuntimeException("Failed to generate content", cause);
    }

    @Test
    void serverErrorThenSuccess_retriesWithBackoff_andFillsQuiz() {
        ChatClient.CallResponseSpec response = mock(ChatClient.CallResponseSpec.class);
        when(response.content()).thenReturn(validJson(QUESTION_COUNT));
        when(requestSpec.call()).thenThrow(gemini503()).thenThrow(gemini503()).thenReturn(response);
        List<Long> pauses = new ArrayList<>();

        workerRecordingPauses(pauses).generate(QUIZ_ID, PROMPT, QUESTION_COUNT, "GRAMMAR");

        assertThat(pauses).containsExactly(2_000L, 5_000L);
        verify(chatClient, times(3)).prompt();
        verify(saveService).fill(eq(QUIZ_ID), any(), anyList());
        verify(saveService, never()).markFailed(anyLong());
    }

    @Test
    void serverErrorEveryTime_marksFailed_afterAllRetries() {
        when(requestSpec.call()).thenThrow(gemini503());
        List<Long> pauses = new ArrayList<>();

        workerRecordingPauses(pauses).generate(QUIZ_ID, PROMPT, QUESTION_COUNT, "GRAMMAR");

        assertThat(pauses).containsExactly(2_000L, 5_000L, 10_000L);
        verify(chatClient, times(4)).prompt(); // 1 lần đầu + 3 lần thử lại
        verify(saveService, never()).fill(anyLong(), any(), anyList());
        verify(saveService).markFailed(QUIZ_ID);
    }

    @Test
    void quotaExceededThenSuccess_retriesWithBackoff_andFillsQuiz() {
        ChatClient.CallResponseSpec response = mock(ChatClient.CallResponseSpec.class);
        when(response.content()).thenReturn(validJson(QUESTION_COUNT));
        RuntimeException quota = gemini429("429 . You exceeded your current quota.");
        when(requestSpec.call()).thenThrow(quota).thenThrow(quota).thenReturn(response);
        List<Long> pauses = new ArrayList<>();

        workerRecordingPauses(pauses).generate(QUIZ_ID, PROMPT, QUESTION_COUNT, "GRAMMAR");

        assertThat(pauses).containsExactly(5_000L, 10_000L);
        verify(chatClient, times(3)).prompt();
        verify(saveService).fill(eq(QUIZ_ID), any(), anyList());
        verify(saveService, never()).markFailed(anyLong());
    }

    @Test
    void quotaExceededEveryTime_retriesSixTimes_thenMarksFailed() {
        // Tạo trước: gemini429 cũng stub mock nên không được gọi giữa chừng when(...).thenThrow(...)
        RuntimeException quota = gemini429("429 . RESOURCE_EXHAUSTED");
        when(requestSpec.call()).thenThrow(quota);
        List<Long> pauses = new ArrayList<>();

        workerRecordingPauses(pauses).generate(QUIZ_ID, PROMPT, QUESTION_COUNT, "GRAMMAR");

        assertThat(pauses).containsExactly(5_000L, 10_000L, 20_000L, 30_000L, 60_000L, 60_000L);
        verify(chatClient, times(7)).prompt(); // 1 lần đầu + 6 lần thử lại
        verify(saveService, never()).fill(anyLong(), any(), anyList());
        verify(saveService).markFailed(QUIZ_ID);
    }

    @Test
    void quotaExceeded_waitsForSuggestedRetryDelay_cappedAtMax() {
        ChatClient.CallResponseSpec response = mock(ChatClient.CallResponseSpec.class);
        when(response.content()).thenReturn(validJson(QUESTION_COUNT));
        RuntimeException retryIn37s = gemini429("429 . Quota exceeded. Please retry in 37.5s.");
        RuntimeException retryIn300s = gemini429("429 . Quota exceeded. Please retry in 300s.");
        when(requestSpec.call()).thenThrow(retryIn37s).thenThrow(retryIn300s).thenReturn(response);
        List<Long> pauses = new ArrayList<>();

        workerRecordingPauses(pauses).generate(QUIZ_ID, PROMPT, QUESTION_COUNT, "GRAMMAR");

        // Gợi ý 37.5s lâu hơn backoff 5s; gợi ý 300s bị giới hạn ở 90s
        assertThat(pauses).containsExactly(37_500L, 90_000L);
        verify(saveService).fill(eq(QUIZ_ID), any(), anyList());
    }

    @Test
    void fillThrowsSaveFailed_marksFailed() {
        when(requestSpec.call().content()).thenReturn(validJson(QUESTION_COUNT));
        when(saveService.fill(eq(QUIZ_ID), any(), anyList()))
                .thenThrow(new AppException(ErrorCode.AI_QUIZ_SAVE_FAILED));

        worker.generate(QUIZ_ID, PROMPT, QUESTION_COUNT, "GRAMMAR");

        verify(saveService).markFailed(QUIZ_ID);
    }

    @Test
    void unexpectedError_marksFailed() {
        when(requestSpec.call().content()).thenReturn(validJson(QUESTION_COUNT));
        when(saveService.fill(eq(QUIZ_ID), any(), anyList())).thenThrow(new IllegalStateException("boom"));

        worker.generate(QUIZ_ID, PROMPT, QUESTION_COUNT, "GRAMMAR");

        verify(saveService).markFailed(QUIZ_ID);
    }

    @Test
    void quizNoLongerGenerating_skipsSilently() {
        when(requestSpec.call().content()).thenReturn(validJson(QUESTION_COUNT));
        when(saveService.fill(eq(QUIZ_ID), any(), anyList())).thenReturn(false);

        worker.generate(QUIZ_ID, PROMPT, QUESTION_COUNT, "GRAMMAR");

        verify(saveService, never()).markFailed(anyLong());
    }

    @Test
    void markFailedThrows_isSwallowed() {
        when(requestSpec.call()).thenThrow(new RuntimeException("timeout"));
        doThrow(new RuntimeException("db down")).when(saveService).markFailed(QUIZ_ID);

        // Lỗi trong method @Async void không về được caller; job dọn sẽ đánh FAILED sau
        assertThatCode(() -> worker.generate(QUIZ_ID, PROMPT, QUESTION_COUNT, "GRAMMAR"))
                .doesNotThrowAnyException();
    }

    // ===================== Listening: TTS =====================

    @Test
    void listening_createsAudio_andSavesWithUrls() {
        when(requestSpec.call().content()).thenReturn(validJson(QUESTION_COUNT));
        List<String> urls = List.of("https://res.cloudinary.com/x/video/upload/p0.mp3");
        when(audioService.createAudio(eq(QUIZ_ID), anyList())).thenReturn(urls);

        worker.generate(QUIZ_ID, PROMPT, QUESTION_COUNT, "LISTENING");

        verify(saveService).fill(eq(QUIZ_ID), any(), eq(urls));
        verify(audioService, never()).deleteAudio(anyLong(), anyInt());
        verify(saveService, never()).markFailed(anyLong());
    }

    @Test
    void notListening_doesNotCallTts() {
        when(requestSpec.call().content()).thenReturn(validJson(QUESTION_COUNT));

        worker.generate(QUIZ_ID, PROMPT, QUESTION_COUNT, "GRAMMAR");

        verifyNoInteractions(audioService);
        verify(saveService).fill(eq(QUIZ_ID), any(), eq(List.of()));
    }

    @Test
    void ttsFails_marksFailed_withoutSaving() {
        when(requestSpec.call().content()).thenReturn(validJson(QUESTION_COUNT));
        when(audioService.createAudio(eq(QUIZ_ID), anyList())).thenThrow(new AppException(ErrorCode.TTS_FAILED));

        worker.generate(QUIZ_ID, PROMPT, QUESTION_COUNT, "LISTENING");

        verify(saveService, never()).fill(anyLong(), any(), anyList());
        verify(saveService).markFailed(QUIZ_ID);
    }

    @Test
    void listening_quizNoLongerGenerating_deletesUploadedAudio() {
        when(requestSpec.call().content()).thenReturn(validJson(QUESTION_COUNT));
        when(audioService.createAudio(eq(QUIZ_ID), anyList())).thenReturn(List.of("https://a/p0.mp3"));
        when(saveService.fill(eq(QUIZ_ID), any(), anyList())).thenReturn(false);

        worker.generate(QUIZ_ID, PROMPT, QUESTION_COUNT, "LISTENING");

        verify(audioService).deleteAudio(QUIZ_ID, 1);
        verify(saveService, never()).markFailed(anyLong());
    }

    @Test
    void listening_saveThrows_deletesAudio_andMarksFailed() {
        when(requestSpec.call().content()).thenReturn(validJson(QUESTION_COUNT));
        when(audioService.createAudio(eq(QUIZ_ID), anyList())).thenReturn(List.of("https://a/p0.mp3"));
        when(saveService.fill(eq(QUIZ_ID), any(), anyList()))
                .thenThrow(new AppException(ErrorCode.AI_QUIZ_SAVE_FAILED));

        worker.generate(QUIZ_ID, PROMPT, QUESTION_COUNT, "LISTENING");

        verify(audioService).deleteAudio(QUIZ_ID, 1);
        verify(saveService).markFailed(QUIZ_ID);
    }
}
