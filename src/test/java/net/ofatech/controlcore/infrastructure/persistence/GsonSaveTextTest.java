package net.ofatech.controlcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonParser;
import net.ofatech.controlcore.domain.ports.config.SaveText;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class GsonSaveTextTest {

    private final SaveText saveText = new GsonSaveText();

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"name\":\"Ação ☺\",\"none\":null,\"big\":12345678901234567890.123456789}",
                "[1,2,3]",
                "\"text\"",
                "null",
                "{}"
            })
    void whatIsWrappedComesBackUnchanged(String json) {
        SaveText.Found found = saveText.read(saveText.wrap(3, json)).orElseThrow();

        assertThat(found.version()).isEqualTo(3);
        assertThat(found.json()).isTrue();
        assertThat(JsonParser.parseString(found.body())).isEqualTo(JsonParser.parseString(json));
        assertThat(found.body()).doesNotContain("saveVersion");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"saveVersion\":2,\"data\":{},\"other\":1}",
                "{\"saveVersion\":\"2\",\"data\":{}}",
                "{\"saveVersion\":1.5,\"data\":{}}",
                "{\"saveVersion\":0,\"data\":{}}",
                "{\"data\":{}}",
                "{\"groups\":[]}",
                "[]"
            })
    void anythingElseInJsonIsVersionZeroAsItWas(String json) {
        assertThat(saveText.read(json)).contains(new SaveText.Found(0, json, true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"moon=true\nsun=false", "id\tname\n1\tSword", "flag"})
    void plainTextIsVersionZeroAndNotJson(String text) {
        assertThat(saveText.read(text)).contains(new SaveText.Found(0, text, false));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "{\"saveVersion\":2,\"data\":{\"a\":",
                "{\"groups\":[1,2",
                "[1,2",
                "",
                "  \n",
                "\u0000\u0000\u0000"
            })
    void cutOffOrEmptyTextIsDamaged(String text) {
        assertThat(saveText.read(text)).isEmpty();
    }

    @Test
    void onlyWholeJsonCountsAsJson() {
        assertThat(saveText.isJson("{\"a\":1}")).isTrue();
        assertThat(saveText.isJson("{\"a\":1} extra")).isFalse();
        assertThat(saveText.isJson("{a:1}")).isFalse();
        assertThat(saveText.isJson("")).isFalse();
        assertThat(saveText.isJson(null)).isFalse();
    }
}
