package dev.livecaptions.notes;

import dev.langchain4j.data.embedding.Embedding;
import dev.langchain4j.data.segment.TextSegment;
import dev.langchain4j.model.embedding.EmbeddingModel;
import dev.langchain4j.store.embedding.CosineSimilarity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.stream.IntStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The retrieval half of context-aware captions: finds the passages of the speaker's notes that belong
 * to a sentence. Two searches complement each other. Vectors find passages about the same thing in any
 * language; sound finds names that were misheard, which have no meaning a vector could capture.
 *
 * <p>Lives in memory for one session. The notes are never written to disk or logged.
 */
public final class SpeakerNotes {
    private static final Logger log = LoggerFactory.getLogger(SpeakerNotes.class);

    private static final int MAX_BY_SOUND = 3;
    private static final int MAX_BY_MEANING = 2;
    private static final double MIN_SOUND_SIMILARITY = 0.75;
    /** Shorter keys have too many neighbors one letter away. */
    private static final int MIN_FUZZY_KEY = 5;

    private final List<Passage> passages;
    private final EmbeddingModel indexing;
    private final EmbeddingModel searching;
    private final double minScore;
    /** Null until every passage has its vector. */
    private volatile List<Embedding> vectors;

    private record Match(int passage, double score) {}

    /**
     * @param indexing embeds all passages at once, so it needs a longer timeout than {@code searching}
     * @param searching embeds one sentence while viewers wait for its caption
     */
    public SpeakerNotes(String notes, EmbeddingModel indexing, EmbeddingModel searching, double minScore) {
        this.passages = Passage.split(notes);
        this.indexing = indexing;
        this.searching = searching;
        this.minScore = minScore;
    }

    /** Computes the vectors. Until it is done, or if it fails, passages are found by sound only. */
    public void index() {
        if (passages.isEmpty()) {
            return;
        }
        long started = System.nanoTime();
        try {
            // The prefixes are the ones EmbeddingGemma was trained with.
            var segments = passages.stream().map(p -> TextSegment.from("title: none | text: " + p.text())).toList();
            vectors = indexing.embedAll(segments).content();
            log.info("Indexed {} passages of notes in {} ms", passages.size(), (System.nanoTime() - started) / 1_000_000);
        } catch (RuntimeException e) {
            log.warn("Notes are searched by sound only, the embedding model is not available: {}", e.toString());
        }
    }

    /** @return passages that belong to the sentence, best first; empty when none does */
    public List<String> find(String sentence) {
        var found = new LinkedHashSet<Integer>();
        bySound(sentence).forEach(match -> found.add(match.passage()));
        int sound = found.size();
        byMeaning(sentence).forEach(match -> found.add(match.passage()));
        log.info("Notes for this sentence: {} by sound, {} more by meaning", sound, found.size() - sound);
        return found.stream().map(i -> passages.get(i).text()).toList();
    }

    private List<Match> bySound(String sentence) {
        String[] words = sentence.strip().split("[\\s-]+");
        return best(IntStream.range(0, passages.size())
                .mapToObj(i -> new Match(i, passages.get(i).terms().stream()
                        .mapToDouble(term -> similarity(term, words)).max().orElse(0)))
                .toList(), MIN_SOUND_SIMILARITY, MAX_BY_SOUND);
    }

    /** Best match of the term anywhere in the sentence. Recognition often splits a name into more words. */
    private static double similarity(Passage.Term term, String[] words) {
        double best = 0;
        for (int from = 0; from < words.length; from++) {
            var spoken = new StringBuilder();
            for (int to = from; to < Math.min(words.length, from + term.words() + 2); to++) {
                String key = SoundKey.of(spoken.append(words[to]).toString());
                if (key.equals(term.key())) {
                    return 1;
                }
                if (Math.min(key.length(), term.key().length()) >= MIN_FUZZY_KEY) {
                    best = Math.max(best, SoundKey.similarity(key, term.key()));
                }
            }
        }
        return best;
    }

    private List<Match> byMeaning(String sentence) {
        List<Embedding> index = vectors;
        if (index == null) {
            return List.of();
        }
        try {
            Embedding query = searching.embed("task: search result | query: " + sentence).content();
            var matches = new ArrayList<Match>();
            for (int i = 0; i < index.size(); i++) {
                matches.add(new Match(i, CosineSimilarity.between(query, index.get(i))));
            }
            return best(matches, minScore, MAX_BY_MEANING);
        } catch (RuntimeException e) {
            log.warn("Searching the notes by meaning failed: {}", e.toString());
            return List.of();
        }
    }

    private static List<Match> best(List<Match> matches, double minimum, int count) {
        return matches.stream()
                .filter(match -> match.score() >= minimum)
                .sorted(Comparator.comparingDouble(Match::score).reversed())
                .limit(count)
                .toList();
    }
}
