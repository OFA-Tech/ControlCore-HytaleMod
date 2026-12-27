package net.ofatech.controlcore.application.players;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.ChatGate;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;

/**
 * CC-154 chat filter and CC-155 anti-spam. One pass per line: spam first (cheap), then filter.
 * A failing check lets the line through and logs without text. Blocked text is never logged;
 * only an in-memory count is kept for Health. Holders of the {@code players.chat.exempt}
 * right and the server console are neither filtered nor rate checked.
 */
public final class ChatFilter {

    private static final Duration REFUSAL_WINDOW = Duration.ofMinutes(1);
    private static final int KEPT_LINES = 1000;
    private static final int REFUSALS_TO_MUTE = 3;
    private static final Duration MUTE_LENGTH = Duration.ofMinutes(1);

    // Normalisation: lower case, char swaps (0/o 1/i 3/e @/a $/s), accents removed. Runs of equal
    // letters are no longer collapsed: each blocked entry compiles to one regex where a run of n
    // equal letters needs n or more of that letter in the line.
    private final Object compileLock = new Object();
    /** Compiled patterns for the current blocked list and whole-word switch; rebuilt when either changes. */
    private volatile Compiled compiled = new Compiled(List.of(), false, List.of());

    private final Setting<List<String>> filterWords;
    private final Setting<Boolean> filterWholeWord;
    private final Setting<Integer> spamMaxLines;
    private final Setting<Integer> spamWindowSeconds;
    private final Setting<Integer> spamMaxSame;
    private final Setting<Integer> spamSameSeconds;

    private final PlayerRights rights;
    private final PlayerNotices notices;
    private final PlayerModeration actions;
    private final Texts texts;
    private final Clock clock;
    private final Log log;

    private final Map<PlayerId, Deque<Line>> lines = new ConcurrentHashMap<>();
    private final Map<PlayerId, Deque<Instant>> refusals = new ConcurrentHashMap<>();
    /** Blocked lines counted for Health, never the text itself. */
    private final AtomicInteger blocked = new AtomicInteger();

    public ChatFilter(
            SettingsRegistry settings,
            PlayerRights rights,
            PlayerNotices notices,
            PlayerModeration actions,
            Texts texts,
            Clock clock,
            Log log) {
        this.rights = rights;
        this.notices = notices;
        this.actions = actions;
        this.texts = texts;
        this.clock = clock;
        this.log = log;

        Text category = Text.of("Moderation");
        filterWords = settings.register(SettingDefinition.server(
                                "controlcore", "chat-filter-words", SettingType.textList(200, 64), List.of())
                        .named(Text.key("controlcore.settings.chat_filter_words.name", "Blocked words"))
                        .describedAs(Text.key(
                                "controlcore.settings.chat_filter_words.desc",
                                "Comma-separated words and phrases blocked from chat. Whole word by default."))
                        .inCategory(category))
                .value();
        filterWholeWord = settings.register(
                        SettingDefinition.server("controlcore", "chat-filter-whole-word", SettingType.bool(), true)
                                .named(Text.key("controlcore.settings.chat_filter_whole_word.name", "Whole words only"))
                                .describedAs(
                                        Text.key(
                                                "controlcore.settings.chat_filter_whole_word.desc",
                                                "When on, a blocked word must match a whole word; when off, any part of a line matches."))
                                .inCategory(category))
                .value();
        spamMaxLines = settings.register(SettingDefinition.server(
                                "controlcore", "chat-spam-max-lines", SettingType.integer(1, 100), 5)
                        .named(Text.key("controlcore.settings.chat_spam_max_lines.name", "Max lines per window"))
                        .describedAs(Text.key(
                                "controlcore.settings.chat_spam_max_lines.desc",
                                "More than this many lines from one player in the spam window are refused."))
                        .inCategory(category))
                .value();
        spamWindowSeconds = settings.register(SettingDefinition.server(
                                "controlcore", "chat-spam-window-seconds", SettingType.integer(1, 3600), 10)
                        .named(Text.key("controlcore.settings.chat_spam_window_seconds.name", "Spam window seconds"))
                        .describedAs(Text.key(
                                "controlcore.settings.chat_spam_window_seconds.desc",
                                "The time window in which lines and repeats are counted."))
                        .inCategory(category))
                .value();
        spamMaxSame = settings.register(
                        SettingDefinition.server("controlcore", "chat-spam-max-same", SettingType.integer(2, 100), 3)
                                .named(Text.key("controlcore.settings.chat_spam_max_same.name", "Max repeated text"))
                                .describedAs(Text.key(
                                        "controlcore.settings.chat_spam_max_same.desc",
                                        "The same text this many times in the repeat window is refused."))
                                .inCategory(category))
                .value();
        spamSameSeconds = settings.register(SettingDefinition.server(
                                "controlcore", "chat-spam-same-seconds", SettingType.integer(1, 3600), 30)
                        .named(Text.key("controlcore.settings.chat_spam_same_seconds.name", "Repeat window seconds"))
                        .describedAs(Text.key(
                                "controlcore.settings.chat_spam_same_seconds.desc",
                                "The time window in which the same text is counted."))
                        .inCategory(category))
                .value();
    }

    /** Result of checking one line. */
    public record Check(boolean allowed, boolean filterBlock, String messageKey, int waitSeconds) {
        public static Check ok() {
            return new Check(true, false, null, 0);
        }

        public static Check filtered() {
            return new Check(false, true, "controlcore.chat.filtered", 0);
        }

        public static Check spam(int waitSeconds) {
            return new Check(false, false, "controlcore.chat.slow", waitSeconds);
        }
    }

    /** Result of the spam check plus whether a mute is now due (mute happens outside the lock). */
    private record SpamResult(Check check, boolean mute) {}

    /** Spam check first, then filter. One pass per line. Exemption, spam and filter failures all let
     * the line through and log without text. The mute is never called while holding the filter lock. */
    public Check check(PlayerId sender, String text) {
        Instant now = clock.now();
        boolean exempt;
        try {
            exempt = exempt(sender);
        } catch (RuntimeException e) {
            log.error("A chat exemption check failed", Failures.withoutText(e));
            return Check.ok();
        }
        if (exempt) {
            return Check.ok();
        }
        SpamResult spam;
        try {
            spam = spamCheck(sender, now, text);
        } catch (RuntimeException e) {
            log.error("A chat spam check failed", Failures.withoutText(e));
            return Check.ok();
        }
        if (spam.mute()) {
            try {
                muteSender(sender); // outside the filter lock
            } catch (RuntimeException e) {
                log.error("A chat mute failed", Failures.withoutText(e));
            }
        }
        if (!spam.check.allowed()) {
            return spam.check;
        }
        try {
            return filterCheck(text);
        } catch (RuntimeException e) {
            log.error("A chat filter check failed", Failures.withoutText(e));
            return Check.ok();
        }
    }

    private void muteSender(PlayerId sender) {
        Translator tr = texts.forPlayer(Optional.of(sender));
        actions.muteNoShorter(sender, Optional.of(MUTE_LENGTH), tr);
    }

    /** Filter only (no spam), used for private messages via MessagesApi.send. */
    public Check filterOnly(PlayerId sender, String text) {
        try {
            if (exempt(sender)) {
                return Check.ok();
            }
            return filterCheck(text);
        } catch (RuntimeException e) {
            log.error("A chat filter check failed", Failures.withoutText(e));
            return Check.ok();
        }
    }

    /** Registers this filter as a chat gate listener (EARLY): spam first, then filter. */
    public void listenTo(ChatGate chatGate) {
        chatGate.listen(this::allow);
    }

    /** Gate listener: cancels a refused line and tells the sender, without naming the word. */
    boolean allow(PlayerId sender, String name, String text) {
        Check check = check(sender, text);
        if (check.allowed()) {
            return true;
        }
        refuse(sender, check);
        return false;
    }

    private boolean exempt(PlayerId sender) {
        return rights.may(Optional.of(sender), PlayerRights.CHAT_FILTER_EXEMPT);
    }

    private synchronized SpamResult spamCheck(PlayerId sender, Instant now, String text) {
        int window = spamWindowSeconds.get();
        int maxLines = spamMaxLines.get();
        int maxSame = spamMaxSame.get();
        int sameWindow = spamSameSeconds.get();

        Deque<Line> deque = lines.computeIfAbsent(sender, k -> new ArrayDeque<>());
        Instant lineCutoff = now.minusSeconds(window);
        Instant sameCutoff = now.minusSeconds(sameWindow);
        Instant expired = lineCutoff.isBefore(sameCutoff) ? lineCutoff : sameCutoff;
        while (!deque.isEmpty() && !deque.peekFirst().at().isAfter(expired)) {
            deque.removeFirst();
        }
        List<Instant> recent = deque.stream()
                .map(Line::at)
                .filter(at -> at.isAfter(lineCutoff))
                .toList();
        List<Instant> same = deque.stream()
                .filter(line -> line.text().equals(text) && line.at().isAfter(sameCutoff))
                .map(Line::at)
                .toList();
        // Refused lines are not kept, so the wait told to the player is enough.
        Duration wait = Duration.ZERO;
        if (recent.size() >= maxLines) {
            wait = Duration.between(now, recent.get(recent.size() - maxLines).plusSeconds(window));
        }
        if (same.size() >= maxSame - 1) {
            Duration sameWait =
                    Duration.between(now, same.get(same.size() - (maxSame - 1)).plusSeconds(sameWindow));
            wait = sameWait.compareTo(wait) > 0 ? sameWait : wait;
        }
        if (!wait.isZero()) {
            int seconds = (int) wait.plusNanos(999_999_999).toSeconds();
            return new SpamResult(Check.spam(seconds), recordRefusal(sender, now));
        }
        deque.addLast(new Line(now, text));
        // shortcut: at most KEPT_LINES lines per player; raise it if the settings ever need more.
        while (deque.size() > KEPT_LINES) {
            deque.removeFirst();
        }
        return new SpamResult(Check.ok(), false);
    }

    private boolean recordRefusal(PlayerId sender, Instant now) {
        Deque<Instant> times = refusals.computeIfAbsent(sender, k -> new ArrayDeque<>());
        Instant cutoff = now.minusSeconds(REFUSAL_WINDOW.getSeconds());
        while (!times.isEmpty() && !times.peekFirst().isAfter(cutoff)) {
            times.removeFirst();
        }
        times.addLast(now);
        if (times.size() >= REFUSALS_TO_MUTE) {
            times.clear();
            return true;
        }
        return false;
    }

    private Check filterCheck(String text) {
        List<String> words = filterWords.get();
        boolean wholeWord = filterWholeWord.get();
        Compiled current = compiled;
        if (!matches(current, words, wholeWord)) {
            Compiled rebuilt;
            synchronized (compileLock) {
                current = compiled;
                if (!matches(current, words, wholeWord)) {
                    rebuilt = new Compiled(List.copyOf(words), wholeWord, compile(words, wholeWord));
                    compiled = rebuilt;
                } else {
                    rebuilt = current;
                }
            }
            current = rebuilt;
        }
        String normal = normalise(text);
        for (Pattern pattern : current.patterns) {
            if (pattern.matcher(normal).find()) {
                blocked.incrementAndGet();
                return Check.filtered();
            }
        }
        return Check.ok();
    }

    private static boolean matches(Compiled compiled, List<String> words, boolean wholeWord) {
        return compiled.wholeWord == wholeWord && compiled.words.equals(words);
    }

    /**
     * Compiles one regex per blocked entry. Entry text is literal (Pattern.quote): a run of n equal
     * letters needs n or more of that letter in the line, phrase words are separated by any run of
     * non-letter/non-digit characters, and whole-word mode adds letter/digit boundaries.
     */
    private static List<Pattern> compile(List<String> words, boolean wholeWord) {
        String start = wholeWord ? "(?<![\\p{L}\\p{N}])" : "";
        String end = wholeWord ? "(?![\\p{L}\\p{N}])" : "";
        List<Pattern> patterns = new ArrayList<>();
        for (String word : words) {
            String normal = normalise(word);
            StringBuilder regex = new StringBuilder();
            boolean firstToken = true;
            for (String token : normal.split("[^\\p{L}\\p{N}]+", -1)) {
                if (token.isEmpty()) {
                    continue;
                }
                if (!firstToken) {
                    regex.append("[^\\p{L}\\p{N}]+");
                }
                firstToken = false;
                int[] letters = token.codePoints().toArray();
                for (int i = 0; i < letters.length; ) {
                    int endRun = i + 1;
                    while (endRun < letters.length && letters[endRun] == letters[i]) {
                        endRun++;
                    }
                    int run = endRun - i;
                    regex.append(Pattern.quote(Character.toString(letters[i])));
                    regex.append(run > 1 ? "{" + run + ",}" : "+");
                    i = endRun;
                }
            }
            if (regex.isEmpty()) {
                // Blank entry, or no letters/digits after swaps: blocks nothing.
                continue;
            }
            patterns.add(Pattern.compile(start + regex + end));
        }
        return patterns;
    }

    /** Lower case, char swaps, accents removed. */
    private static String normalise(String text) {
        if (text == null) {
            return "";
        }
        String lower = text.toLowerCase(Locale.ROOT);
        String swapped = swaps(lower);
        return java.text.Normalizer.normalize(swapped, java.text.Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "");
    }

    private static String swaps(String text) {
        return text.replace('0', 'o')
                .replace('1', 'i')
                .replace('3', 'e')
                .replace('@', 'a')
                .replace('$', 's');
    }

    /** Tells the sender their line was refused and counts a filter block for Health. */
    public void refuse(PlayerId sender, Check check) {
        if (check.allowed()) {
            return;
        }
        try {
            Translator tr = texts.forPlayer(Optional.of(sender));
            String message = check.waitSeconds() > 0
                    ? tr.t(check.messageKey(), "seconds", String.valueOf(check.waitSeconds()))
                    : tr.t(check.messageKey());
            notices.message(sender, message);
        } catch (RuntimeException e) {
            log.error("Could not tell a player their chat was refused", Failures.withoutText(e));
        }
    }

    /** The number of lines blocked by the filter, in memory only, for Health. */
    public int blockedCount() {
        return blocked.get();
    }

    /** Clears the per-player spam memory when a player leaves. */
    public void left(PlayerId player) {
        lines.remove(player);
        refusals.remove(player);
    }

    /** Snapshot of the compiled blocked list; immutable once published to the volatile field. */
    private static final class Compiled {
        final List<String> words;
        final boolean wholeWord;
        final List<Pattern> patterns;

        Compiled(List<String> words, boolean wholeWord, List<Pattern> patterns) {
            this.words = words;
            this.wholeWord = wholeWord;
            this.patterns = patterns;
        }
    }

    private record Line(Instant at, String text) {}
}
