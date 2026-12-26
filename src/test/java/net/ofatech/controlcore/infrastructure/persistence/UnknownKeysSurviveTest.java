package net.ofatech.controlcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingPermission;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class UnknownKeysSurviveTest {

    @TempDir
    Path folder;

    private final RecordingLog log = new RecordingLog();

    @Test
    void unknownSettingValuesSurviveStartsAndChanges() throws IOException {
        Path file = folder.resolve("SettingValues.json");
        String strange = """
                "not an id": "1", "Bad Key": {"a": [1, 2]}, "homes:gone": 5, "homes:empty": null,
                "Homes:Motd": "Hi", "homes:list": [true]""";
        Files.writeString(file, "{" + strange + "}");
        JsonObject written = parse("{" + strange + "}");

        var store = new JsonSettingStore(file, log);
        store.put(SettingId.of("homes:max"), "3");
        store.flush();
        store = new JsonSettingStore(file, log);
        store.put(SettingId.of("homes:max"), "4");
        store.flush();

        written.addProperty("homes:max", "4");
        written.addProperty("saveVersion", 1);
        assertThat(parse(Files.readString(file))).isEqualTo(written);
        assertThat(store.get(SettingId.of("homes:motd"))).contains("Hi");
        assertThat(store.get(SettingId.of("homes:gone"))).contains("5");
    }

    @Test
    void aChangedOrRemovedValueReplacesItsEntryAsWritten() throws IOException {
        Path file = folder.resolve("SettingValues.json");
        Files.writeString(file, "{\"Homes:Motd\": \"Hi\", \"homes:gone\": 5, \"homes:empty\": null}");
        var store = new JsonSettingStore(file, log);

        store.put(SettingId.of("homes:motd"), "Yo");
        store.remove(SettingId.of("homes:gone"));
        store.put(SettingId.of("homes:empty"), "full");
        store.flush();

        assertThat(parse(Files.readString(file)))
                .isEqualTo(parse("{\"saveVersion\": 1, \"homes:motd\": \"Yo\", \"homes:empty\": \"full\"}"));
    }

    @Test
    void unknownPermissionEntriesAndFieldsSurviveStartsAndChanges() throws IOException {
        Path file = folder.resolve("SettingPermissions.json");
        String strange = """
                "contrlcore:motd": {"view": "a.b"}, "Homes:Motd": {"veiw": "admin"},
                "homes:spaced": {"view": "x y", "note": 1}, "homes:text": "admin", "homes:null": null""";
        Files.writeString(file, "{" + strange + ", \"homes:set\": {\"edit\": \"e\", \"veiw\": null}}");
        JsonObject written = parse("{" + strange + "}");

        var store = new JsonSettingPermissionStore(file, log);
        store.put("homes:set", SettingPermission.of("chat.staff"));
        store = new JsonSettingPermissionStore(file, log);
        store.put("homes:other", SettingPermission.of("chat.staff"));

        for (String key : new String[] {"homes:set", "homes:other"}) {
            written.add(key, parse("{\"view\": \"chat.staff\", \"edit\": \"chat.staff\"}"));
        }
        written.getAsJsonObject("homes:set").add("veiw", com.google.gson.JsonNull.INSTANCE);
        written.add("saveVersion", parse("{\"version\": 1}"));
        assertThat(parse(Files.readString(file))).isEqualTo(written);
        assertThat(store.all())
                .containsOnlyKeys("contrlcore:motd", "homes:set", "homes:other", "homes:spaced", "homes:text");
    }

    @Test
    void clearingARuleKeepsItsUnknownFields() throws IOException {
        Path file = folder.resolve("SettingPermissions.json");
        Files.writeString(file, "{\"Homes:Set\": {\"edit\": \"e\", \"veiw\": \"v\"}, \"homes:x\": {\"edit\": \"e\"}}");
        var store = new JsonSettingPermissionStore(file, log);

        store.put("homes:set", SettingPermission.INHERIT);
        store.put("homes:x", SettingPermission.INHERIT);

        assertThat(parse(Files.readString(file)))
                .isEqualTo(parse("{\"saveVersion\": {\"version\": 1}, \"homes:set\": {\"veiw\": \"v\"}}"));
        assertThat(new JsonSettingPermissionStore(file, log).all()).isEmpty();
    }

    private static JsonObject parse(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }
}
