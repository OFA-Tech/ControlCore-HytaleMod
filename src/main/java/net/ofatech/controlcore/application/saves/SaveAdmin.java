package net.ofatech.controlcore.application.saves;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.api.DamagedSave;
import net.ofatech.controlcore.api.ProtectedSave;
import net.ofatech.controlcore.api.SaveCopy;
import net.ofatech.controlcore.application.history.ChangeRecorder;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/** What admins see and do about saves, the same for the panel, the commands and the API. */
public final class SaveAdmin {

    /** The new value History keeps for a deleted copy. */
    public static final String DELETED = "deleted";

    private final SavesService saves;
    private final SettingPermissionPolicy policy;
    private final ChangeRecorder history;
    private final Log log;

    public SaveAdmin(SavesService saves, SettingPermissionPolicy policy, ChangeRecorder history, Log log) {
        this.saves = saves;
        this.policy = policy;
        this.history = history;
        this.log = log;
    }

    public boolean mayManage(Optional<PlayerId> who) {
        return who.isEmpty() || policy.isAdmin(who.get());
    }

    public List<ProtectedSave> protectedSaves(Optional<PlayerId> who) {
        return mayManage(who) ? saves.protectedSaves() : List.of();
    }

    public List<DamagedSave> damagedSaves(Optional<PlayerId> who) {
        return mayManage(who) ? saves.damagedSaves() : List.of();
    }

    public List<String> unsaved(Optional<PlayerId> who) {
        return mayManage(who) ? saves.unsaved() : List.of();
    }

    public List<SaveCopy> copies(Optional<PlayerId> who) {
        return mayManage(who) ? saves.copies() : List.of();
    }

    public Result<String> deleteCopy(String id, Optional<PlayerId> who, Translator tr) {
        if (!mayManage(who)) {
            return Result.failure(forbidden());
        }
        return saves.deleteCopy(id).map(copy -> {
            String what = copy.modId() + ": " + copy.save() + " v" + copy.version();
            history.record(Kind.SAVE, copy.id(), what, DELETED, false);
            log.info("Save copy deleted: " + what);
            return tr.t("controlcore.saves.copy_deleted", "id", copy.id(), "save", copy.save());
        });
    }

    public String describe(ProtectedSave save, String name, Translator tr) {
        return tr.t("controlcore.saves.protected_line", "save", name, "reason", tr.translate(save.reason()))
                + players(save.players(), tr);
    }

    public String describe(DamagedSave save, String name, String keptAs, Translator tr) {
        return tr.t("controlcore.saves.damaged_line", "save", name, "kept", keptAs) + players(save.players(), tr);
    }

    public String describe(SaveCopy copy, String name, Translator tr) {
        return tr.t("controlcore.saves.copy_line", "save", name, "version", copy.version())
                + players(copy.players(), tr);
    }

    static Error forbidden() {
        return Error.forbidden(
                "Saves.Forbidden", Text.key("controlcore.errors.saves.forbidden", "Only admins can manage saves."));
    }

    private static String players(Set<PlayerId> players, Translator tr) {
        return players.isEmpty() ? "" : " " + tr.t("controlcore.saves.players", "count", players.size());
    }
}
