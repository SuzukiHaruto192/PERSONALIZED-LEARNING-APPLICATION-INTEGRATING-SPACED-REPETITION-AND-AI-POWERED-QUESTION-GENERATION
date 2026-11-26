package backend.dev.PLA.support;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/** Đồng hồ cố định cho test, để kết quả không phụ thuộc giờ và múi giờ của máy chạy test. */
public final class TestClocks {
    public static final ZoneId VN_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    // 06:30 sáng 27/11 giờ Việt Nam, trong khi UTC vẫn là 23:30 ngày 26/11
    public static final Clock VN_MORNING = Clock.fixed(Instant.parse("2026-11-26T23:30:00Z"), VN_ZONE);

    // "Hôm nay" theo giờ Việt Nam của VN_MORNING
    public static final LocalDate VN_TODAY = LocalDate.of(2026, 11, 27);

    private TestClocks() {}
}
