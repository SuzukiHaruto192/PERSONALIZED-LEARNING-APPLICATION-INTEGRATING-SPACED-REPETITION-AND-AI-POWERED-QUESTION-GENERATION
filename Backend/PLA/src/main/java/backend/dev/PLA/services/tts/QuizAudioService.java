package backend.dev.PLA.services.tts;

import backend.dev.PLA.dto.ai.GeneratedPassage;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Tạo audio cho các đoạn văn của quiz Listening: TTS từng đoạn → upload Cloudinary. Chạy trong worker sinh quiz, NGOÀI
 * transaction DB (gọi mạng lâu, không giữ khoá dòng quiz).
 *
 * <p>public_id cố định theo quiz và thứ tự đoạn văn ({@code pla/audio/quiz-{id}/passage-{i}}) để dọn được khi lỗi.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class QuizAudioService {
    TtsProvider ttsProvider;
    AudioStorageService audioStorageService;

    /**
     * @return URL audio theo đúng thứ tự passages
     * @throws backend.dev.PLA.exceptions.AppException TTS_FAILED; các file đã upload trước đó được xoá
     */
    public List<String> createAudio(Long quizId, List<GeneratedPassage> passages) {
        List<String> urls = new ArrayList<>();
        try {
            for (int i = 0; i < passages.size(); i++) {
                byte[] wav = ttsProvider.synthesize(passages.get(i).getContent());
                urls.add(audioStorageService.upload(wav, publicId(quizId, i)));
            }
            log.info("Tạo xong {} audio cho quiz {}", urls.size(), quizId);
            return urls;
        } catch (RuntimeException e) {
            deleteAudio(quizId, urls.size());
            throw e;
        }
    }

    /** Xoá audio passage 0..count-1 của quiz (quiz sinh lỗi hoặc đã bị xoá / FAILED trong lúc sinh). */
    public void deleteAudio(Long quizId, int count) {
        for (int i = 0; i < count; i++) {
            audioStorageService.delete(publicId(quizId, i));
        }
    }

    static String publicId(Long quizId, int passageIndex) {
        return "pla/audio/quiz-" + quizId + "/passage-" + passageIndex;
    }
}
