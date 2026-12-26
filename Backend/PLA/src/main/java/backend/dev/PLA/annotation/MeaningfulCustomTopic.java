package backend.dev.PLA.annotation;

import backend.dev.PLA.services.ai.generation.CustomTopicRules;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Lớp 1 chặn chủ đề tự nhập vô nghĩa (CustomTopicRules.isGibberish). Gắn trên field (không dùng @AssertTrue trên
 * getter) để lỗi trả về đúng key errors.customTopic. null / rỗng hợp lệ (đã có QUIZ_TOPIC_EXACTLY_ONE); quá 200 ký tự
 * cũng bỏ qua để chỉ báo CUSTOM_TOPIC_SIZE.
 */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = MeaningfulCustomTopic.Validator.class)
public @interface MeaningfulCustomTopic {
    String message() default "CUSTOM_TOPIC_INVALID";

    int max() default 200;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<MeaningfulCustomTopic, String> {
        private int max;

        @Override
        public void initialize(MeaningfulCustomTopic annotation) {
            this.max = annotation.max();
        }

        @Override
        public boolean isValid(String value, ConstraintValidatorContext context) {
            if (value == null || value.isBlank() || value.length() > max) {
                return true;
            }
            return !CustomTopicRules.isGibberish(value);
        }
    }
}
