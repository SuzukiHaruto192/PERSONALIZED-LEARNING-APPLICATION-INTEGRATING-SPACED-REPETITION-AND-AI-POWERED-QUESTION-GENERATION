package backend.dev.PLA.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import backend.dev.PLA.entities.user.User;
import backend.dev.PLA.exceptions.ErrorCode;
import backend.dev.PLA.security.CustomUserDetail;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Integration test cho API kế hoạch học trên Postgres thật (schema do Flyway tạo). */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class ScheduleControllerIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    Clock clock;

    long userA;
    long userB;

    @BeforeEach
    void resetData() {
        jdbc.execute("TRUNCATE users RESTART IDENTITY CASCADE");
        userA = insertUser("userA");
        userB = insertUser("userB");
    }

    // ===================== GET /study-plans =====================

    @Nested
    class GetPlans {
        @Test
        void returnsOnlyMine_newestFirst_includingInactive() throws Exception {
            // Thứ tự chèn khác thứ tự created_at để chắc chắn sắp theo created_at
            long newest = insertPlan(userA, "Mới nhất", true, "2026-12-20T00:00:00Z");
            long oldest = insertPlan(userA, "Cũ nhất", false, "2026-12-01T00:00:00Z");
            long sameTime = insertPlan(userA, "Trùng giờ, id lớn hơn", true, "2026-12-20T00:00:00Z");
            insertPlan(userB, "Của người khác", true, "2026-12-21T00:00:00Z");

            mockMvc.perform(get("/api/v1/study-plans").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(1000))
                    .andExpect(jsonPath("$.data[*].id").value(contains((int) sameTime, (int) newest, (int) oldest)))
                    .andExpect(jsonPath("$.data[2].title").value("Cũ nhất"))
                    .andExpect(jsonPath("$.data[2].endDate").value("2027-01-31"))
                    .andExpect(jsonPath("$.data[2].isActive").value(false));
        }

        @Test
        void noPlans_returnsEmptyList() throws Exception {
            mockMvc.perform(get("/api/v1/study-plans").with(as(userA)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data").value(hasSize(0)));
        }

        @Test
        void unauthenticated_returns401() throws Exception {
            mockMvc.perform(get("/api/v1/study-plans")).andExpect(status().isUnauthorized());
        }
    }

    // ===================== DELETE /study-plans/{planId}/tasks/{taskId}/days/{date} =====================

    @Nested
    class DeleteTaskDay {
        static final String URL = "/api/v1/study-plans/{planId}/tasks/{taskId}/days/{date}";

        long planId;
        long taskId;
        long otherTaskId;

        @BeforeEach
        void prepare() {
            planId = insertPlan(userA, "Kế hoạch", true, "2026-12-20T00:00:00Z");
            taskId = insertTask(planId, "2026-12-21", "2026-12-23");
            otherTaskId = insertTask(planId, "2026-12-21");
        }

        @Test
        void deletesOnlyThatDayOfThatTask() throws Exception {
            mockMvc.perform(delete(URL, planId, taskId, "2026-12-21").with(as(userA)))
                    .andExpect(status().isNoContent());

            assertThat(daysOf(taskId)).containsExactly("2026-12-23");
            assertThat(daysOf(otherTaskId)).containsExactly("2026-12-21");
            assertThat(taskCount()).isEqualTo(2);
        }

        @Test
        void lastDay_deletesTaskToo() throws Exception {
            mockMvc.perform(delete(URL, planId, otherTaskId, "2026-12-21").with(as(userA)))
                    .andExpect(status().isNoContent());

            assertThat(taskCount()).isEqualTo(1);
            assertThat(daysOf(taskId)).hasSize(2);
        }

        @Test
        void planOfOtherUser_returnsPlanNotFound() throws Exception {
            mockMvc.perform(delete(URL, planId, taskId, "2026-12-21").with(as(userB)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.STUDY_PLAN_NOT_FOUND.getCode()));
            assertThat(daysOf(taskId)).hasSize(2);
        }

        @Test
        void taskNotInPlan_returnsDayNotFound() throws Exception {
            // User B dùng kế hoạch của mình để xoá công việc của user A
            long planB = insertPlan(userB, "Của B", true, "2026-12-20T00:00:00Z");
            mockMvc.perform(delete(URL, planB, taskId, "2026-12-21").with(as(userB)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.STUDY_TASK_DAY_NOT_FOUND.getCode()));
            assertThat(daysOf(taskId)).hasSize(2);
        }

        @Test
        void dateNotScheduled_returnsDayNotFound() throws Exception {
            mockMvc.perform(delete(URL, planId, taskId, "2026-12-22").with(as(userA)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.STUDY_TASK_DAY_NOT_FOUND.getCode()));
        }

        @Test
        void invalidDate_returns400() throws Exception {
            mockMvc.perform(delete(URL, planId, taskId, "21-12-2026").with(as(userA)))
                    .andExpect(status().isBadRequest());
        }
    }

    // ===================== PUT / DELETE /study-plans/{planId}/tasks/{taskId} =====================

    @Nested
    class UpdateAndDeleteTask {
        static final String URL = "/api/v1/study-plans/{planId}/tasks/{taskId}";

        long planId;
        long taskId;
        long otherTaskId;

        @BeforeEach
        void prepare() {
            planId = insertPlan(userA, "Kế hoạch", true, "2026-12-20T00:00:00Z"); // end_date 2027-01-31
            taskId = insertTask(planId, "2026-12-21", "2026-12-23");
            otherTaskId = insertTask(planId, "2026-12-21");
            jdbc.update("UPDATE study_task_days SET is_completed = TRUE WHERE task_id = ?", taskId);
        }

        @Test
        void update_overwritesFields_andKeepsCompletionOfRemainingDays() throws Exception {
            // Bỏ 23/12, giữ 21/12 (đã hoàn thành), thêm 28/12 và 25/12; ngày trùng chỉ lưu 1 lần
            update(userA, planId, taskId, "\"2026-12-28\", \"2026-12-21\", \"2026-12-25\", \"2026-12-25\"")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(taskId))
                    .andExpect(jsonPath("$.data.title").value("Tên mới"))
                    .andExpect(jsonPath("$.data.durationMinutes").value(45))
                    .andExpect(jsonPath("$.data.daysOfWeek").value(contains(1, 5)))
                    .andExpect(jsonPath("$.data.savedDates[*].date")
                            .value(contains("2026-12-21", "2026-12-25", "2026-12-28")))
                    .andExpect(jsonPath("$.data.savedDates[*].isCompleted").value(contains(true, false, false)));

            assertThat(daysOf(taskId)).containsExactly("2026-12-21", "2026-12-25", "2026-12-28");
            assertThat(daysOf(otherTaskId)).containsExactly("2026-12-21");
        }

        @Test
        void update_dateAfterPlanEnd_returns1159_andChangesNothing() throws Exception {
            update(userA, planId, taskId, "\"2027-02-01\"")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.STUDY_TASK_DATE_AFTER_PLAN_END.getCode()));
            assertThat(daysOf(taskId)).containsExactly("2026-12-21", "2026-12-23");
        }

        @Test
        void update_noDates_returns400() throws Exception {
            update(userA, planId, taskId, "")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.savedDates").value("STUDY_TASK_SAVED_DATE_BLANK"));
        }

        @Test
        void update_planOfOtherUser_returnsPlanNotFound() throws Exception {
            update(userB, planId, taskId, "\"2026-12-21\"")
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.STUDY_PLAN_NOT_FOUND.getCode()));
        }

        @Test
        void update_taskNotInPlan_returnsTaskNotFound() throws Exception {
            long planB = insertPlan(userB, "Của B", true, "2026-12-20T00:00:00Z");
            update(userB, planB, taskId, "\"2026-12-21\"")
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.STUDY_TASK_NOT_FOUND.getCode()));
            assertThat(daysOf(taskId)).hasSize(2);
        }

        @Test
        void delete_removesTaskWithAllDays_andKeepsOthers() throws Exception {
            mockMvc.perform(delete(URL, planId, taskId).with(as(userA))).andExpect(status().isNoContent());

            assertThat(daysOf(taskId)).isEmpty();
            assertThat(taskCount()).isEqualTo(1);
            assertThat(daysOf(otherTaskId)).hasSize(1);
        }

        @Test
        void delete_notOwnedOrNotInPlan_returns404() throws Exception {
            mockMvc.perform(delete(URL, planId, taskId).with(as(userB)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.STUDY_PLAN_NOT_FOUND.getCode()));
            long planB = insertPlan(userB, "Của B", true, "2026-12-20T00:00:00Z");
            mockMvc.perform(delete(URL, planB, taskId).with(as(userB)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.STUDY_TASK_NOT_FOUND.getCode()));
            assertThat(taskCount()).isEqualTo(2);
        }

        ResultActions update(long userId, long planId, long taskId, String dates) throws Exception {
            return mockMvc.perform(put(URL, planId, taskId)
                    .with(as(userId))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"title\": \"  Tên mới  \", \"durationMinutes\": 45, \"daysOfWeek\": [5, 1],"
                            + " \"savedDates\": [" + dates + "]}"));
        }
    }

    // ===================== PUT /study-plans/{planId} =====================

    @Nested
    class UpdatePlan {
        LocalDate today;
        long planId;

        @BeforeEach
        void prepare() {
            today = LocalDate.now(clock);
            planId = insertPlan(userA, "Tên cũ", false, "2026-12-20T00:00:00Z");
            setEndDate(today.plusDays(30));
        }

        @Test
        void updatesFields_andKeepsIsActiveWhenOmitted() throws Exception {
            update(userA, "  Tên mới  ", today.plusDays(60), "")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.id").value(planId))
                    .andExpect(jsonPath("$.data.title").value("Tên mới"))
                    .andExpect(jsonPath("$.data.isActive").value(false));

            assertThat(jdbc.queryForMap(
                            "SELECT title, end_date::text AS d, is_active FROM study_plans WHERE id = ?", planId))
                    .containsEntry("title", "Tên mới")
                    .containsEntry("d", today.plusDays(60).toString())
                    .containsEntry("is_active", false);
        }

        @Test
        void changesIsActive() throws Exception {
            update(userA, "Tên", today.plusDays(30), ", \"isActive\": true")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.isActive").value(true));
        }

        @Test
        void endDate_canEqualLastTaskDay_butNotBeforeIt() throws Exception {
            insertTask(planId, today.plusDays(10).toString());

            update(userA, "Tên mới", today.plusDays(9), "")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(ErrorCode.STUDY_PLAN_END_DATE_BEFORE_TASKS.getCode()));
            assertThat(titleOf(planId)).isEqualTo("Tên cũ");

            update(userA, "Tên mới", today.plusDays(10), "").andExpect(status().isOk());
        }

        @Test
        void newEndDateInPast_returns400() throws Exception {
            update(userA, "Tên", today.minusDays(1), "")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.STUDY_PLAN_END_DATE_IN_PAST.getCode()));
        }

        @Test
        void expiredPlan_canBeRenamedWhenEndDateUnchanged() throws Exception {
            setEndDate(today.minusDays(5));
            update(userA, "Tên mới", today.minusDays(5), "").andExpect(status().isOk());
            assertThat(titleOf(planId)).isEqualTo("Tên mới");
        }

        @Test
        void blankTitle_returnsInvalidInput() throws Exception {
            update(userA, " ", today.plusDays(30), "")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_INPUT.getCode()))
                    .andExpect(jsonPath("$.errors.title").value("STUDY_PLAN_TITLE_BLANK"));
        }

        @Test
        void planOfOtherUser_returnsNotFound() throws Exception {
            update(userB, "Hack", today.plusDays(30), "")
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.STUDY_PLAN_NOT_FOUND.getCode()));
            assertThat(titleOf(planId)).isEqualTo("Tên cũ");
        }

        ResultActions update(long userId, String title, LocalDate endDate, String extra) throws Exception {
            return mockMvc.perform(put("/api/v1/study-plans/{planId}", planId)
                    .with(as(userId))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"title\": \"" + title + "\", \"endDate\": \"" + endDate + "\"" + extra + "}"));
        }

        void setEndDate(LocalDate date) {
            jdbc.update("UPDATE study_plans SET end_date = ?::date WHERE id = ?", date.toString(), planId);
        }
    }

    // ===================== DELETE /study-plans/{planId} =====================

    @Nested
    class DeletePlan {
        @Test
        void deletesPlanWithTasksAndDays_keepsOthers() throws Exception {
            long planId = insertPlan(userA, "Xoá", true, "2026-12-20T00:00:00Z");
            long taskId = insertTask(planId, "2026-12-21", "2026-12-23");
            long keptPlan = insertPlan(userA, "Giữ", true, "2026-12-20T00:00:00Z");
            long keptTask = insertTask(keptPlan, "2026-12-21");

            mockMvc.perform(delete("/api/v1/study-plans/{planId}", planId).with(as(userA)))
                    .andExpect(status().isNoContent());

            assertThat(jdbc.queryForList("SELECT id FROM study_plans", Long.class))
                    .containsExactly(keptPlan);
            assertThat(taskCount()).isEqualTo(1);
            assertThat(daysOf(taskId)).isEmpty();
            assertThat(daysOf(keptTask)).hasSize(1);
        }

        @Test
        void planOfOtherUser_returnsNotFound() throws Exception {
            long planId = insertPlan(userA, "Của A", true, "2026-12-20T00:00:00Z");
            mockMvc.perform(delete("/api/v1/study-plans/{planId}", planId).with(as(userB)))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.STUDY_PLAN_NOT_FOUND.getCode()));
            assertThat(titleOf(planId)).isEqualTo("Của A");
        }
    }

    // ===================== POST /study-plans =====================

    @Nested
    class CreatePlan {
        @Test
        void savesTrimmedPlanForCurrentUser_activeByDefault() throws Exception {
            LocalDate endDate = LocalDate.now(clock).plusDays(30);
            create("""
                    {"id": 999, "title": "  IELTS 7.0  ", "description": "   ", "endDate": "%s"}""".formatted(endDate))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.code").value(1000))
                    .andExpect(jsonPath("$.data.id").value(1))
                    .andExpect(jsonPath("$.data.title").value("IELTS 7.0"))
                    .andExpect(jsonPath("$.data.description").isEmpty())
                    .andExpect(jsonPath("$.data.endDate").value(endDate.toString()))
                    .andExpect(jsonPath("$.data.isActive").value(true))
                    .andExpect(jsonPath("$.data.createdAt").isNotEmpty());

            assertThat(jdbc.queryForMap("SELECT user_id, title, description, is_active FROM study_plans"))
                    .containsEntry("user_id", userA)
                    .containsEntry("title", "IELTS 7.0")
                    .containsEntry("description", null)
                    .containsEntry("is_active", true);
        }

        @Test
        void endDateToday_andInactive_isAccepted() throws Exception {
            create("""
                    {"title": "Hôm nay", "endDate": "%s", "isActive": false}""".formatted(LocalDate.now(clock)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.isActive").value(false));
        }

        @Test
        void endDateInPast_returns400_andSavesNothing() throws Exception {
            create("""
                    {"title": "Quá khứ", "endDate": "%s"}""".formatted(LocalDate.now(clock).minusDays(1)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.STUDY_PLAN_END_DATE_IN_PAST.getCode()));
            assertThat(planCount()).isZero();
        }

        @Test
        void missingFields_returnErrorPerField() throws Exception {
            create("{}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_INPUT.getCode()))
                    .andExpect(jsonPath("$.errors.title").value("STUDY_PLAN_TITLE_BLANK"))
                    .andExpect(jsonPath("$.errors.endDate").value("STUDY_PLAN_END_DATE_BLANK"));
        }

        @Test
        void tooLongFields_returnErrorPerField() throws Exception {
            create("""
                    {"title": "%s", "description": "%s", "endDate": "%s"}""".formatted("a".repeat(101), "b".repeat(256), LocalDate.now(clock)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.title").value("STUDY_PLAN_TITLE_SIZE"))
                    .andExpect(jsonPath("$.errors.description").value("STUDY_PLAN_DESCRIPTION_SIZE"));
        }

        ResultActions create(String body) throws Exception {
            return mockMvc.perform(post("/api/v1/study-plans")
                    .with(as(userA))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body));
        }
    }

    // ===================== POST /study-plans/{planId}/tasks =====================

    @Nested
    class CreateTask {
        long planId;

        @BeforeEach
        void prepare() {
            // end_date = 2027-01-31
            planId = insertPlan(userA, "Kế hoạch", true, "2026-12-20T00:00:00Z");
        }

        @Test
        void savesTaskAndDays_sortedAndDeduplicated() throws Exception {
            // Ngày cuối trùng end_date vẫn hợp lệ
            create(
                            userA,
                            planId,
                            body(
                                    "  Luyện nghe  ",
                                    "30",
                                    "[5, 1, 5]",
                                    "[\"2027-01-31\", \"2027-01-04\", \"2027-01-04\"]"))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.data.planId").value(planId))
                    .andExpect(jsonPath("$.data.title").value("Luyện nghe"))
                    .andExpect(jsonPath("$.data.durationMinutes").value(30))
                    .andExpect(jsonPath("$.data.daysOfWeek").value(contains(1, 5)))
                    .andExpect(jsonPath("$.data.savedDates[*].date").value(contains("2027-01-04", "2027-01-31")))
                    .andExpect(jsonPath("$.data.savedDates[*].isCompleted").value(contains(false, false)));

            assertThat(jdbc.queryForObject("SELECT days_of_week FROM study_tasks", String.class))
                    .isEqualTo("1,5");
            assertThat(daysOf(jdbc.queryForObject("SELECT id FROM study_tasks", Long.class)))
                    .containsExactly("2027-01-04", "2027-01-31");
        }

        @Test
        void dateAfterPlanEnd_returns400_andSavesNothing() throws Exception {
            create(userA, planId, body("Luyện nghe", "30", "[1]", "[\"2027-01-04\", \"2027-02-01\"]"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.STUDY_TASK_DATE_AFTER_PLAN_END.getCode()));
            assertThat(taskCount()).isZero();
        }

        @Test
        void planOfOtherUser_returnsNotFound_andSavesNothing() throws Exception {
            create(userB, planId, body("Luyện nghe", "30", "[1]", "[\"2027-01-04\"]"))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.STUDY_PLAN_NOT_FOUND.getCode()));
            assertThat(taskCount()).isZero();
        }

        @Test
        void missingFields_returnErrorPerField() throws Exception {
            create(userA, planId, "{}")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(ErrorCode.INVALID_INPUT.getCode()))
                    .andExpect(jsonPath("$.errors.title").value("STUDY_TASK_TITLE_BLANK"))
                    .andExpect(jsonPath("$.errors.durationMinutes").value("STUDY_TASK_DURATION_BLANK"))
                    .andExpect(jsonPath("$.errors.daysOfWeek").value("STUDY_TASK_DAYS_BLANK"))
                    .andExpect(jsonPath("$.errors.savedDates").value("STUDY_TASK_SAVED_DATE_BLANK"));
        }

        @ParameterizedTest
        @CsvSource({"4, 400", "5, 201", "600, 201", "601, 400"})
        void durationLimits(String minutes, int expectedStatus) throws Exception {
            create(userA, planId, body("Luyện nghe", minutes, "[1]", "[\"2027-01-04\"]"))
                    .andExpect(status().is(expectedStatus));
        }

        @ParameterizedTest
        @CsvSource({"0, 400", "1, 201", "7, 201", "8, 400"})
        void dayOfWeekLimits(String day, int expectedStatus) throws Exception {
            create(userA, planId, body("Luyện nghe", "30", "[" + day + "]", "[\"2027-01-04\"]"))
                    .andExpect(status().is(expectedStatus));
        }

        ResultActions create(long userId, long planId, String body) throws Exception {
            return mockMvc.perform(post("/api/v1/study-plans/{planId}/tasks", planId)
                    .with(as(userId))
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body));
        }

        String body(String title, String minutes, String daysOfWeek, String savedDates) {
            return """
                    {"title": "%s", "durationMinutes": %s, "daysOfWeek": %s, "savedDates": %s}""".formatted(title, minutes, daysOfWeek, savedDates);
        }
    }

    // ===================== GET /study-plans/{planId} =====================

    @Nested
    class GetPlanDetail {
        @Test
        void returnsPlanWithTasksAndTheirOwnDays() throws Exception {
            long planId = insertPlan(userA, "Kế hoạch", true, "2026-12-20T00:00:00Z");
            long first = insertTask(planId, "2026-12-23", "2026-12-21");
            long second = insertTask(planId, "2026-12-22");
            jdbc.update("UPDATE study_task_days SET is_completed = true WHERE study_date = DATE '2026-12-23'");
            // Kế hoạch khác của cùng user không được lẫn vào
            insertTask(insertPlan(userA, "Khác", true, "2026-12-20T00:00:00Z"), "2026-12-24");

            detail(userA, planId)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.plan.id").value(planId))
                    .andExpect(jsonPath("$.data.plan.title").value("Kế hoạch"))
                    .andExpect(jsonPath("$.data.tasks[*].id").value(contains((int) first, (int) second)))
                    .andExpect(jsonPath("$.data.tasks[0].planId").value(planId))
                    .andExpect(jsonPath("$.data.tasks[0].daysOfWeek").value(contains(1, 3)))
                    .andExpect(
                            jsonPath("$.data.tasks[0].savedDates[*].date").value(contains("2026-12-21", "2026-12-23")))
                    .andExpect(jsonPath("$.data.tasks[0].savedDates[*].isCompleted")
                            .value(contains(false, true)))
                    .andExpect(jsonPath("$.data.tasks[1].savedDates[*].date").value(contains("2026-12-22")));
        }

        @Test
        void planWithoutTasks_returnsEmptyTasks() throws Exception {
            long planId = insertPlan(userA, "Trống", true, "2026-12-20T00:00:00Z");
            detail(userA, planId)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.tasks").value(hasSize(0)));
        }

        @Test
        void planOfOtherUserOrMissing_returnsNotFound() throws Exception {
            long planId = insertPlan(userA, "Của A", true, "2026-12-20T00:00:00Z");
            detail(userB, planId)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.STUDY_PLAN_NOT_FOUND.getCode()));
            detail(userA, 999)
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.STUDY_PLAN_NOT_FOUND.getCode()));
        }

        ResultActions detail(long userId, long planId) throws Exception {
            return mockMvc.perform(get("/api/v1/study-plans/{planId}", planId).with(as(userId)));
        }
    }

    // ===================== PATCH /study-plans/tasks/{taskId}/days/{date}/toggle =====================

    @Nested
    class ToggleDay {
        long taskId;

        @BeforeEach
        void prepare() {
            long planId = insertPlan(userA, "Kế hoạch", true, "2026-12-20T00:00:00Z");
            taskId = insertTask(planId, "2026-12-21", "2026-12-23");
        }

        @Test
        void togglesOnThenOff_onlyThatDay() throws Exception {
            toggle(userA, "2026-12-21")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.date").value("2026-12-21"))
                    .andExpect(jsonPath("$.data.isCompleted").value(true));
            assertThat(completedDays()).containsExactly("2026-12-21");

            toggle(userA, "2026-12-21")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.isCompleted").value(false));
            assertThat(completedDays()).isEmpty();
        }

        @Test
        void dateNotScheduled_returnsNotFound() throws Exception {
            toggle(userA, "2026-12-22")
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.STUDY_TASK_DAY_NOT_FOUND.getCode()));
        }

        @Test
        void taskOfOtherUser_returnsNotFound_andKeepsStatus() throws Exception {
            toggle(userB, "2026-12-21")
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.code").value(ErrorCode.STUDY_TASK_DAY_NOT_FOUND.getCode()));
            assertThat(completedDays()).isEmpty();
        }

        @Test
        void invalidDate_returns400() throws Exception {
            toggle(userA, "21-12-2026").andExpect(status().isBadRequest());
        }

        ResultActions toggle(long userId, String date) throws Exception {
            return mockMvc.perform(patch("/api/v1/study-plans/tasks/{taskId}/days/{date}/toggle", taskId, date)
                    .with(as(userId)));
        }

        List<String> completedDays() {
            return jdbc.queryForList(
                    "SELECT study_date::text FROM study_task_days WHERE is_completed ORDER BY study_date",
                    String.class);
        }
    }

    // ===================== Helpers =====================

    RequestPostProcessor as(long userId) {
        return user(new CustomUserDetail(User.builder()
                .id(userId)
                .username("user" + userId)
                .password("x")
                .build()));
    }

    long insertUser(String username) {
        return jdbc.queryForObject(
                "INSERT INTO users (username, password) VALUES (?, 'x') RETURNING id", Long.class, username);
    }

    long insertTask(long planId, String... dates) {
        long taskId = jdbc.queryForObject(
                "INSERT INTO study_tasks (plan_id, title, duration_minutes, days_of_week)"
                        + " VALUES (?, 'Luyện nghe', 30, '1,3') RETURNING id",
                Long.class,
                planId);
        for (String date : dates) {
            jdbc.update("INSERT INTO study_task_days (task_id, study_date) VALUES (?, ?::date)", taskId, date);
        }
        return taskId;
    }

    List<String> daysOf(long taskId) {
        return jdbc.queryForList(
                "SELECT study_date::text FROM study_task_days WHERE task_id = ? ORDER BY study_date",
                String.class,
                taskId);
    }

    String titleOf(long planId) {
        return jdbc.queryForObject("SELECT title FROM study_plans WHERE id = ?", String.class, planId);
    }

    int planCount() {
        return jdbc.queryForObject("SELECT count(*) FROM study_plans", Integer.class);
    }

    int taskCount() {
        return jdbc.queryForObject("SELECT count(*) FROM study_tasks", Integer.class);
    }

    long insertPlan(long userId, String title, boolean active, String createdAt) {
        return jdbc.queryForObject(
                "INSERT INTO study_plans (user_id, title, end_date, is_active, created_at)"
                        + " VALUES (?, ?, DATE '2027-01-31', ?, ?::timestamptz) RETURNING id",
                Long.class,
                userId,
                title,
                active,
                createdAt);
    }
}
