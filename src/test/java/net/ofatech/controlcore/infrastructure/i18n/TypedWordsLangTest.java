package net.ofatech.controlcore.infrastructure.i18n;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.claim.Trust;
import net.ofatech.controlcore.domain.model.keys.GameActionMode;
import net.ofatech.controlcore.domain.model.snapshot.Snapshot;
import org.junit.jupiter.api.Test;

/** A word a player has to type stays in English in every language. */
class TypedWordsLangTest {

    private static final List<String> MODES =
            Arrays.stream(GameActionMode.values()).map(GameActionMode::id).toList();
    private static final List<String> TRUST = Arrays.stream(Trust.values())
            .map(level -> level.name().toLowerCase(Locale.ROOT))
            .toList();
    private static final List<String> CONFIRM = List.of("confirm");
    // The error does not name "worlds", so it is not asked of a translation.
    private static final List<String> PARTS = Stream.concat(
                    Stream.of("all"),
                    Arrays.stream(Snapshot.Part.values())
                            .filter(part -> part != Snapshot.Part.WORLDS)
                            .map(Snapshot.Part::id))
            .toList();

    private static final List<String> LEVELS = List.of("success:", "warning:", "error:");
    // What the code reads before a colon: permission targets, search fields, HUD rules, snapshot parts, key binds.
    private static final List<String> PREFIXES = List.of(
            "category",
            "mod",
            "settings",
            "setting",
            "world",
            "mode",
            "custom",
            "item",
            "cat",
            "key",
            "desc",
            "default",
            "is");
    // A prefix is followed by its value or listed bare before a comma; "Error: {message}" in prose has a space.
    private static final Pattern PREFIX =
            Pattern.compile("(?<![\\p{L}\\p{N}_/.-])(?:" + String.join("|", PREFIXES) + "):(?=[<{a-z,])");

    // The commands compare most words as plain strings, so which text lists which word is written here. A new text
    // that tells the player what to type needs a row.
    private static final Map<String, List<String>> LISTED = Map.ofEntries(
            Map.entry("panel.search_hint", List.of("is:changed")),
            Map.entry(
                    "settings.hud_context_rules.desc", List.of("hide", "show", "compass", "chat", "combat", "hotbar")),
            Map.entry("automation.hint.action.toast-player", LEVELS),
            Map.entry("automation.hint.action.toast-all", LEVELS),
            Map.entry("automation.hint.action.warning-all", List.of("warning:", "error:")),
            Map.entry("automation.hint.action.clear-warning", List.of("all")),
            Map.entry("commands.cc-bind.arg.keys", List.of("none")),
            Map.entry("commands.cc-bind-server.arg.keys", List.of("none")),
            Map.entry("commands.cc-perm.arg.node", List.of("everyone", "default")),
            Map.entry("commands.cc-perm.arg.side", List.of("view", "edit", "both")),
            Map.entry("errors.settings.invalid_permission", List.of("everyone", "default")),
            Map.entry("errors.settings.invalid_permission_side", List.of("view", "edit", "both")),
            Map.entry("errors.snapshots.unknown_part", PARTS),
            Map.entry("errors.bans.length", List.of("permanent")),
            Map.entry("errors.history.invalid_age", List.of("all")),
            Map.entry("errors.keys.unknown_game_action_mode", MODES),
            Map.entry("commands.cc-key-game-action.desc", MODES),
            Map.entry("commands.cc-claim-trust.arg.level", TRUST),
            Map.entry("commands.cc-claim-admin.arg.on", List.of("true", "false")),
            Map.entry("errors.backup.confirm", CONFIRM),
            Map.entry("errors.saves.confirm", CONFIRM),
            Map.entry("commands.cc-unclaim.arg.confirm", CONFIRM),
            Map.entry("commands.cc-claim-delete.arg.confirm", CONFIRM),
            Map.entry("commands.cc-claim-give.arg.confirm", CONFIRM),
            Map.entry("commands.cc-claims-accept.arg.confirm", CONFIRM));

    // A command or flag quoted inside any text, with the word typed after it.
    private static final Pattern QUOTED =
            Pattern.compile("/cc-[a-z-]+(?: (?:everyone|confirm|all|on|off|show|hide)\\b)?|--[a-z-]+(?:=[a-z]+)?");

    private final BundledTranslations bundled = new BundledTranslations();

    @Test
    void everyLanguageKeepsTheWordsItsTextsTellThePlayerToType() {
        Map<String, String> english = bundled.messages(Texts.ENGLISH);
        List<String> lost = new ArrayList<>();
        for (String language : Texts.LANGUAGES) {
            Map<String, String> messages = bundled.messages(language);
            LISTED.forEach((key, words) -> {
                for (String word : words) {
                    Pattern alone = Pattern.compile("(?<![\\p{L}\\p{N}_-])" + word + "(?![\\p{L}\\p{N}_-])");
                    if (!alone.matcher(messages.getOrDefault("controlcore." + key, ""))
                            .find()) {
                        lost.add(language + " " + key + ": " + word);
                    }
                }
            });
            english.forEach((key, text) -> Stream.of(QUOTED, PREFIX)
                    .flatMap(pattern -> pattern.matcher(text).results())
                    .forEach(typed -> {
                        if (!messages.getOrDefault(key, "").contains(typed.group())) {
                            lost.add(language + " " + key + ": " + typed.group());
                        }
                    }));
        }
        assertThat(lost).isEmpty();
    }

    @Test
    void theListedWordsAreStillOnesTheCodeReads() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            String code = files.filter(file -> file.toString().endsWith(".java"))
                    .map(file -> {
                        try {
                            return Files.readString(file);
                        } catch (IOException e) {
                            throw new UncheckedIOException(e);
                        }
                    })
                    .collect(Collectors.joining());
            assertThat(LISTED.values().stream()
                            .filter(words -> words != MODES && words != TRUST && words != PARTS && words != LEVELS)
                            .flatMap(List::stream)
                            // HUD part ids come from the enum; prefixed words are checked below.
                            .filter(word -> !word.contains(":")
                                    && !List.of("compass", "chat", "hotbar").contains(word))
                            .distinct())
                    .allSatisfy(word -> assertThat(code).contains('"' + word + '"'));
            assertThat(PREFIXES)
                    .allSatisfy(prefix -> assertThat(code).containsAnyOf('"' + prefix + ":", '"' + prefix + '"'));
        }
    }
}
