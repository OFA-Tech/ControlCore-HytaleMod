package net.ofatech.controlcore.infrastructure.platforms.hytale.command;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.command.system.ParseResult;
import com.hypixel.hytale.server.core.command.system.Tokenizer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Which message texts Hytale lets through to a command at all, asked of its own tokenizer. */
class CommandTextTest {

    @ParameterizedTest
    @ValueSource(
            strings = {
                "don't",
                "I'm here, and you're not",
                "the boys' base",
                "'quoted' words",
                "meet [at] spawn, \"now\""
            })
    void everydayTextGetsThrough(String text) {
        assertThat(refused(text)).isFalse();
    }

    @Test
    void anApostropheThatStartsAWordIsReadAsAQuote() {
        assertThat(refused("'tis late")).isTrue();
        assertThat(refused("5\" wide")).isTrue();
        assertThat(refused("see ] this")).isTrue();
    }

    private static boolean refused(String text) {
        ParseResult result = new ParseResult();
        Tokenizer.parseArguments("cc-msg Bob " + text, result);
        return result.failed();
    }
}
