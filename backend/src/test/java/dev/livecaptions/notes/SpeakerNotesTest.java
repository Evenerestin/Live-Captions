package dev.livecaptions.notes;

import static org.assertj.core.api.Assertions.assertThat;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.model.output.Response;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SpeakerNotesTest {
    private static final String NOTES = """
            # Glossary
            - MoQ relay: the server that forwards the stream to viewers.
            - MoQ: Media over QUIC, a streaming protocol.
            - Nemotron: the streaming speech recognition model.
            - Spring Boot: the Java framework of the backend.
            - sherpa-onnx: library that runs speech models locally.
            - Ollama: runs language models on a local computer.

            The second part is hosted by Anna Kowalska.
            """;

    /** Points one way for anything about weather and the other way for everything else. */
    private static final EmbeddingModel WEATHER =
            model(text -> text.contains("rain") || text.contains("deszcz") ? new float[] {1, 0} : new float[] {0, 1});

    private static final EmbeddingModel BROKEN = model(text -> {
        throw new IllegalStateException("not running");
    });

    private static EmbeddingModel model(Function<String, float[]> vector) {
        return new EmbeddingModel() {
            @Override
            public Response<List<Embedding>> embedAll(List<TextSegment> segments) {
                return Response.from(segments.stream().map(s -> Embedding.from(vector.apply(s.text()))).toList());
            }
        };
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
        "Przekaźnik mok wysyła obraz do widzów. | MoQ relay",
        "Używamy modelu nemo tron. | Nemotron",
        "Backend napisaliśmy w spring but. | Spring Boot",
        "Wir benutzen die Bibliothek scherpa onyx. | sherpa-onnx",
        "El modelo se ejecuta con o llama. | Ollama",
        "Zapraszam Annę Kowalską na scenę. | Anna Kowalska",
    })
    void findsMisheardNamesBySound(String sentence, String name) {
        assertThat(new SpeakerNotes(NOTES, BROKEN, BROKEN, 0.5).find(sentence)).anyMatch(passage -> passage.contains(name));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "Jutro będzie padać deszcz, więc weźcie parasole.",
        "Der Hund schläft unter dem Tisch.",
        "Hoy vamos a cocinar una sopa de verduras.",
        "Serdeczne pozdrowienia dla wszystkich.",
        "",
    })
    void unrelatedSentencesGetNoNotes(String sentence) {
        assertThat(new SpeakerNotes(NOTES, BROKEN, BROKEN, 0.5).find(sentence)).isEmpty();
    }

    @Test
    void findsPassagesByMeaningOnceIndexed() {
        var notes = new SpeakerNotes("Expect rain in the north.\nThe market opens at nine.", WEATHER, WEATHER, 0.5);
        assertThat(notes.find("Będzie padać deszcz.")).isEmpty();
        notes.index();
        assertThat(notes.find("Będzie padać deszcz.")).containsExactly("Expect rain in the north.");
    }

    @Test
    void worksWithoutTheEmbeddingModel() {
        var notes = new SpeakerNotes(NOTES, BROKEN, BROKEN, 0.5);
        notes.index();
        assertThat(notes.find("Używamy modelu nemo tron.")).hasSize(1);
    }

    @Test
    void emptyNotesFindNothing() {
        var notes = new SpeakerNotes(" \n\n - \n", BROKEN, BROKEN, 0.5);
        notes.index();
        assertThat(notes.find("Używamy modelu nemo tron.")).isEmpty();
    }

    @Test
    void cutsLongTextBetweenSentencesAndLimitsItsSize() {
        String sentence = "This sentence is repeated until the line is long. ";
        List<Passage> passages = Passage.split(sentence.repeat(20));
        assertThat(passages).hasSizeGreaterThan(1).allMatch(p -> p.text().length() <= Passage.MAX_LENGTH);
        assertThat(passages).allMatch(p -> p.text().endsWith("long."));
        assertThat(Passage.split("x".repeat(1000))).allMatch(p -> p.text().length() <= Passage.MAX_LENGTH);
        assertThat(Passage.split("line\n".repeat(1000))).hasSize(Passage.MAX_PASSAGES);
    }
}
