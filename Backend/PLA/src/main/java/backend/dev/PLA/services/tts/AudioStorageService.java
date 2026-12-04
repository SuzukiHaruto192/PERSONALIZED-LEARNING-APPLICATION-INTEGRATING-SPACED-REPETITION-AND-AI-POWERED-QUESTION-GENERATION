package backend.dev.PLA.services.tts;

import backend.dev.PLA.exceptions.AppException;
import backend.dev.PLA.exceptions.ErrorCode;
import com.cloudinary.Cloudinary;
import com.cloudinary.utils.ObjectUtils;
import java.util.Map;
import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;
import lombok.experimental.FieldDefaults;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * Lưu file audio lên Cloudinary. Audio thuộc resource_type "video" của Cloudinary. Upload WAV gốc, URL trả về đổi
 * đuôi sang .mp3 để Cloudinary chuyển định dạng khi phát (nhẹ hơn WAV khoảng 10 lần, cache sau lần đầu).
 */
@Slf4j
@Service
@RequiredArgsConstructor
@FieldDefaults(level = AccessLevel.PRIVATE, makeFinal = true)
public class AudioStorageService {
    static final String RESOURCE_TYPE = "video";

    Cloudinary cloudinary;

    /** @return URL https phát được (mp3) */
    public String upload(byte[] wav, String publicId) {
        try {
            Map<?, ?> result = cloudinary
                    .uploader()
                    .upload(
                            wav,
                            ObjectUtils.asMap(
                                    "resource_type", RESOURCE_TYPE, "public_id", publicId, "overwrite", true));
            return toMp3Url((String) result.get("secure_url"));
        } catch (Exception e) {
            log.error("Upload audio {} lên Cloudinary thất bại: {}", publicId, e.getMessage(), e);
            throw new AppException(ErrorCode.TTS_FAILED);
        }
    }

    /** Xoá audio; lỗi chỉ ghi log vì chỉ là dọn file thừa. */
    public void delete(String publicId) {
        try {
            cloudinary.uploader().destroy(publicId, ObjectUtils.asMap("resource_type", RESOURCE_TYPE));
        } catch (Exception e) {
            log.warn("Không xoá được audio {} trên Cloudinary: {}", publicId, e.getMessage());
        }
    }

    static String toMp3Url(String url) {
        if (url == null) {
            throw new IllegalStateException("Cloudinary không trả về secure_url");
        }
        int dot = url.lastIndexOf('.');
        int slash = url.lastIndexOf('/');
        return (dot > slash ? url.substring(0, dot) : url) + ".mp3";
    }
}
