package net.ofatech.controlcore.domain.model.snapshot;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.result.Result;

public interface SnapshotsView {

    record Entry(String name, String when, String who, String parts, boolean profile, boolean locked) {}

    record ModChoice(String id, String name) {}

    record Preview(String name, List<String> lines, int changes, int skipped, int adminOnly) {

        public String title(Translator tr) {
            String key = changes > 0
                    ? "controlcore.snapshots.preview.header"
                    : adminOnly > 0 ? "controlcore.snapshots.preview.only_admin" : "controlcore.snapshots.preview.same";
            return tr.t(key, "name", name, "count", changes);
        }

        public String profileTitle(Translator tr) {
            String key = changes > 0
                    ? "controlcore.profiles.preview.header"
                    : adminOnly > 0 ? "controlcore.snapshots.preview.only_admin" : "controlcore.profiles.preview.same";
            return tr.t(key, "name", name, "count", changes);
        }

        public List<String> allLines(Translator tr) {
            List<String> all = new ArrayList<>(lines);
            if (adminOnly > 0 && changes > 0) {
                all.add(tr.t("controlcore.snapshots.preview.admin_only", "count", adminOnly));
            }
            if (skipped > 0) {
                all.add(tr.t("controlcore.snapshots.preview.skipped", "count", skipped));
            }
            return all;
        }
    }

    List<Entry> list();

    /** One line for each snapshot file that is there but not loaded (saved by a newer ControlCore, or odd parts). */
    List<String> refused();

    boolean admin();

    int keptForAdmins();

    List<ModChoice> mods();

    Result<String> save(String name, Set<Snapshot.Part> parts, Set<String> mods);

    Result<Preview> preview(String name);

    Result<String> restore(String name, boolean snapshotFirst);

    Result<String> delete(String name);

    Result<String> setProfile(String name, boolean profile);

    Result<String> deleteAll();

    Result<String> saveBefore(String base, Set<Snapshot.Part> parts);
}
