package net.ofatech.controlcore.application.players;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.bans.BansService;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.config.SettingStore;

public final class WarningSteps {
    private static final Pattern RULE =
            Pattern.compile("([1-9][0-9]{0,8})\\s+(mute|kick|ban)(?:\\s+([1-9][0-9]{0,3}[mhdw]))?");
    private final Setting<List<String>> setting;
    private final SettingStore store;

    public WarningSteps(SettingsRegistry settings, SettingStore store) {
        this.store = store;
        setting = settings.register(SettingDefinition.server(
                                "controlcore",
                                "warning-steps",
                                SettingType.textList(100, 40),
                                List.of("3 mute 10m", "5 kick", "7 ban 1d"))
                        .named(Text.key("controlcore.settings.warning_steps.name", "Warning steps"))
                        .describedAs(Text.key(
                                "controlcore.settings.warning_steps.desc",
                                "Separate rules with commas: 3 mute 10m, 5 kick, 7 ban 1d. Empty disables steps. "
                                        + "If a line is invalid or a count repeats, no steps run."))
                        .inCategory(Text.key("controlcore.settings.category.bans", "Bans")))
                .value();
    }

    record Step(String action, String length, Optional<Duration> duration) {
        String label() {
            return length.isEmpty() ? action : action + " " + length;
        }
    }

    Optional<Step> at(int count) {
        var definition = setting.definition();
        Optional<String> stored = store.get(definition.id());
        // The usual settings fallback would silently enable default punishments for a malformed saved list.
        List<String> lines = stored.isEmpty()
                ? setting.get()
                : definition.type().parse(stored.get()).fold(list -> list, error -> List.of());
        return Optional.ofNullable(parse(lines).get(count));
    }

    private static Map<Integer, Step> parse(List<String> lines) {
        Map<Integer, Step> result = new LinkedHashMap<>();
        for (String line : lines) {
            Matcher match = RULE.matcher(line.strip());
            if (!match.matches()) {
                return Map.of();
            }
            int count = Integer.parseInt(match.group(1));
            String action = match.group(2);
            String length = match.group(3);
            if (action.equals("kick") != (length == null) || result.containsKey(count)) {
                return Map.of();
            }
            Optional<Duration> duration = length == null
                    ? Optional.empty()
                    : BansService.duration(length).value();
            result.put(count, new Step(action, length == null ? "" : length, duration));
        }
        return result;
    }
}
