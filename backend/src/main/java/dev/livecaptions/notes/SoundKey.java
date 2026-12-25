package dev.livecaptions.notes;

import java.text.Normalizer;
import java.util.Locale;

/**
 * Reduces words to roughly how they sound, so a name that speech recognition wrote down wrong still
 * resembles the real one: "mok" and "MoQ", or "o llama" and "Ollama". Works for Latin script only.
 */
final class SoundKey {
    private static final String[][] SPELLINGS = {
        {"sch", "s"}, {"sh", "s"}, {"sz", "s"}, {"ch", "k"}, {"cz", "c"}, {"ph", "f"}, {"th", "t"},
        {"oo", "u"}, {"ou", "u"}, {"qu", "k"}, {"c", "k"}, {"q", "k"}, {"x", "ks"}, {"w", "v"},
        {"y", "i"}, {"j", "i"}, {"z", "s"}, {"ł", "l"}, {"ß", "s"},
    };

    private SoundKey() {}

    static String of(String text) {
        String key = Normalizer.normalize(text.toLowerCase(Locale.ROOT), Normalizer.Form.NFD)
                .replaceAll("[^\\p{L}\\p{N}]", "");
        for (String[] spelling : SPELLINGS) {
            key = key.replace(spelling[0], spelling[1]);
        }
        return key.replaceAll("(\\p{L})\\1+", "$1");
    }

    /** @return 1 for equal keys, 0 for nothing in common */
    static double similarity(String a, String b) {
        int longer = Math.max(a.length(), b.length());
        return longer == 0 ? 0 : 1 - (double) distance(a, b) / longer;
    }

    private static int distance(String a, String b) {
        int[] row = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            row[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            int diagonal = row[0];
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int substitute = diagonal + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1);
                diagonal = row[j];
                row[j] = Math.min(substitute, Math.min(row[j], row[j - 1]) + 1);
            }
        }
        return row[b.length()];
    }
}
