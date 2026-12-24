package net.ofatech.controlcore.application.blocks;

import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;

public final class BlockSettings {

    static final String OWN_CLAIMS = "own-claims";
    static final String EVERYWHERE = "everywhere";
    static final String NOWHERE = "nowhere";

    private static final Text CATEGORY = Text.key("controlcore.settings.category.land", "Land");

    private final Setting<Boolean> machines;
    private final Setting<String> absent;
    private final Setting<Boolean> nature;
    private final Setting<Boolean> natureInClaims;
    private final Setting<Integer> perTick;
    private final Setting<Integer> perOwner;

    public BlockSettings(SettingsRegistry settings) {
        this.machines = settings.register(SettingDefinition.server(
                                "controlcore", "machines-change-blocks", SettingType.bool(), true)
                        .named(Text.key(
                                "controlcore.settings.machines_change_blocks.name", "Machines may change blocks"))
                        .describedAs(
                                Text.key(
                                        "controlcore.settings.machines_change_blocks.desc",
                                        "Machines of mods that ask ControlCore may break and place blocks. Claims still count."))
                        .inCategory(CATEGORY))
                .value();
        this.absent = settings.register(SettingDefinition.server(
                                "controlcore",
                                "machines-of-absent-players",
                                SettingType.choice(OWN_CLAIMS, EVERYWHERE, NOWHERE),
                                OWN_CLAIMS)
                        .named(Text.key(
                                "controlcore.settings.machines_of_absent_players.name",
                                "Machines of players who are away may change blocks"))
                        .describedAs(
                                Text.key(
                                        "controlcore.settings.machines_of_absent_players.desc",
                                        "Away means offline or in another world. With everywhere, claims still count, but another protection mod may not be able to stop these machines."))
                        .inCategory(CATEGORY)
                        .optionsKey("controlcore.claims.absent"))
                .value();
        this.nature = settings.register(SettingDefinition.server(
                                "controlcore", "nature-changes-blocks", SettingType.bool(), true)
                        .named(Text.key("controlcore.settings.nature_changes_blocks.name", "Weather may change blocks"))
                        .describedAs(Text.key(
                                "controlcore.settings.nature_changes_blocks.desc",
                                "Storms, meteors and the like, from mods that ask ControlCore."))
                        .inCategory(CATEGORY))
                .value();
        this.natureInClaims = settings.register(SettingDefinition.server(
                                "controlcore", "nature-in-claims", SettingType.bool(), false)
                        .named(Text.key(
                                "controlcore.settings.nature_in_claims.name", "Weather may change blocks in claims"))
                        .describedAs(Text.key(
                                "controlcore.settings.nature_in_claims.desc",
                                "Off: storms and meteors leave claimed land as it is."))
                        .inCategory(CATEGORY))
                .value();
        this.perTick = settings.register(SettingDefinition.server(
                                "controlcore", "block-changes-per-tick", SettingType.integer(1, 10_000), 64)
                        .named(Text.key(
                                "controlcore.settings.block_changes_per_tick.name", "Block changes per tick and world"))
                        .describedAs(
                                Text.key(
                                        "controlcore.settings.block_changes_per_tick.desc",
                                        "How often mods may ask to change a block in one tick. Machines wait when it is reached. A higher number can slow the server down."))
                        .inCategory(CATEGORY))
                .value();
        this.perOwner = settings.register(SettingDefinition.server(
                                "controlcore", "block-changes-per-owner", SettingType.integer(1, 10_000), 16)
                        .named(Text.key(
                                "controlcore.settings.block_changes_per_owner.name",
                                "Block changes per tick and player"))
                        .describedAs(
                                Text.key(
                                        "controlcore.settings.block_changes_per_owner.desc",
                                        "The share of one player's machines and powers. The weather of each mod counts like one player."))
                        .inCategory(CATEGORY))
                .value();
    }

    boolean machines() {
        return machines.get();
    }

    String absent() {
        return absent.get();
    }

    boolean nature() {
        return nature.get();
    }

    boolean natureInClaims() {
        return natureInClaims.get();
    }

    int perTick() {
        return perTick.get();
    }

    int perOwner() {
        return perOwner.get();
    }
}
