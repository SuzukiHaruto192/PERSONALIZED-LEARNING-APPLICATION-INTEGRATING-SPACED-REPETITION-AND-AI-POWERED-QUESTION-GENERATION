package backend.dev.PLA.configurations;

/** Tên các cache Redis. Kiểu dữ liệu và TTL của từng cache khai báo trong CacheConfig. */
public final class CacheNames {
    public static final String SKILLS = "skills";
    public static final String SKILL_DETAIL = "skill-detail";
    public static final String QUIZ_FORMATS = "quiz-formats";
    public static final String TOPIC_GROUPS = "topic-groups";
    public static final String TOPICS = "topics";
    public static final String TOPIC_MODERATION = "topic-moderation";

    private CacheNames() {}
}
