package toptrumps.lobby;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Catches obviously offensive names, including common disguises such as "sh1t" and "f u c k". It
 * can't catch everything, so it leans towards allowing real names and hosts can remove players.
 */
final class NameFilter {

    private static final Set<String> WORDS = new HashSet<>(); //blocked as a whole word
    private static final List<String> PARTS = new ArrayList<>(); //blocked anywhere in a word

    static {
        try (InputStream file = NameFilter.class.getResourceAsStream("/blocked-names.txt")) {
            new String(file.readAllBytes(), StandardCharsets.UTF_8).lines().map(String::strip)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .forEach(line -> {
                        if (line.startsWith("*")) {
                            PARTS.add(line.substring(1));
                        } else {
                            WORDS.add(line);
                        }
                    });
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private NameFilter() {
    }

    static boolean isOffensive(String name) {
        String plain = Normalizer.normalize(name, Normalizer.Form.NFKD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        for (String word : words(plain)) {
            for (String undisguised : List.of(word, swapDigits(word))) {
                //"fuuuck" could be hiding one letter or two
                if (isBlocked(undisguised) || isBlocked(undisguised.replaceAll("(.)\\1{2,}", "$1"))
                        || isBlocked(undisguised.replaceAll("(.)\\1{2,}", "$1$1"))) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Joins letters that have been spaced out, so "f u c k" is one word. */
    private static List<String> words(String name) {
        List<String> words = new ArrayList<>();
        StringBuilder letters = new StringBuilder();
        for (String word : name.split("[ _-]+")) {
            if (word.length() == 1) {
                letters.append(word);
            } else {
                words.add(word);
            }
        }
        words.add(letters.toString());
        return words;
    }

    private static String swapDigits(String word) {
        return word.replace('0', 'o').replace('1', 'i').replace('3', 'e').replace('4', 'a').replace('5', 's')
                .replace('7', 't');
    }

    private static boolean isBlocked(String word) {
        String letters = word.replaceAll("\\d+$", ""); //"name99"
        return WORDS.contains(word) || WORDS.contains(letters)
                || (!word.contains("scunthorpe") && PARTS.stream().anyMatch(word::contains));
    }
}
