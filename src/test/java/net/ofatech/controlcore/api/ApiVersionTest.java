package net.ofatech.controlcore.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class ApiVersionTest {

    @Test
    void theConstantIsTheApiVersionOfTheNewestChangelogSectionThatNamesOne() throws IOException {
        var named = Pattern.compile("API (\\d+\\.\\d+\\.\\d+), additions")
                .matcher(Files.readString(Path.of("CHANGELOG.md")));

        assertThat(named.find()).isTrue();
        assertThat(ControlCoreApi.VERSION).isEqualTo(named.group(1));
    }
}
