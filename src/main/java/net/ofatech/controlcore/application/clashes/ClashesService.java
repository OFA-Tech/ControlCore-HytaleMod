package net.ofatech.controlcore.application.clashes;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.stream.Collectors;
import net.ofatech.controlcore.api.AddonTable;
import net.ofatech.controlcore.api.Clash;
import net.ofatech.controlcore.api.Clash.Contender;
import net.ofatech.controlcore.application.settings.ModNames;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class ClashesService {

    private record Entry(String table, String id) {}

    private final Map<String, ClashTable<?>> tables = new ConcurrentSkipListMap<>();
    private final Map<Entry, Clash> logged = new ConcurrentHashMap<>();
    private final ModNames modNames;
    private final SettingPermissionPolicy policy;
    private final Texts texts;
    private final Log log;
    private volatile boolean started;

    public ClashesService(ModNames modNames, SettingPermissionPolicy policy, Texts texts, Log log) {
        this.modNames = modNames;
        this.policy = policy;
        this.texts = texts;
        this.log = log;
    }

    @SuppressWarnings("unchecked")
    public <T> AddonTable<T> table(String id, Text name) {
        if (Guard.notBlank(id, "id").indexOf(':') <= 0) {
            throw new DomainException("Invalid table id: " + id + ". Use modId:key, for example helixcore:races");
        }
        Guard.notNull(name, "name");
        return (AddonTable<T>) tables.computeIfAbsent(
                ClashTable.folded(id), key -> new ClashTable<>(key, name, entryId -> changed(key, entryId)));
    }

    public boolean maySee(Optional<PlayerId> who) {
        return who.isEmpty() || policy.isAdmin(who.get());
    }

    public List<Clash> list(Optional<PlayerId> who) {
        return maySee(who)
                ? tables.values().stream()
                        .flatMap(table -> table.clashes().stream())
                        .toList()
                : List.of();
    }

    public String describe(Clash clash, Translator tr) {
        String losers = clash.losers().stream()
                .map(loser -> tr.t(
                        loser.priority() == clash.winner().priority()
                                ? "controlcore.clashes.by_mod_id"
                                : "controlcore.clashes.by_priority",
                        "mod",
                        name(loser, tr)))
                .collect(Collectors.joining(", "));
        return tr.t(
                "controlcore.clashes.line",
                "entry",
                clash.entryId(),
                "winner",
                name(clash.winner(), tr),
                "losers",
                losers);
    }

    void serverStarted() {
        started = true;
        list(Optional.empty()).forEach(this::logOnce);
    }

    private void changed(String tableId, String entryId) {
        if (started) {
            tables.get(tableId)
                    .clash(entryId)
                    .ifPresentOrElse(this::logOnce, () -> logged.remove(new Entry(tableId, entryId)));
        }
    }

    private void logOnce(Clash clash) {
        if (!clash.equals(logged.put(new Entry(clash.tableId(), clash.entryId()), clash))) {
            Translator tr = texts.forServer();
            log.info(tr.t(
                    "controlcore.clashes.logged",
                    "table",
                    tr.translate(clash.tableName()),
                    "clash",
                    describe(clash, tr)));
        }
    }

    private String name(Contender mod, Translator tr) {
        return tr.translate(modNames.of(mod.modId()));
    }
}
