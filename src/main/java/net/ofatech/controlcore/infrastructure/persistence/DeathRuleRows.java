package net.ofatech.controlcore.infrastructure.persistence;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.players.DeathRule;
import net.ofatech.controlcore.domain.model.serverconfig.ConfigEntry;
import net.ofatech.controlcore.domain.model.serverconfig.ConfigValueKind;
import net.ofatech.controlcore.domain.model.settings.SettingAccess;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.config.SettingStore;
import net.ofatech.controlcore.domain.ports.game.Worlds;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class DeathRuleRows {

    private static final String SECTION = "On death";
    private static final List<String> CHOICES =
            Arrays.stream(DeathRule.Choice.values()).map(DeathRule.Choice::id).toList();
    private static final List<ConfigEntry> DEFAULTS = List.of(
            row(
                    Worlds.DEATH_RULE,
                    "When a player dies",
                    "A player's own rule comes first, then the world's, then the server's. Default leaves it to the next"
                            + " one.",
                    ConfigValueKind.CHOICE,
                    CHOICES,
                    0,
                    DeathRule.Choice.DEFAULT.id()),
            row(
                    Worlds.DEATH_ITEMS_LOST,
                    "Items lost (%)",
                    "Share of each stack that can drop. Above 0, every such stack loses at least 1.",
                    ConfigValueKind.INTEGER,
                    List.of(),
                    100,
                    String.valueOf(DeathRule.CUSTOM_START.items())),
            row(
                    Worlds.DEATH_GEAR_WEAR,
                    "Gear wear (%)",
                    "Durability that gear loses on death.",
                    ConfigValueKind.INTEGER,
                    List.of(),
                    100,
                    String.valueOf(DeathRule.CUSTOM_START.wear())));

    private final SettingStore store;
    private final Log log;
    private final Set<SettingId> warned = ConcurrentHashMap.newKeySet();

    public DeathRuleRows(SettingStore store, Log log) {
        this.store = store;
        this.log = log;
    }

    public static boolean owns(String path) {
        return DEFAULTS.stream().anyMatch(row -> row.path().equals(path));
    }

    public List<ConfigEntry> entries(Function<String, SettingId> ids) {
        return DEFAULTS.stream()
                .map(row -> withValue(row, saved(row, ids.apply(row.path()))))
                .toList();
    }

    public Result<ConfigEntry> write(Function<String, SettingId> ids, String path, String value) {
        ConfigEntry row = DEFAULTS.stream()
                .filter(candidate -> candidate.path().equals(path))
                .findFirst()
                .orElseThrow();
        Optional<String> valid = valid(row, value);
        if (valid.isEmpty()) {
            return Result.failure(Error.validation(
                    "ServerConfig.InvalidValue",
                    Text.key("controlcore.errors.serverconfig.invalid_value", "\"{text}\" is not a valid {path}.")
                            .with("text", value == null ? "" : value, "path", path)));
        }
        SettingId id = ids.apply(path);
        if (valid.equals(row.defaultValue())) {
            store.remove(id);
        } else {
            store.put(id, valid.get());
        }
        store.flush();
        return Result.success(withValue(row, valid.get()));
    }

    private String saved(ConfigEntry row, SettingId id) {
        Optional<String> stored = store.get(id);
        Optional<String> valid = stored.flatMap(text -> valid(row, text));
        if (stored.isPresent() && valid.isEmpty() && warned.add(id)) {
            log.warn("Ignored the saved value of " + id + ": it does not fit that rule; using the default");
        }
        return valid.orElse(row.value());
    }

    private static Optional<String> valid(ConfigEntry row, String value) {
        String text = value == null ? "" : value.strip();
        if (row.kind() == ConfigValueKind.CHOICE) {
            return row.options().contains(text) ? Optional.of(text) : Optional.empty();
        }
        try {
            int number = Integer.parseInt(text);
            return number >= row.min() && number <= row.max()
                    ? Optional.of(Integer.toString(number))
                    : Optional.empty();
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static ConfigEntry row(
            String path,
            String name,
            String description,
            ConfigValueKind kind,
            List<String> options,
            int max,
            String value) {
        return new ConfigEntry(
                path,
                SECTION,
                name,
                description,
                kind,
                options,
                0,
                max,
                value,
                Optional.of(value),
                SettingAccess.EDITABLE);
    }

    private static ConfigEntry withValue(ConfigEntry row, String value) {
        return new ConfigEntry(
                row.path(),
                row.section(),
                row.name(),
                row.description(),
                row.kind(),
                row.options(),
                row.min(),
                row.max(),
                value,
                row.defaultValue(),
                row.access());
    }
}
