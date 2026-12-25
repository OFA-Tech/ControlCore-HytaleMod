package net.ofatech.controlcore.domain.ports.config;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.settings.SettingType;

/** The settings files an admin edits by hand, as they are on disk. Only ever reads them. */
public interface SettingsFiles {

    enum File {
        SETTINGS("Settings.json"),
        VALUES("SettingValues.json"),
        PERMISSIONS("SettingPermissions.json");

        private final String fileName;

        File(String fileName) {
            this.fileName = fileName;
        }

        public String fileName() {
            return fileName;
        }
    }

    /**
     * @param value the entry's single value, empty for an object or a list
     * @param quoted whether the value was written as text
     * @param absent whether it was written as null
     * @param fields for an object, what was written in it apart from nulls; a field's text is empty when it is not one
     */
    record Entry(
            String key,
            int line,
            Optional<String> value,
            boolean quoted,
            boolean absent,
            Optional<Map<String, Optional<String>>> fields) {}

    enum State {
        /** Read, or not there. */
        READ,
        /** There, but not the object it should hold, so nothing in it was checked. */
        BROKEN,
        TOO_LARGE
    }

    record Content(State state, List<Entry> entries) {}

    Content entries(File file);

    /** The keys {@code Settings.json} may hold. */
    Map<String, SettingType<?>> settingsKeys();
}
