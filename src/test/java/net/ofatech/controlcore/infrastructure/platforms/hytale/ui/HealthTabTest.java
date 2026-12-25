package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import java.util.ArrayList;
import java.util.List;
import net.ofatech.controlcore.domain.model.diagnostics.DiagnosticsView;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.TestTexts;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;
import org.junit.jupiter.api.Test;

class HealthTabTest {

    private final List<String> deleted = new ArrayList<>();
    private final List<String> acted = new ArrayList<>();
    private int rebuilds;

    private final HealthTab tab = new HealthTab(
            Look.SLATE,
            new DiagnosticsView() {
                @Override
                public Result<String> act(String action) {
                    acted.add(action);
                    return Result.success(action);
                }

                @Override
                public List<Section> sections() {
                    return List.of();
                }

                @Override
                public Result<String> writeReport() {
                    return Result.success("");
                }

                @Override
                public Result<String> deleteCopy(String id) {
                    deleted.add(id);
                    return Result.success("");
                }
            },
            TestTexts.english(),
            new HealthTab.Host() {
                @Override
                public void rebuild() {
                    rebuilds++;
                }

                @Override
                public void send(UICommandBuilder update) {}
            });

    @Test
    void aCopyIsDeletedOnlyOnTheSecondPressOfTheSameButton() {
        press("a");
        press("b");
        press("a");
        assertThat(deleted).isEmpty();

        press("a");
        assertThat(deleted).containsExactly("a");
        assertThat(rebuilds).isEqualTo(1);

        press("a");
        assertThat(deleted).containsExactly("a");
    }

    @Test
    void restoringTakesASecondPressAndPausingOne() {
        press("HealthAct", "slowdown:restore");
        assertThat(acted).isEmpty();

        press("HealthAct", "slowdown:restore");
        press("HealthAct", "slowdown:pause");

        assertThat(acted).containsExactly("slowdown:restore", "slowdown:pause");
    }

    @Test
    void pausingTakesTheMinutesFromTheField() {
        PanelAction action = new PanelAction();
        action.name = "HealthAct";
        action.id = "slowdown:pause";
        action.form.put("SlowdownMinutes", " 240 ");
        assertThat(tab.handle(action)).isTrue();

        assertThat(acted).containsExactly("slowdown:pause:240");
    }

    private void press(String id) {
        press("HealthDeleteCopy", id);
    }

    private void press(String name, String id) {
        PanelAction action = new PanelAction();
        action.name = name;
        action.id = id;
        assertThat(tab.handle(action)).isTrue();
    }
}
