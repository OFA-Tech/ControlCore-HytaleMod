package net.ofatech.controlcore.infrastructure.persistence;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.ofatech.controlcore.domain.model.ServerSettings;
import net.ofatech.controlcore.domain.model.serverconfig.ConfigEntry;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.ports.game.ServerConfiguration;
import net.ofatech.controlcore.domain.result.Result;

public final class DeathRuleConfiguration implements ServerConfiguration {

    private final ServerConfiguration game;
    private final DeathRuleRows rows;

    public DeathRuleConfiguration(ServerConfiguration game, DeathRuleRows rows) {
        this.game = game;
        this.rows = rows;
    }

    @Override
    public ServerSettings read() {
        return game.read();
    }

    @Override
    public List<ConfigEntry> entries() {
        List<ConfigEntry> entries = new ArrayList<>(game.entries());
        entries.addAll(rows.entries(DeathRuleConfiguration::id));
        return entries;
    }

    @Override
    public Result<ConfigEntry> write(String path, String value) {
        return DeathRuleRows.owns(path) ? rows.write(DeathRuleConfiguration::id, path, value) : game.write(path, value);
    }

    private static SettingId id(String path) {
        return new SettingId("server", path.toLowerCase(Locale.ROOT));
    }
}
