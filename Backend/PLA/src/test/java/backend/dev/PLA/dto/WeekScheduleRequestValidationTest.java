package backend.dev.PLA.dto;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import backend.dev.PLA.dto.request.Quiz.WeekScheduleRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Validate {@link WeekScheduleRequest}: @NotNull từng ngày và @CheckDateSchedule (start <= end, tối đa 8 ngày). */
class WeekScheduleRequestValidationTest {
    private static final LocalDate START = LocalDate.of(2026, 12, 14);

    private final Validator validator =
            Validation.buildDefaultValidatorFactory().getValidator();

    private WeekScheduleRequest request(LocalDate start, LocalDate end) {
        return WeekScheduleRequest.builder().startDate(start).endDate(end).build();
    }

    // field -> message của từng vi phạm
    private Map<String, String> errors(WeekScheduleRequest request) {
        return validator.validate(request).stream()
                .collect(Collectors.toMap(
                        v -> v.getPropertyPath().toString(), ConstraintViolation::getMessage, (a, b) -> a));
    }

    @Test
    void fullWeek_isValid() {
        assertTrue(errors(request(START, START.plusDays(6))).isEmpty());
    }

    @Test
    void sameDay_isValid() {
        assertTrue(errors(request(START, START)).isEmpty());
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 7, 8})
    void rangeUpToMaxDays_isValid(int days) {
        assertTrue(errors(request(START, START.plusDays(days))).isEmpty());
    }

    @Test
    void rangeLongerThanMaxDays_isInvalidOnEndDate() {
        assertEquals(
                Map.of("endDate", "SCHEDULE_DATE_RANGE_INVALID"), errors(request(START, START.plusDays(9))));
    }

    @Test
    void startAfterEnd_isInvalidOnEndDate() {
        assertEquals(
                Map.of("endDate", "SCHEDULE_DATE_RANGE_INVALID"), errors(request(START, START.minusDays(1))));
    }

    @Test
    void missingStartDate_onlyNotNullError() {
        assertEquals(Map.of("startDate", "SCHEDULE_DATE_REQUIRED"), errors(request(null, START)));
    }

    @Test
    void missingEndDate_onlyNotNullError() {
        assertEquals(Map.of("endDate", "SCHEDULE_DATE_REQUIRED"), errors(request(START, null)));
    }

    @Test
    void missingBoth_twoNotNullErrors() {
        assertEquals(Set.of("startDate", "endDate"), errors(request(null, null)).keySet());
    }
}
