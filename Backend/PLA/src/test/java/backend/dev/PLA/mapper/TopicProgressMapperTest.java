package backend.dev.PLA.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;

import backend.dev.PLA.dto.response.quiz.DueTopicProgressResponse;
import backend.dev.PLA.dto.response.quiz.WeekScheduleResponse;
import backend.dev.PLA.entities.quiz.Skill;
import backend.dev.PLA.entities.quiz.Topic;
import backend.dev.PLA.entities.quiz.UserTopicProgress;
import backend.dev.PLA.entities.quiz.UserTopicProgressId;
import backend.dev.PLA.enums.CefrLevel;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class TopicProgressMapperTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 13);
    private static final short LISTENING = 1;

    @Test
    void toWeekResponse_mapsSkillTopicAndDate() {
        WeekScheduleResponse response = TopicProgressMapper.toWeekResponse(progress(TODAY.plusDays(2)), TODAY);

        assertEquals(TODAY.plusDays(2), response.getNextReviewDate());
        DueTopicProgressResponse due = response.getDueTopicProgressResponse();
        assertEquals(1L, due.getSkill().getId());
        assertEquals("Listening", due.getSkill().getName());
        assertEquals(30L, due.getTopic().getId());
        assertEquals("airport", due.getTopic().getSlug());
        assertEquals("Sân bay", due.getTopic().getNameVi());
        assertEquals("Airport", due.getTopic().getNameEn());
        assertEquals(CefrLevel.B1, due.getTopic().getCefrLevel());
    }

    @Test
    void toWeekResponse_futureDate_overdueIsZero() {
        assertEquals(0L, overdue(TODAY.plusDays(5)));
    }

    @Test
    void toWeekResponse_dueToday_overdueIsZero() {
        assertEquals(0L, overdue(TODAY));
    }

    @Test
    void toWeekResponse_pastDate_countsOverdueDays() {
        assertEquals(3L, overdue(TODAY.minusDays(3)));
    }

    private long overdue(LocalDate nextReview) {
        return TopicProgressMapper.toWeekResponse(progress(nextReview), TODAY)
                .getDueTopicProgressResponse()
                .getOverdueDays();
    }

    private UserTopicProgress progress(LocalDate nextReview) {
        Skill skill = Skill.builder()
                .id(LISTENING)
                .code("LISTENING")
                .name("Listening")
                .build();
        Topic topic = Topic.builder()
                .id(30L)
                .slug("airport")
                .nameVi("Sân bay")
                .nameEn("Airport")
                .cefrLevel(CefrLevel.B1)
                .build();
        return UserTopicProgress.builder()
                .id(new UserTopicProgressId(9L, LISTENING, 30L))
                .skill(skill)
                .topic(topic)
                .nextReviewDate(nextReview)
                .build();
    }
}
