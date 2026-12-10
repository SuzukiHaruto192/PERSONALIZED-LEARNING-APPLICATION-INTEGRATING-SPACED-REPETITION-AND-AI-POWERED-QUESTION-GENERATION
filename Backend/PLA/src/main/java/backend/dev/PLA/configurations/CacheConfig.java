package backend.dev.PLA.configurations;

import backend.dev.PLA.dto.ai.TopicModerationResult;
import backend.dev.PLA.dto.response.quiz.QuizFormatResponse;
import backend.dev.PLA.dto.response.quiz.SkillResponse;
import backend.dev.PLA.dto.response.quiz.TopicGroupResponse;
import backend.dev.PLA.dto.response.quiz.TopicResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.LoggingCacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * Cache Redis cho dữ liệu danh mục và kết quả kiểm duyệt chủ đề. Không cache dữ liệu riêng của từng người (tiến độ FSRS,
 * lượt làm, nháp) và user / token vì phải luôn mới. Tắt hẳn bằng app.cache.enabled=false.
 *
 * <p>order nhỏ hơn @Transactional (mặc định LOWEST_PRECEDENCE) nên cache bọc NGOÀI transaction: có sẵn trong cache thì
 * không mở kết nối DB, và cache chỉ bị xoá sau khi transaction ghi đã commit.
 */
@Slf4j
@Configuration
@EnableCaching(order = Ordered.LOWEST_PRECEDENCE - 1)
@ConditionalOnProperty(name = "app.cache.enabled", havingValue = "true", matchIfMissing = true)
public class CacheConfig implements CachingConfigurer {
    static final String KEY_PREFIX = "pla:";

    @Bean
    public RedisCacheManager cacheManager(
            RedisConnectionFactory connectionFactory,
            JsonMapper jsonMapper,
            @Value("${app.cache.catalog-ttl}") Duration catalogTtl,
            @Value("${app.cache.topic-moderation-ttl}") Duration moderationTtl) {
        // Mặc định Spring Data Redis 4 ghi / xoá bất đồng bộ: admin sửa xong đọc lại ngay có thể vẫn thấy bản cũ
        RedisCacheWriter writer = RedisCacheWriter.create(
                connectionFactory, config -> config.collectStatistics().immediateWrites());

        return RedisCacheManager.builder(writer)
                .withInitialCacheConfigurations(Map.of(
                        CacheNames.SKILLS, config(jsonMapper, listOf(jsonMapper, SkillResponse.class), catalogTtl),
                        CacheNames.SKILL_DETAIL,
                                config(jsonMapper, typeOf(jsonMapper, SkillResponse.class), catalogTtl),
                        CacheNames.QUIZ_FORMATS,
                                config(jsonMapper, listOf(jsonMapper, QuizFormatResponse.class), catalogTtl),
                        CacheNames.TOPIC_GROUPS,
                                config(jsonMapper, listOf(jsonMapper, TopicGroupResponse.class), catalogTtl),
                        CacheNames.TOPICS, config(jsonMapper, listOf(jsonMapper, TopicResponse.class), catalogTtl),
                        CacheNames.TOPIC_MODERATION,
                                config(jsonMapper, typeOf(jsonMapper, TopicModerationResult.class), moderationTtl)))
                // Gõ sai tên cache thì báo lỗi ngay thay vì tạo cache không có TTL
                .disableCreateOnMissingCache()
                .build();
    }

    /** Redis lỗi thì chỉ ghi log rồi chạy tiếp method gốc (đọc DB), không trả lỗi cho người dùng. */
    @Override
    public CacheErrorHandler errorHandler() {
        return new LoggingCacheErrorHandler();
    }

    /** Xoá cache danh mục khi khởi động: migration mới có thể vừa đổi skill / topic mà không qua API. */
    @Bean
    public ApplicationRunner clearCatalogCacheOnStartup(CacheManager cacheManager) {
        return args -> {
            try {
                for (String name : List.of(
                        CacheNames.SKILLS,
                        CacheNames.SKILL_DETAIL,
                        CacheNames.QUIZ_FORMATS,
                        CacheNames.TOPIC_GROUPS,
                        CacheNames.TOPICS)) {
                    Cache cache = cacheManager.getCache(name);
                    if (cache != null) {
                        cache.clear();
                    }
                }
            } catch (RuntimeException e) {
                log.warn("Không xoá được cache danh mục lúc khởi động (Redis chưa chạy?): {}", e.getMessage());
            }
        };
    }

    // Mỗi cache gắn cứng một kiểu nên JSON không cần chứa tên class Java
    private static RedisCacheConfiguration config(JsonMapper jsonMapper, JavaType type, Duration ttl) {
        JacksonJsonRedisSerializer<Object> serializer = new JacksonJsonRedisSerializer<>(jsonMapper, type);
        return RedisCacheConfiguration.defaultCacheConfig()
                .prefixCacheNameWith(KEY_PREFIX)
                .entryTtl(ttl)
                .disableCachingNullValues()
                .serializeValuesWith(SerializationPair.fromSerializer(serializer));
    }

    private static JavaType listOf(JsonMapper jsonMapper, Class<?> elementType) {
        return jsonMapper.getTypeFactory().constructCollectionType(List.class, elementType);
    }

    private static JavaType typeOf(JsonMapper jsonMapper, Class<?> type) {
        return jsonMapper.getTypeFactory().constructType(type);
    }
}
