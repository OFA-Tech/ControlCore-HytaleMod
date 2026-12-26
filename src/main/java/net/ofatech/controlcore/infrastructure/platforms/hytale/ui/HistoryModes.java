package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.ui.Value;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import java.util.Optional;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;

/** The switch on the History tab between the change list, the snapshots and the profiles. */
final class HistoryModes {

    private static final String CHANGES = "HistoryModeChanges";
    private static final String SNAPSHOTS = "HistoryModeSnapshots";
    private static final String PROFILES = "HistoryModeProfiles";

    private enum Mode {
        CHANGES,
        SNAPSHOTS,
        PROFILES
    }

    private final Look look;
    private final Optional<HistoryTab> history;
    private final Optional<SnapshotsTab> snapshots;
    private final Optional<ProfilesTab> profiles;
    private Mode mode;

    HistoryModes(
            Look look, Optional<HistoryTab> history, Optional<SnapshotsTab> snapshots, Optional<ProfilesTab> profiles) {
        this.look = look;
        this.history = history;
        this.snapshots = snapshots;
        this.profiles = profiles;
        this.mode = history.isPresent() ? Mode.CHANGES : Mode.SNAPSHOTS;
    }

    void bind(UIEventBuilder events) {
        events.addEventBinding(
                CustomUIEventBindingType.Activating, "#HistoryModeProfiles", EventData.of(PanelAction.KEY, PROFILES));
        events.addEventBinding(
                CustomUIEventBindingType.Activating, "#HistoryModeChanges", EventData.of(PanelAction.KEY, CHANGES));
        events.addEventBinding(
                CustomUIEventBindingType.Activating, "#HistoryModeSnapshots", EventData.of(PanelAction.KEY, SNAPSHOTS));
    }

    static boolean isSwitch(String name) {
        return CHANGES.equals(name) || SNAPSHOTS.equals(name) || PROFILES.equals(name);
    }

    /** Picks the mode of a pressed switch, keeping the one that is shown when its tab is not there. */
    void choose(String name) {
        if (PROFILES.equals(name) && profiles.isPresent()) {
            mode = Mode.PROFILES;
        } else if (SNAPSHOTS.equals(name) && snapshots.isPresent()) {
            mode = Mode.SNAPSHOTS;
        } else if (history.isPresent()) {
            mode = Mode.CHANGES;
        }
    }

    void showChanges() {
        mode = Mode.CHANGES;
    }

    void show(UICommandBuilder commands) {
        int modes = (history.isPresent() ? 1 : 0) + (snapshots.isPresent() ? 1 : 0) + (profiles.isPresent() ? 1 : 0);
        boolean several = modes > 1;
        commands.set("#HistoryModeButtons.Visible", several);
        commands.set("#HistoryModeChanges.Visible", history.isPresent());
        commands.set("#HistoryModeSnapshots.Visible", snapshots.isPresent());
        commands.set("#HistoryModeProfiles.Visible", profiles.isPresent());
        commands.set("#HistoryChanges.Visible", mode == Mode.CHANGES);
        commands.set("#SnapshotsPanel.Visible", mode == Mode.SNAPSHOTS);
        commands.set("#ProfilesPanel.Visible", mode == Mode.PROFILES);
        commands.set("#HistoryModeChanges.Style", segment(mode == Mode.CHANGES));
        commands.set("#HistoryModeSnapshots.Style", segment(mode == Mode.SNAPSHOTS));
        commands.set("#HistoryModeProfiles.Style", segment(mode == Mode.PROFILES));
        commands.setObject("#HistoryList.Anchor", ControlPanelPage.height(several ? 538 : 580));
    }

    private Value<String> segment(boolean on) {
        return Value.ref(look.kit(), on ? "SegmentOnStyle" : "SegmentStyle");
    }
}
