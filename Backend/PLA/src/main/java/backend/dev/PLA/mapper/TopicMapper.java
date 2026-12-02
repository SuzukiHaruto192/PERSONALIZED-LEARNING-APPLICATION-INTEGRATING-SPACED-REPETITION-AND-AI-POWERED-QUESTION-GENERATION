package backend.dev.PLA.mapper;

import backend.dev.PLA.dto.request.Quiz.TopicRequest;
import backend.dev.PLA.dto.request.Quiz.UpdateTopicRequest;
import backend.dev.PLA.dto.response.quiz.TopicResponse;
import backend.dev.PLA.entities.quiz.Topic;
import backend.dev.PLA.entities.quiz.TopicGroup;

public class TopicMapper {

    public static Topic requestToTopic(TopicRequest request, TopicGroup group) {
        return Topic.builder()
                .group(group)
                .slug(request.getSlug().trim())
                .nameVi(request.getNameVi().trim())
                .nameEn(trimToNull(request.getNameEn()))
                .keywords(trimToNull(request.getKeyword()))
                .icon(trimToNull(request.getIcon()))
                .cefrLevel(request.getLevel())
                .description(trimToNull(request.getDescription()))
                .sortOrder(request.getSortBy() != null ? request.getSortBy() : 0)
                .build();
    }

    public static void updateTopic(Topic topic, UpdateTopicRequest request, TopicGroup group) {
        topic.setGroup(group);
        topic.setSlug(request.getSlug().trim());
        topic.setNameVi(request.getNameVi().trim());
        topic.setNameEn(trimToNull(request.getNameEn()));
        topic.setKeywords(trimToNull(request.getKeyword()));
        topic.setIcon(trimToNull(request.getIcon()));
        topic.setCefrLevel(request.getLevel());
        topic.setDescription(trimToNull(request.getDescription()));
        topic.setSortOrder(request.getSortBy() != null ? request.getSortBy() : 0);
    }

    public static TopicResponse topicToTopicResponse(Topic topic) {
        return TopicResponse.builder()
                .id(topic.getId())
                .slug(topic.getSlug())
                .nameVi(topic.getNameVi())
                .nameEn(topic.getNameEn())
                .keyword(topic.getKeywords())
                .icon(topic.getIcon())
                .level(topic.getCefrLevel())
                .description(topic.getDescription())
                .sortBy(topic.getSortOrder())
                .isActive(topic.isActive())
                .build();
    }

    private static String trimToNull(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
