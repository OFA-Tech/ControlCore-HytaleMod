package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Reads the source of {@link ControlPanelPage}, which cannot run without the game: the "?" only works if the page
 * binds the button, hands the press to {@link PanelHelp} and answers it, and shows the text again whenever the tab
 * changes. {@link PanelHelpTest} proves what PanelHelp does with those calls; this proves the page makes them.
 * It reads text, so it proves the calls are in the right method, not that the game draws the box (in-game row 186).
 */
class ControlPanelPageHelpWiringTest {

    private static String page;

    @BeforeAll
    static void read() throws IOException {
        page = Files.readString(Path.of(
                        "src",
                        "main",
                        "java",
                        "net",
                        "ofatech",
                        "controlcore",
                        "infrastructure",
                        "platforms",
                        "hytale",
                        "ui",
                        "ControlPanelPage.java"))
                .replace("\r\n", "\n");
    }

    /** The text of one method of the page: from its signature to the closing brace at the same indent. */
    private static String body(String signature) {
        int start = page.indexOf(signature);
        assertThat(start).as(signature + " is in the page").isGreaterThanOrEqualTo(0);
        assertThat(page.indexOf(signature, start + 1))
                .as(signature + " is only once")
                .isLessThan(0);
        int end = page.indexOf("\n    }\n", start);
        assertThat(end).as(signature + " ends").isGreaterThan(start);
        return page.substring(start, end);
    }

    @Test
    void theButtonIsBoundWhenThePageIsBuilt() {
        assertThat(body("public void build(")).contains("help.bind(events);");
    }

    @Test
    void thePressGoesToTheHelpAndIsAnsweredWithTheBoxShownOrHiddenForTheTabInView() {
        String handle = body("private void handle(PanelAction action) {");
        int press = handle.indexOf("help.handle(name)");
        assertThat(press).as("the press is handed to the help").isGreaterThanOrEqualTo(0);
        String answer = handle.substring(press, handle.indexOf("EXTRAS.equals(name)"));
        assertThat(answer).contains("help.show(update, selected);").contains("sendUpdate(update, false);");
        assertThat(handle.indexOf("CLOSE.equals(name)"))
                .as("Close is looked at first")
                .isLessThan(press);
    }

    @Test
    void theHelpIsShownForTheTabWheneverATabIsShown() {
        assertThat(body("private void showTab(UICommandBuilder commands) {"))
                .contains("help.show(commands, selected);");
    }

    @Test
    void changingTabAndBuildingThePageBothGoThroughShowTab() {
        assertThat(body("private void selectTab(String tabName) {")).contains("showTab(update);");
        assertThat(body("public void build(")).contains("showTab(commands);");
    }

    @Test
    void thePageCreatesTheHelpWithTheTabsItActuallyHas() {
        assertThat(page)
                .contains("this.help = new PanelHelp(tr, snapshotsTab.isPresent(), profilesTab.isPresent(),"
                        + " backupsTab.isPresent());");
    }
}
