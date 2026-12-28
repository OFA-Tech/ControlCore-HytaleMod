package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import org.junit.jupiter.api.Test;

/**
 * A click handler may open its own page: the redraw of the panel is queued behind that and must not reach it, since
 * the client disconnects on a selector the open page does not have. The queue stands for the world's; the real pages
 * need the game (in-game row 200).
 */
class ControlPanelPageSendTest {

    private final Queue<Runnable> world = new ArrayDeque<>();
    private final List<String> sent = new ArrayList<>();
    private String open = "panel";

    private void send(String packet) {
        ControlPanelPage.sendWhileOpen(
                world::add, () -> open.equals("panel"), () -> sent.add(packet), () -> sent.add("dropped " + packet));
    }

    private void runWorld() {
        while (!world.isEmpty()) {
            world.remove().run();
        }
    }

    @Test
    void aRedrawQueuedBehindAnotherPageIsNotSent() {
        world.add(() -> open = "the mod's page");
        send("redraw");
        runWorld();

        assertThat(sent).containsExactly("dropped redraw");
    }

    @Test
    void anOrdinaryClickStillRedrawsInOrder() {
        send("first");
        send("second");
        assertThat(sent).isEmpty();
        runWorld();

        assertThat(sent).containsExactly("first", "second");
    }

    /** Hytale's own sendUpdate and rebuild do not look at which page is open. */
    @Test
    void thePanelSendsOnlyThroughItsCheck() throws IOException {
        String page = Files.readString(
                        Path.of(
                                "src/main/java/net/ofatech/controlcore/infrastructure/platforms/hytale/ui/ControlPanelPage.java"))
                .replace("\r\n", "\n");

        assertThat(page).doesNotContain("super.sendUpdate(");
        assertThat(page)
                .contains(
                        "if (ref != null && ref.isValid() && isOpen(ref, ref.getStore())) {\n            super.rebuild();");
    }
}
