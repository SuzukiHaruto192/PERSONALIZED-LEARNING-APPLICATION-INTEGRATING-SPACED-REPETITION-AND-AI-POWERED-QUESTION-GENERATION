package backend.dev.PLA.mapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import backend.dev.PLA.dto.response.quiz.PassageResponse;
import backend.dev.PLA.entities.quiz.Passage;
import backend.dev.PLA.entities.quiz.Quiz;
import org.junit.jupiter.api.Test;

class PassageMapperTest {

    private final Quiz quiz = Quiz.builder().id(1L).title("Quiz A").build();

    private Passage passage(String audioUrl) {
        return Passage.builder()
                .id(7L)
                .quiz(quiz)
                .position((short) 1)
                .content("Transcript")
                .audioUrl(audioUrl)
                .build();
    }

    @Test
    void readingPassage_keepsContent_evenWithoutAnswers() {
        PassageResponse response = PassageMapper.toPassageResponse(passage(null), 2, false);

        assertEquals(7L, response.getId());
        assertEquals(1L, response.getQuizId());
        assertEquals((short) 1, response.getPosition());
        assertEquals(2, response.getQuestionCount());
        assertEquals("Transcript", response.getContent());
        assertNull(response.getAudioUrl());
    }

    @Test
    void blankAudioUrl_treatedAsReading_keepsContent() {
        PassageResponse response = PassageMapper.toPassageResponse(passage("   "), 0, false);

        assertEquals("Transcript", response.getContent());
    }

    @Test
    void listeningPassage_withoutAnswers_hidesTranscript() {
        PassageResponse response = PassageMapper.toPassageResponse(passage("https://cdn/a.wav"), 0, false);

        assertNull(response.getContent());
        assertEquals("https://cdn/a.wav", response.getAudioUrl());
    }

    @Test
    void listeningPassage_withAnswers_showsTranscript() {
        PassageResponse response = PassageMapper.toPassageResponse(passage("https://cdn/a.wav"), 0, true);

        assertEquals("Transcript", response.getContent());
        assertEquals("https://cdn/a.wav", response.getAudioUrl());
    }
}
