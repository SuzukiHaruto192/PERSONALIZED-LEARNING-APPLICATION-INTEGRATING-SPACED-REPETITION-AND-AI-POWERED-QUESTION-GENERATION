package backend.dev.PLA.annotation;

import backend.dev.PLA.dto.request.Quiz.WeekScheduleRequest;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.time.temporal.ChronoUnit;

@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = CheckDateSchedule.Validator.class)
public @interface CheckDateSchedule {
    String message() default "SCHEDULE_DATE_RANGE_INVALID";

    int maxDays() default 8;

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    class Validator implements ConstraintValidator<CheckDateSchedule, WeekScheduleRequest> {
        private int maxDays;

        @Override
        public void initialize(CheckDateSchedule annotation) {
            this.maxDays = annotation.maxDays();
        }

        @Override
        public boolean isValid(WeekScheduleRequest request, ConstraintValidatorContext context) {
            if (request == null || request.getStartDate() == null || request.getEndDate() == null) {
                return true;
            }
            boolean valid = !request.getStartDate().isAfter(request.getEndDate())
                    && ChronoUnit.DAYS.between(request.getStartDate(), request.getEndDate()) <= maxDays;
            if (!valid) {
                context.disableDefaultConstraintViolation();
                context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                        .addPropertyNode("endDate")
                        .addConstraintViolation();
            }
            return valid;
        }
    }
}
