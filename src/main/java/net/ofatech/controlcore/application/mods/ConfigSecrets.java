package net.ofatech.controlcore.application.mods;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Hides the values of passwords, keys and tokens in another mod's config files, by the name of the value only. A name
 * list hides some harmless values (a value called {@code maxTokens}) and misses a secret kept under a plain name; an
 * admin reads those on disk.
 */
final class ConfigSecrets {

    static final String HIDDEN = "******";

    private static final String SEPARATOR = " = ";

    /** A name that contains one of these hides its value, and everything inside an object of that name. */
    private static final List<String> ALWAYS =
            List.of("password", "passwd", "secret", "token", "webhook", "credential");

    /** Whole words of a name (split at capitals and at anything that is not a letter or digit). */
    private static final Set<String> WORDS = Set.of("auth", "authorization", "pass", "pwd");

    private static final Pattern WORD_BREAK = Pattern.compile("(?<=[a-z0-9])(?=[A-Z])|[^A-Za-z0-9]+");

    private ConfigSecrets() {}

    /**
     * @param path a value's place in the file as the catalog writes it, for example {@code db.password} or
     *     {@code tokens[0].id}
     */
    static boolean looksSecret(String path) {
        String[] segments = path.split("\\.", -1);
        for (int index = 0; index < segments.length; index++) {
            String name = segments[index];
            if (containsAlways(name)) {
                return true;
            }
            if (index == segments.length - 1 && hasSecretWord(name)) {
                return true;
            }
        }
        return false;
    }

    /** The lines of a file as the catalog flattened them ({@code path = value}), with the secret values hidden. */
    static List<String> hide(List<String> lines) {
        List<String> shown = new ArrayList<>(lines.size());
        for (String line : lines) {
            int at = line.indexOf(SEPARATOR);
            shown.add(
                    at > 0 && looksSecret(line.substring(0, at))
                            ? line.substring(0, at + SEPARATOR.length()) + HIDDEN
                            : line);
        }
        return shown;
    }

    private static boolean containsAlways(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return ALWAYS.stream().anyMatch(lower::contains);
    }

    private static boolean hasSecretWord(String name) {
        for (String word : WORD_BREAK.split(name)) {
            String lower = word.toLowerCase(Locale.ROOT);
            if (lower.endsWith("key") || lower.endsWith("keys") || WORDS.contains(lower)) {
                return true;
            }
        }
        return false;
    }
}
