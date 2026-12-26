package backend.dev.PLA.ai;

import static org.assertj.core.api.Assertions.assertThat;

import backend.dev.PLA.services.ai.generation.CustomTopicRules;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class CustomTopicRulesTest {

    @ParameterizedTest(name = "\"{0}\" bị chặn")
    @ValueSource(
            strings = {
                "1234", // không có chữ cái
                "??",
                "a", // dưới 2 ký tự
                "   b  ",
                "aaaaa", // lặp ≥ 4 lần
                "!!!!",
                "sdfghjkl", // cụm dài không nguyên âm
                "Du lịch xkcdfgh",
                "http://x.com", // URL
                "học www.abc",
                "@@@ab@@@", // chữ cái < 50%
                "a1-2-3-4"
            })
    void gibberish_isBlocked(String topic) {
        assertThat(CustomTopicRules.isGibberish(topic)).isTrue();
    }

    @ParameterizedTest(name = "\"{0}\" hợp lệ")
    @ValueSource(
            strings = {
                "Du lịch",
                "Du lịch Đà Lạt",
                "Travel",
                "IELTS Writing Task 2",
                "nuôi mèo",
                "Rhythm and music",
                "CSS/HTML cho người mới",
                "Ẩm thực đường phố"
            })
    void meaningfulTopic_isAllowed(String topic) {
        assertThat(CustomTopicRules.isGibberish(topic)).isFalse();
    }
}
