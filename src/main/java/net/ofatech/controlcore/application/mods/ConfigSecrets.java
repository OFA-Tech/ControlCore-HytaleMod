package net.ofatech.controlcore.application.mods;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Hides passwords, keys and tokens in another mod's config files. A value is hidden by the name it is kept under (and
 * the names of the objects around it), and a password written inside an address is hidden by its place in the address.
 * A name list hides some harmless values (a value called {@code maxTokens}) and misses a secret kept under a plain name
 * (a value called {@code value}); an admin reads those on disk.
 */
public final class ConfigSecrets {

    static final String HIDDEN = "******";

    private static final String SEPARATOR = " = ";
    private static final String CUT = "...";

    /** A name that contains one of these hides its value, and everything inside an object of that name. */
    private static final List<String> ALWAYS =
            List.of("password", "passwd", "secret", "token", "webhook", "credential");

    /** Whole words of a name (split at capitals and at anything that is not a letter or digit). */
    private static final Set<String> WORDS = Set.of("auth", "authorization", "pass", "pwd");

    private static final Pattern WORD_BREAK = Pattern.compile("(?<=[a-z0-9])(?=[A-Z])|[^A-Za-z0-9]+");

    /** The user name may hold an at sign ({@code smtp://me@site.com:password@host}); the first colon after it starts the password. */
    private static final String SCHEME_AND_USER = "([A-Za-z][A-Za-z0-9+.\\-]*://[^/:?#\"\\s\\[\\],]*:)";

    /**
     * {@code scheme://user:password@host}: the part between the colon and the last at sign before the path. A password
     * holding a slash, a question mark or a hash is not found; an address writes them as %2F, %3F and %23.
     */
    private static final Pattern ADDRESS = Pattern.compile(SCHEME_AND_USER + "[^/?#\"\\s]*@");

    /** The same address cut short before its at sign, so everything after the colon may be the password. */
    private static final Pattern CUT_ADDRESS = Pattern.compile(SCHEME_AND_USER + "[^/?#\"\\s]*\\.\\.\\.$");

    private ConfigSecrets() {}

    /**
     * @param path a value's place in the file as the catalog writes it, for example {@code db.password} or
     *     {@code tokens[0].id}
     */
    public static boolean looksSecret(String path) {
        String[] segments = path.split("\\.", -1);
        for (int index = 0; index < segments.length; index++) {
            String name = segments[index].replaceAll("\\[\\d*]", "");
            boolean last = index == segments.length - 1;
            if (containsAlways(name) || (last ? hasSecretWord(name) : isSecretObject(name))) {
                return true;
            }
        }
        return false;
    }

    /** The lines of a file as the catalog flattened them ({@code path = value}), with the secrets hidden. */
    static List<String> hide(List<String> lines) {
        List<String> shown = new ArrayList<>(lines.size());
        for (String line : lines) {
            int at = line.indexOf(SEPARATOR);
            if (at <= 0) {
                shown.add(line);
                continue;
            }
            String head = line.substring(0, at + SEPARATOR.length());
            shown.add(
                    looksSecret(line.substring(0, at))
                            ? head + HIDDEN
                            : head + hideAddresses(line.substring(head.length())));
        }
        return shown;
    }

    private static String hideAddresses(String value) {
        String hidden = ADDRESS.matcher(value).replaceAll("$1" + HIDDEN + "@");
        return CUT_ADDRESS.matcher(hidden).replaceAll("$1" + HIDDEN + CUT);
    }

    private static boolean containsAlways(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return ALWAYS.stream().anyMatch(lower::contains);
    }

    /** The last value of an object: any word of its name that says "key", "auth" and so on. */
    private static boolean hasSecretWord(String name) {
        for (String word : WORD_BREAK.split(name)) {
            if (isKey(word) || WORDS.contains(word.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    /** An object that holds secrets: its last word is a key ({@code apiKeys}, {@code licenseKey}) or it is an auth word. */
    private static boolean isSecretObject(String name) {
        String[] words = WORD_BREAK.split(name);
        boolean keys = words.length > 0 && isKey(words[words.length - 1]);
        return keys || java.util.Arrays.stream(words).anyMatch(word -> WORDS.contains(word.toLowerCase(Locale.ROOT)));
    }

    private static boolean isKey(String word) {
        String lower = word.toLowerCase(Locale.ROOT);
        return lower.endsWith("key") || lower.endsWith("keys");
    }
}
