package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.ofatech.controlcore.domain.model.snapshot.Snapshot;
import net.ofatech.controlcore.domain.model.snapshot.SnapshotsView;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.TestTexts;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;
import org.junit.jupiter.api.Test;

class SnapshotsTabTest {

    private final List<Set<String>> saved = new ArrayList<>();

    private final SnapshotsView view = (SnapshotsView) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {SnapshotsView.class}, (proxy, method, args) -> {
                if (method.getName().equals("save")) {
                    @SuppressWarnings("unchecked")
                    Set<String> mods = (Set<String>) args[2];
                    saved.add(mods);
                    return Result.success("");
                }
                if (method.getName().equals("admin")) {
                    return true;
                }
                return List.of();
            });

    private final SnapshotsTab tab = new SnapshotsTab(Look.SLATE, view, TestTexts.english(), new SnapshotsTab.Host() {
        @Override
        public void rebuild() {}

        @Override
        public void send(UICommandBuilder update) {}

        @Override
        public void showRestartNotice(UICommandBuilder update) {}

        @Override
        public void resize(String element, int height, UICommandBuilder update) {}
    });

    @Test
    void theModsFieldSplitsOnSlashesCommasAndSpaces() {
        save("a/b, c d");
        save("");

        assertThat(saved).containsExactly(Set.of("a", "b", "c", "d"), Set.of());
        assertThat(Snapshot.Part.SETTINGS).isNotNull();
    }

    private void save(String mods) {
        PanelAction action = new PanelAction();
        action.name = "SnapshotSave";
        action.value = "snap";
        action.filter = mods;
        assertThat(tab.handle(action)).isTrue();
    }
}
