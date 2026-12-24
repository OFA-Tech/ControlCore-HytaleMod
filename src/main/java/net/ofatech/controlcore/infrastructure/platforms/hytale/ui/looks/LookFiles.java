package net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Writes the shared layouts into a look, two folders deeper than the paths inside them expect. */
final class LookFiles {

    private static final List<String> LAYOUTS = List.of(
            "AnnouncementRow.ui",
            "BackupRow.ui",
            "ControlPanel.ui",
            "HealthRow.ui",
            "HistoryRow.ui",
            "HubButton.ui",
            "HubButtons.ui",
            "HubCard.ui",
            "HubDropdown.ui",
            "HubEmpty.ui",
            "HubFact.ui",
            "HubField.ui",
            "HubGrid.ui",
            "HubHeading.ui",
            "HubPerson.ui",
            "HubProgress.ui",
            "HubSlider.ui",
            "HubText.ui",
            "HubToggle.ui",
            "KeyCapture.ui",
            "KeyProbe.ui",
            "MenuEntry.ui",
            "ModDepRow.ui",
            "ModRow.ui",
            "Overlay.ui",
            "OverlayToast.ui",
            "OverlayWarning.ui",
            "PermissionRow.ui",
            "PlayerDetailHeading.ui",
            "PlayerDetailLine.ui",
            "PlayerFact.ui",
            "PlayerProfile.ui",
            "PlayerRow.ui",
            "ProfileRow.ui",
            "RuleActionRow.ui",
            "RuleRow.ui",
            "SettingCategory.ui",
            "SettingChoiceRow.ui",
            "SettingColorRow.ui",
            "SettingDecimalRow.ui",
            "SettingInfoRow.ui",
            "SettingIntegerRow.ui",
            "SettingKeyRow.ui",
            "SettingListItem.ui",
            "SettingListRow.ui",
            "SettingTextColorRow.ui",
            "SettingTextRow.ui",
            "SettingToggleRow.ui",
            "SnapshotRow.ui");
    private static final Pattern OUTSIDE_THE_LOOK = Pattern.compile("\"(?!Kit\\.ui\")([^\"\\n]+\\.(?:ui|png))\"");

    private LookFiles() {}

    static Map<String, byte[]> load(Look look) {
        Map<String, String> layouts = new HashMap<>();
        for (String name : LAYOUTS) {
            layouts.put(name, read("/looks/layouts/" + name));
        }
        return of(look.folder(), read("/looks/" + look.folder() + "/Kit.ui"), layouts, Map.of());
    }

    static Map<String, byte[]> of(String folder, String kit, Map<String, String> layouts, Map<String, byte[]> sprites) {
        Look look = new Look(folder);
        Map<String, byte[]> files = new HashMap<>();
        files.put(look.kit(), kit.getBytes(StandardCharsets.UTF_8));
        layouts.forEach((name, layout) -> files.put(
                look.layout(name),
                OUTSIDE_THE_LOOK.matcher(layout).replaceAll("\"../../$1\"").getBytes(StandardCharsets.UTF_8)));
        sprites.forEach((name, sprite) -> files.put(look.layout(name), sprite));
        return files;
    }

    private static String read(String resource) {
        try (InputStream in = LookFiles.class.getResourceAsStream(resource)) {
            if (in == null) {
                throw new IllegalStateException("Missing from the ControlCore jar: " + resource);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read " + resource, e);
        }
    }
}
