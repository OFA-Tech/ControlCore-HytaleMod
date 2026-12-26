package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.fakes.TestTexts;
import net.ofatech.controlcore.infrastructure.i18n.BundledTranslations;
import org.junit.jupiter.api.Test;

class PanelHelpTest {

    private final BundledTranslations bundled = new BundledTranslations();

    @Test
    void everyTabHasAHelpTextInEveryLanguageAndNoneIsLeftAsTheEnglishOneByMistake() {
        Map<String, String> english = bundled.messages(Texts.ENGLISH);
        for (String language : Texts.LANGUAGES) {
            Map<String, String> messages = bundled.messages(language);
            for (PanelTab tab : PanelTab.values()) {
                List<String> keys = PanelHelp.keys(tab, true, true, true);
                assertThat(keys).as(tab + " has help").isNotEmpty();
                for (String key : keys) {
                    String name = key;
                    assertThat(messages.get(name)).as(language + " " + key).isNotBlank();
                    if (key.startsWith("controlcore.ui.help.") && !Texts.ENGLISH.equals(language)) {
                        assertThat(messages.get(name))
                                .as(language + " " + key + " is translated")
                                .isNotEqualTo(english.get(name));
                    }
                }
            }
        }
    }

    @Test
    void theTabsKeepTheirOwnIntroAsTheHelpAndOptionalPartsAreOnlyThereWhenTheTabIs() {
        assertThat(PanelHelp.keys(PanelTab.SERVER, true, true, false))
                .doesNotContain("controlcore.ui.backups.intro")
                .contains("controlcore.ui.server.intro");
        assertThat(PanelHelp.keys(PanelTab.SERVER, false, false, true)).contains("controlcore.ui.backups.intro");
        assertThat(PanelHelp.keys(PanelTab.HISTORY, false, false, false))
                .containsExactly("controlcore.ui.history.intro");
        assertThat(PanelHelp.keys(PanelTab.HISTORY, true, true, false))
                .containsExactly(
                        "controlcore.ui.history.intro",
                        "controlcore.ui.snapshots.intro",
                        "controlcore.ui.profiles.intro");
    }

    @Test
    void theQuestionMarkShowsTheTextOfTheTabAndTheNextPressHidesItAgain() {
        PanelHelp help = new PanelHelp(TestTexts.english(), false, false, false);

        UICommandBuilder closed = new UICommandBuilder();
        help.show(closed, PanelTab.HEALTH);
        assertThat(selectors(closed))
                .hasSize(1)
                .first()
                .asString()
                .startsWith("#Help.Visible=")
                .endsWith("false}");

        assertThat(help.handle("Other")).isFalse();
        assertThat(help.handle(PanelHelp.TOGGLE)).isTrue();
        UICommandBuilder shown = new UICommandBuilder();
        help.show(shown, PanelTab.HEALTH);
        assertThat(selectors(shown)).hasSize(2);
        assertThat(selectors(shown).getFirst()).startsWith("#Help.Visible=").endsWith("true}");
        assertThat(selectors(shown).getLast()).startsWith("#HelpText.Text=");
        assertThat(help.text(PanelTab.HEALTH)).startsWith("How the server is doing right now.");

        UICommandBuilder otherTab = new UICommandBuilder();
        help.show(otherTab, PanelTab.MODS);
        assertThat(String.join("|", selectors(otherTab))).contains("Every mod and asset pack");

        assertThat(help.handle(PanelHelp.TOGGLE)).isTrue();
        UICommandBuilder hidden = new UICommandBuilder();
        help.show(hidden, PanelTab.MODS);
        assertThat(selectors(hidden)).hasSize(1).first().asString().endsWith("false}");
    }

    private static List<String> selectors(UICommandBuilder commands) {
        return Arrays.stream(commands.getCommands())
                .map(command -> command.selector + "=" + command.data)
                .map(line -> line.replace("\"", ""))
                .toList();
    }
}
