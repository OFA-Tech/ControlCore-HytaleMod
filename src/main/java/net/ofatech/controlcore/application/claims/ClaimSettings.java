package net.ofatech.controlcore.application.claims;

import java.util.List;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;

public final class ClaimSettings {

    private static final Text CATEGORY = Text.key("controlcore.settings.category.land", "Land");

    private final Setting<Boolean> playerClaims;
    private final Setting<Integer> chunks;
    private final Setting<Integer> claims;
    private final Setting<List<String>> closedWorlds;
    private final Setting<Integer> trusted;

    public ClaimSettings(SettingsRegistry settings) {
        this.playerClaims = settings.register(
                        SettingDefinition.server("controlcore", "player-claims", SettingType.bool(), true)
                                .named(Text.key("controlcore.settings.player_claims.name", "Player claims"))
                                .describedAs(
                                        Text.key(
                                                "controlcore.settings.player_claims.desc",
                                                "Players can claim land. Turn it off if you use another claims mod. While this is off, nobody has a claim of their own. Machines of players who are away then change no blocks, unless you set 'Machines of players who are away may change blocks' to everywhere. With everywhere, your other claims mod may not be able to stop them."))
                                .inCategory(CATEGORY))
                .value();
        this.chunks = settings.register(
                        SettingDefinition.server("controlcore", "claim-chunks", SettingType.integer(0, 10_000), 16)
                                .named(Text.key("controlcore.settings.claim_chunks.name", "Land per player"))
                                .describedAs(
                                        Text.key(
                                                "controlcore.settings.claim_chunks.desc",
                                                "How many chunks (32 x 32 blocks) a player may claim in total. A lower number takes no land away."))
                                .inCategory(CATEGORY))
                .value();
        this.claims = settings.register(SettingDefinition.server(
                                "controlcore", "claim-count", SettingType.integer(0, 1_000), 8)
                        .named(Text.key("controlcore.settings.claim_count.name", "Claims per player"))
                        .describedAs(Text.key(
                                "controlcore.settings.claim_count.desc", "How many separate claims a player may have."))
                        .inCategory(CATEGORY))
                .value();
        this.trusted = settings.register(
                        SettingDefinition.server("controlcore", "claim-trusted", SettingType.integer(0, 1_000), 50)
                                .named(Text.key("controlcore.settings.claim_trusted.name", "Trusted players per claim"))
                                .describedAs(Text.key(
                                        "controlcore.settings.claim_trusted.desc",
                                        "How many players one claim can trust. A lower number takes no trust away."))
                                .inCategory(CATEGORY))
                .value();
        this.closedWorlds = settings.register(SettingDefinition.server(
                                "controlcore", "claim-closed-worlds", SettingType.textList(200, 128), List.<String>of())
                        .named(Text.key(
                                "controlcore.settings.claim_closed_worlds.name", "Worlds without player claims"))
                        .describedAs(Text.key(
                                "controlcore.settings.claim_closed_worlds.desc",
                                "Names of worlds where players can't claim land. Claims that are already there stay."))
                        .inCategory(CATEGORY))
                .value();
    }

    boolean playerClaims() {
        return playerClaims.get();
    }

    int chunks() {
        return chunks.get();
    }

    int claims() {
        return claims.get();
    }

    int trusted() {
        return trusted.get();
    }

    boolean closed(String world) {
        return closedWorlds.get().stream().anyMatch(world::equalsIgnoreCase);
    }
}
