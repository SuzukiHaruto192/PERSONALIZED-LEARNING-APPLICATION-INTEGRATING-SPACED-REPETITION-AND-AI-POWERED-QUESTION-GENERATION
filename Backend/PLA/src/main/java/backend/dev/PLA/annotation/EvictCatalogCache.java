package backend.dev.PLA.annotation;

import backend.dev.PLA.configurations.CacheNames;
import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.cache.annotation.CacheEvict;

/**
 * Gắn trên mọi method ghi skill / topic group / topic. Xoá tất cả cache danh mục vì dữ liệu lồng nhau: GET /skills chứa
 * sẵn group và topic, nên chỉ xoá cache topic thì /skills vẫn trả tên cũ. Method ném lỗi thì không xoá.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
@CacheEvict(
        cacheNames = {
            CacheNames.SKILLS,
            CacheNames.SKILL_DETAIL,
            CacheNames.QUIZ_FORMATS,
            CacheNames.TOPIC_GROUPS,
            CacheNames.TOPICS
        },
        allEntries = true)
public @interface EvictCatalogCache {}
