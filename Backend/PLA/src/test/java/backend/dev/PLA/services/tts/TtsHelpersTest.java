package backend.dev.PLA.services.tts;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** Hàm thuần của phần TTS: ghép / nhận diện header WAV, đổi URL Cloudinary sang mp3. Cùng package để gọi method package-private. */
class TtsHelpersTest {

    @Test
    void pcmToWav_writesValidHeader() {
        byte[] pcm = new byte[100];
        byte[] wav = GeminiTtsProvider.pcmToWav(pcm, 24_000);
        ByteBuffer b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);

        assertThat(wav).hasSize(144);
        assertThat(new String(wav, 0, 4, StandardCharsets.US_ASCII)).isEqualTo("RIFF");
        assertThat(b.getInt(4)).isEqualTo(136);
        assertThat(new String(wav, 8, 4, StandardCharsets.US_ASCII)).isEqualTo("WAVE");
        assertThat(b.getShort(22)).isEqualTo((short) 1); // mono
        assertThat(b.getInt(24)).isEqualTo(24_000);
        assertThat(b.getInt(28)).isEqualTo(48_000); // byte rate
        assertThat(b.getShort(34)).isEqualTo((short) 16);
        assertThat(b.getInt(40)).isEqualTo(100);
    }

    @Test
    void isWav_trueForWavFromPcmToWav() {
        assertThat(GeminiTtsProvider.isWav(GeminiTtsProvider.pcmToWav(new byte[10], 24_000)))
                .isTrue();
    }

    @Test
    void isWav_falseForRawPcmOrTooShort() {
        assertThat(GeminiTtsProvider.isWav(new byte[100])).isFalse();
        assertThat(GeminiTtsProvider.isWav("RIFF".getBytes(StandardCharsets.US_ASCII)))
                .isFalse();
    }

    @Test
    void toMp3Url_replacesExtension() {
        assertThat(AudioStorageService.toMp3Url(
                        "https://res.cloudinary.com/c/video/upload/v1/pla/audio/quiz-1/passage-0.wav"))
                .isEqualTo("https://res.cloudinary.com/c/video/upload/v1/pla/audio/quiz-1/passage-0.mp3");
    }

    @Test
    void toMp3Url_noExtension_appendsMp3() {
        assertThat(AudioStorageService.toMp3Url("https://res.cloudinary.com/c/video/upload/v1.2/a/b"))
                .isEqualTo("https://res.cloudinary.com/c/video/upload/v1.2/a/b.mp3");
    }
}
