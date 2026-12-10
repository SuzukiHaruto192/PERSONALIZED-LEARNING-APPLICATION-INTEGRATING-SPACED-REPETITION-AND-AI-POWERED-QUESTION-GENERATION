package backend.dev.PLA.mapper;

import backend.dev.PLA.dto.response.quiz.QuizFormatResponse;
import backend.dev.PLA.entities.quiz.QuizFormat;

public class QuizFormatMapper {

    /** skillId do caller truyền vào để không phải nạp proxy skill (LAZY). */
    public static QuizFormatResponse toQuizFormatResponse(QuizFormat format, Short skillId) {
        return QuizFormatResponse.builder()
                .id(format.getId())
                .skillId(skillId)
                .code(format.getCode())
                .name(format.getName())
                .sortOrder(format.getSortOrder())
                .build();
    }
}
