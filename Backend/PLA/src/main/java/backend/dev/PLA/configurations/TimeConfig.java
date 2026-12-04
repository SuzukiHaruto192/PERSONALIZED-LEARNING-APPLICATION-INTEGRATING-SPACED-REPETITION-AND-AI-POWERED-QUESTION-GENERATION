package backend.dev.PLA.configurations;

import java.time.Clock;
import java.time.ZoneId;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Múi giờ nghiệp vụ của ứng dụng. Mọi phép tính "hôm nay" (lịch ôn FSRS, thẻ / topic đến hạn, last_review,
 * next_review) phải dùng Clock này thay vì múi giờ mặc định của máy chủ (image Docker chạy UTC, người dùng ở Việt
 * Nam UTC+7 nên từ 0h đến 7h sáng sẽ bị lệch 1 ngày). Giá trị chỉ lấy từ app.timezone trong application.yml (hoặc biến
 * môi trường APP_TIMEZONE); thiếu property thì app báo lỗi khi khởi động.
 */
@Configuration
public class TimeConfig {

    @Bean
    public Clock clock(@Value("${app.timezone}") String timezone) {
        return Clock.system(ZoneId.of(timezone));
    }
}
