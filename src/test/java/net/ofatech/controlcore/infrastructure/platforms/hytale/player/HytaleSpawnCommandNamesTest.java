package net.ofatech.controlcore.infrastructure.platforms.hytale.player;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.builtin.teleport.commands.teleport.SpawnCommand;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** The spawn commands ControlCore asks about must be ones Hytale really registers, or everybody is refused. */
class HytaleSpawnCommandNamesTest {

    @Test
    void everySpawnCommandAskedAboutExistsInHytale() throws Exception {
        String service =
                Files.readString(Path.of("src/main/java/net/ofatech/controlcore/application/world/SpawnService.java"));
        var asked = Pattern.compile("rights\\.ask\\(who, List\\.of\\(\"spawn\"((?:, \"\\w+\")*)\\)")
                .matcher(service);
        int checked = 0;
        while (asked.find()) {
            var command = (com.hypixel.hytale.server.core.command.system.AbstractCommand) new SpawnCommand();
            for (String word : asked.group(1).split("[^\\w]+")) {
                if (!word.isEmpty()) {
                    assertThat(command = command.getSubCommand(word))
                            .as(asked.group())
                            .isNotNull();
                }
            }
            checked++;
        }
        assertThat(checked).isEqualTo(3);
    }
}
