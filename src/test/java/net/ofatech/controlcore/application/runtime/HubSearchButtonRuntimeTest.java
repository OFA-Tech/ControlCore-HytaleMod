package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.Test;

class HubSearchButtonRuntimeTest extends RuntimeTestBase {

    @Test
    void aSearchBoxSaysSearchNotSave() {
        runtime.setup();
        runtime.start();
        PlayerInfo admin = platform.players.join("Admin");
        for (String page : new String[] {"land", "people"}) {
            assertThat(platform.commands
                            .run("cc-hub", admin, Map.of("page", "controlcore:" + page))
                            .isSuccess())
                    .as("open " + page)
                    .isTrue();
            var hub = platform.controlPanel.lastContent.hub();
            var boxes = hub.current().elements().stream()
                    .filter(e -> e instanceof HubElement.Field f && f.id().endsWith("search"))
                    .map(HubElement.Field.class::cast)
                    .toList();
            assertThat(boxes)
                    .as(page)
                    .isNotEmpty()
                    .allSatisfy(
                            f -> assertThat(f.submitLabel().map(Text::fallback)).isEqualTo(Optional.of("Search")));
        }
    }
}
