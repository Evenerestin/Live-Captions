package dev.livecaptions.translate;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class EnglishDetectorTest {
    @ParameterizedTest
    @ValueSource(strings = {
        "However, due to the slow communication channels, styles in the West could lag behind by twenty five to thirty years",
        "Now I'm going to show you how it works.",
        "Hello and welcome to the stream."
    })
    void acceptsEnglish(String text) {
        assertThat(EnglishDetector.isEnglish(text)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "",
        "However",
        "Dzisiaj to ja mam nowy plan i to jest on",
        "Zgodnie z oświadczeniem biura gubernatora",
        "Nur die Wurst hat zwei",
        "Ne vous demandez pas ce que votre pays peut faire pour vous",
        "pregunta que puedes hacer por tu pais",
        "He was in de tuin en at een appel",
        "Пітай, що твоя країна може зробити для тебе"
    })
    void rejectsOtherLanguagesAndFragments(String text) {
        assertThat(EnglishDetector.isEnglish(text)).isFalse();
    }
}
