package backend.dev.PLA.services.tts;

import static java.nio.charset.StandardCharsets.US_ASCII;

import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import com.google.genai.Client;
import com.google.genai.types.Blob;
import com.google.genai.types.GenerateContentConfig;
import com.google.genai.types.GenerateContentResponse;
import com.google.genai.types.Part;
import com.google.genai.types.PrebuiltVoiceConfig;
import com.google.genai.types.SpeechConfig;
import com.google.genai.types.VoiceConfig;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import lombok.AccessLevel;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** TTS bằng Gemini (model *-tts). Dùng chung GOOGLE_API_KEY với phần sinh quiz. */
@Slf4j
@Component
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class GeminiTtsProvider implements TtsProvider {
    /**
     * Thông số audio của Gemini TTS: 24 kHz, 16-bit, mono. Model 3.8 trả sẵn WAV (có header); model preview cũ trả
     * PCM thô, khi đó dùng thông số này để tự gắn header.
     */
    static final int SAMPLE_RATE = 24_000;

    Client client;
    String model;
    String voice;

    public GeminiTtsProvider(
            @Value("${app.tts.api-key}") String apiKey,
            @Value("${app.tts.model}") String model,
            @Value("${app.tts.voice}") String voice) {
        // Tự tạo Client, không khai báo @Bean, để không đè Client của Spring AI
        this.client = Client.builder().apiKey(apiKey).build();
        this.model = model;
        this.voice = voice;
    }

    @Override
    public byte[] synthesize(String text) {
        GenerateContentConfig config = GenerateContentConfig.builder()
                .responseModalities("AUDIO")
                .speechConfig(SpeechConfig.builder()
                        .voiceConfig(VoiceConfig.builder()
                                .prebuiltVoiceConfig(
                                        PrebuiltVoiceConfig.builder().voiceName(voice))))
                .build();

        GenerateContentResponse response;
        try {
            response = client.models.generateContent(model, text, config);
        } catch (RuntimeException e) {
            // 429 hết quota, 5xx, sai API key / model...
            log.error("Gọi Gemini TTS thất bại: {}", e.getMessage(), e);
            throw new AppException(ErrorCode.TTS_FAILED);
        }

        // SDK đã parse JSON và giải base64: chỉ cần lấy byte[] audio đầu tiên trong parts → inlineData → data
        List<Part> parts = response.parts() == null ? List.of() : response.parts();
        byte[] audio = parts.stream()
                .flatMap(part -> part.inlineData().flatMap(Blob::data).stream())
                .filter(data -> data.length > 0)
                .findFirst()
                .orElseThrow(() -> {
                    // Gọi thành công nhưng không có audio (vd bị chặn vì an toàn): finishReason cho biết lý do
                    log.error("Gemini TTS không trả về audio (finishReason: {})", response.finishReason());
                    return new AppException(ErrorCode.TTS_FAILED);
                });

        // Đã có header WAV thì dùng luôn, chỉ gắn header khi nhận về PCM thô
        return isWav(audio) ? audio : pcmToWav(audio, SAMPLE_RATE);
    }

    /** File WAV bắt đầu bằng "RIFF" (byte 0–3) và có "WAVE" ở byte 8–11. */
    static boolean isWav(byte[] data) {
        return data.length >= 12
                && data[0] == 'R'
                && data[1] == 'I'
                && data[2] == 'F'
                && data[3] == 'F'
                && data[8] == 'W'
                && data[9] == 'A'
                && data[10] == 'V'
                && data[11] == 'E';
    }

    /** Gắn header WAV 44 byte vào PCM thô (16-bit mono) để trình duyệt / Cloudinary đọc được. */
    static byte[] pcmToWav(byte[] pcm, int sampleRate) {
        short channels = 1;
        short bits = 16;
        ByteBuffer b = ByteBuffer.allocate(44 + pcm.length).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes(US_ASCII)).putInt(36 + pcm.length).put("WAVE".getBytes(US_ASCII));
        b.put("fmt ".getBytes(US_ASCII))
                .putInt(16)
                .putShort((short) 1) // PCM
                .putShort(channels)
                .putInt(sampleRate)
                .putInt(sampleRate * channels * bits / 8)
                .putShort((short) (channels * bits / 8))
                .putShort(bits);
        b.put("data".getBytes(US_ASCII)).putInt(pcm.length).put(pcm);
        return b.array();
    }
}
