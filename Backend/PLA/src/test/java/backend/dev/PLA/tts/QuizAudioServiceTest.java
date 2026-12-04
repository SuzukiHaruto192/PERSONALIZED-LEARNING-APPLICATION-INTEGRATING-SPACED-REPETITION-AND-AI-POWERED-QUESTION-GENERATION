package backend.dev.PLA.tts;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import backend.dev.PLA.dto.ai.GeneratedPassage;
import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.services.tts.AudioStorageService;
import backend.dev.PLA.services.tts.QuizAudioService;
import backend.dev.PLA.services.tts.TtsProvider;
import java.util.List;
import org.junit.jupiter.api.Test;

/** TTS từng đoạn văn → upload; lỗi giữa chừng thì xoá các file đã upload. */
class QuizAudioServiceTest {
    TtsProvider tts = mock(TtsProvider.class);
    AudioStorageService storage = mock(AudioStorageService.class);
    QuizAudioService service = new QuizAudioService(tts, storage);

    static final byte[] WAV = {1, 2, 3};

    private static List<GeneratedPassage> passages(String... contents) {
        return java.util.Arrays.stream(contents)
                .map(c -> new GeneratedPassage(c, List.of()))
                .toList();
    }

    @Test
    void createAudio_returnsUrlsInPassageOrder() {
        when(tts.synthesize(anyString())).thenReturn(WAV);
        when(storage.upload(WAV, "pla/audio/quiz-7/passage-0")).thenReturn("https://a/p0.mp3");
        when(storage.upload(WAV, "pla/audio/quiz-7/passage-1")).thenReturn("https://a/p1.mp3");

        List<String> urls = service.createAudio(7L, passages("First", "Second"));

        assertThat(urls).containsExactly("https://a/p0.mp3", "https://a/p1.mp3");
        verify(tts).synthesize("First");
        verify(tts).synthesize("Second");
        verify(storage, never()).delete(anyString());
    }

    @Test
    void ttsFailsOnSecondPassage_deletesFirstUpload_andRethrows() {
        when(tts.synthesize("First")).thenReturn(WAV);
        when(tts.synthesize("Second")).thenThrow(new AppException(ErrorCode.TTS_FAILED));
        when(storage.upload(any(), eq("pla/audio/quiz-7/passage-0"))).thenReturn("https://a/p0.mp3");

        assertThatThrownBy(() -> service.createAudio(7L, passages("First", "Second")))
                .isInstanceOfSatisfying(
                        AppException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.TTS_FAILED));

        verify(storage).delete("pla/audio/quiz-7/passage-0");
        verify(storage, never()).delete("pla/audio/quiz-7/passage-1");
    }

    @Test
    void noPassages_returnsEmpty_withoutCallingTts() {
        assertThat(service.createAudio(7L, List.of())).isEmpty();
        verifyNoInteractions(tts, storage);
    }
}
