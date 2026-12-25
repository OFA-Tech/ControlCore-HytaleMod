package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.automation.AutomationView;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.TestTexts;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;
import org.junit.jupiter.api.Test;

class AutomationTabTest {

    private final List<Optional<Boolean>> saved = new ArrayList<>();

    private final AutomationView view = (AutomationView) Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class<?>[] {AutomationView.class}, (proxy, method, args) -> {
                if (method.getName().equals("save")) {
                    @SuppressWarnings("unchecked")
                    Optional<Boolean> enabled = (Optional<Boolean>) args[2];
                    saved.add(enabled);
                    return Result.success("");
                }
                return switch (method.getReturnType().getSimpleName()) {
                    case "List" -> List.of();
                    case "boolean" -> true;
                    case "String" -> "";
                    default -> Optional.empty();
                };
            });

    private final AutomationTab tab = new AutomationTab(
            Look.SLATE, Optional.of(view), Optional.empty(), TestTexts.english(), new AutomationTab.Host() {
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
    void aNewRuleIsCreatedOnUnlessTheBoxWasUntickedAndTheBoxResetsAfterSaving() {
        press("RuleNew", null);
        press("RuleSave", null);
        press("RuleNew", null);
        press("RuleCreateOn", false);
        press("RuleSave", null);
        press("RuleNew", null);
        press("RuleSave", null);

        assertThat(saved).containsExactly(Optional.empty(), Optional.of(false), Optional.empty());
    }

    private void press(String name, Boolean checked) {
        PanelAction action = new PanelAction();
        action.name = name;
        action.checked = checked;
        action.id = "-1";
        assertThat(tab.handle(action)).isTrue();
    }
}
