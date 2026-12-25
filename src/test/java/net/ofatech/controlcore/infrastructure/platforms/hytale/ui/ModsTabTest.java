package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.mods.ModInfo;
import net.ofatech.controlcore.domain.model.mods.ModsView;
import net.ofatech.controlcore.domain.ports.mods.ModCatalog;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.TestTexts;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;
import org.junit.jupiter.api.Test;

class ModsTabTest {

    private static ModsView.Entry entry(String id, ModInfo.State state, boolean core) {
        String[] parts = id.split(":", 2);
        ModInfo mod = new ModInfo(
                id,
                parts[1],
                parts[0],
                "1.0.0",
                "",
                List.of(),
                "",
                ModInfo.Kind.PLUGIN,
                state,
                core,
                state == ModInfo.State.ENABLED,
                Optional.empty(),
                List.of(),
                "",
                true);
        return new ModsView.Entry(mod, Optional.empty(), false, false, false, false, List.of());
    }

    private static ModsView view(boolean admin, ModsView.Entry... entries) {
        return new ModsView() {
            @Override
            public List<Entry> list() {
                return List.of(entries);
            }

            @Override
            public boolean canManage() {
                return admin;
            }

            @Override
            public Result<Entry> setEnabled(String modId, boolean enabled) {
                throw new UnsupportedOperationException();
            }

            @Override
            public Result<List<Entry>> plan(String modId, boolean enabled) {
                throw new UnsupportedOperationException();
            }

            @Override
            public List<Entry> alsoChanged(String modId, boolean enabled) {
                return List.of();
            }

            @Override
            public List<ModCatalog.ConfigFile> configFiles(String modId) {
                return List.of();
            }
        };
    }

    private static ModsTab tab(ModsView view) {
        return new ModsTab(Look.SLATE, view, TestTexts.english(), new ModsTab.Host() {
            @Override
            public void rebuild() {}

            @Override
            public void send(UICommandBuilder update) {}

            @Override
            public void showSettingsOf(ModsView.Entry entry, boolean keys) {}

            @Override
            public void showRestartNotice(UICommandBuilder update) {}
        });
    }

    private static List<String> configButton(ModsTab tab) {
        UICommandBuilder commands = new UICommandBuilder();
        tab.build(commands, new UIEventBuilder(), true, true, true);
        return Arrays.stream(commands.getCommands())
                .filter(command -> command.selector.matches("#ModsList\\[\\d] #Config\\.Visible"))
                .map(command -> command.selector.charAt(10) + "=" + command.data.contains("true"))
                .toList();
    }

    @Test
    void anAdminGetsTheConfigFilesButtonOnEveryModTheCommandAccepts() {
        ModsTab tab = tab(view(
                true,
                entry("a:Running", ModInfo.State.ENABLED, false),
                entry("b:Stopped", ModInfo.State.DISABLED, false),
                entry("c:Failed", ModInfo.State.FAILED, false),
                entry("d:Core", ModInfo.State.ENABLED, true)));

        assertThat(configButton(tab)).containsExactly("0=true", "1=true", "2=true", "3=true");
    }

    @Test
    void aPlayerWhoIsNotAnAdminGetsNoConfigFilesButton() {
        ModsTab tab = tab(view(false, entry("a:Running", ModInfo.State.ENABLED, false)));

        assertThat(configButton(tab)).containsExactly("0=false");
    }
}
