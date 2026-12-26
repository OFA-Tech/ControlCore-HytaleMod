package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import java.util.ArrayList;
import java.util.List;
import net.ofatech.controlcore.domain.model.text.Translator;

/** The "?" of the control panel: one press shows what the tab is for, the next press hides it. */
final class PanelHelp {

    static final String TOGGLE = "Help";

    private final Translator tr;
    private final boolean snapshots;
    private final boolean profiles;
    private final boolean backups;
    private boolean open;

    PanelHelp(Translator tr, boolean snapshots, boolean profiles, boolean backups) {
        this.tr = tr;
        this.snapshots = snapshots;
        this.profiles = profiles;
        this.backups = backups;
    }

    void bind(UIEventBuilder events) {
        events.addEventBinding(
                CustomUIEventBindingType.Activating, "#HelpButton", EventData.of(PanelAction.KEY, TOGGLE));
    }

    boolean handle(String name) {
        if (!TOGGLE.equals(name)) {
            return false;
        }
        open = !open;
        return true;
    }

    void show(UICommandBuilder commands, PanelTab tab) {
        commands.set("#Help.Visible", open);
        if (open) {
            commands.set("#HelpText.Text", text(tab));
        }
    }

    String text(PanelTab tab) {
        List<String> lines = new ArrayList<>();
        for (String key : keys(tab, snapshots, profiles, backups)) {
            lines.add(tr.t(key));
        }
        return String.join("\n", lines);
    }

    /** The intro lines the tabs already have, and a line of their own for the pages of the hub. */
    static List<String> keys(PanelTab tab, boolean snapshots, boolean profiles, boolean backups) {
        List<String> keys = new ArrayList<>();
        switch (tab) {
            case HOME -> keys.add("controlcore.ui.help.home");
            case SERVER -> {
                keys.add("controlcore.ui.server.intro");
                keys.add("controlcore.ui.server.worldsIntro");
                if (backups) {
                    keys.add("controlcore.ui.backups.intro");
                }
            }
            case PLAYERS -> keys.add("controlcore.ui.players.intro");
            case SETTINGS -> keys.add("controlcore.ui.settings.intro");
            case PLAYER -> keys.add("controlcore.ui.prefs.intro");
            case KEYMAP -> {
                keys.add("controlcore.ui.keymaps.mineIntro");
                keys.add("controlcore.ui.keymaps.serverIntro");
            }
            case MODS -> keys.add("controlcore.ui.mods.intro");
            case PERMISSIONS -> keys.add("controlcore.ui.permissions.intro");
            case HISTORY -> {
                keys.add("controlcore.ui.history.intro");
                if (snapshots) {
                    keys.add("controlcore.ui.snapshots.intro");
                }
                if (profiles) {
                    keys.add("controlcore.ui.profiles.intro");
                }
            }
            case HEALTH -> keys.add("controlcore.ui.health.intro");
            case AUTOMATION -> {
                keys.add("controlcore.ui.automation.intro");
                keys.add("controlcore.ui.announce.intro");
            }
            case MOD_HUB -> keys.add("controlcore.ui.help.mod_hub");
            case LAND -> keys.add("controlcore.ui.help.land");
            case PEOPLE -> keys.add("controlcore.ui.help.people");
            case WORLD -> keys.add("controlcore.ui.help.world");
            case GUIDE -> keys.add("controlcore.ui.help.guide");
        }
        return keys;
    }
}
