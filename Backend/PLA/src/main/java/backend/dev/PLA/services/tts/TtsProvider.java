package backend.dev.PLA.services.tts;

/** Chuyển văn bản tiếng Anh thành giọng nói. Tách interface để đổi nhà cung cấp TTS hoặc mock trong test. */
public interface TtsProvider {
    /**
     * @return file audio WAV hoàn chỉnh (đã có header)
     * @throws backend.dev.PLA.exceptions.AppException TTS_FAILED khi không gọi được dịch vụ hoặc không có audio
     */
    byte[] synthesize(String text);
}
