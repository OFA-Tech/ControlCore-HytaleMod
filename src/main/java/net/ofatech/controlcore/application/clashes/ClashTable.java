package net.ofatech.controlcore.application.clashes;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.ofatech.controlcore.api.AddonTable;
import net.ofatech.controlcore.api.Clash;
import net.ofatech.controlcore.api.Clash.Contender;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;

final class ClashTable<T> implements AddonTable<T> {

    private record Claim<T>(Contender mod, T entry) {}

    private final String id;
    private final Text name;
    private final Consumer<String> changed;
    // Every list is immutable, never empty and has the winner first.
    private final Map<String, List<Claim<T>>> claims = new ConcurrentHashMap<>();

    ClashTable(String id, Text name, Consumer<String> changed) {
        this.id = id;
        this.name = name;
        this.changed = changed;
    }

    static String folded(String id) {
        return id.strip().toLowerCase(Locale.ROOT);
    }

    @Override
    public Subscription put(String modId, String entryId, int priority, T entry) {
        String mod = folded(Guard.notBlank(modId, "modId"));
        String key = folded(Guard.notBlank(entryId, "entryId"));
        Claim<T> claim = new Claim<>(new Contender(mod, priority), Guard.notNull(entry, "entry"));
        claims.compute(key, (same, before) -> {
            List<Claim<T>> after = new ArrayList<>(before == null ? List.of() : before);
            after.removeIf(other -> other.mod().modId().equals(mod));
            after.add(claim);
            after.sort(Comparator.comparing((Claim<T> one) -> one.mod().priority())
                    .reversed()
                    .thenComparing(one -> one.mod().modId()));
            return List.copyOf(after);
        });
        changed.accept(key);
        return () -> remove(key, claim);
    }

    private void remove(String entryId, Claim<T> claim) {
        claims.computeIfPresent(entryId, (key, before) -> {
            // By identity: the same mod may have replaced it with an equal entry.
            List<Claim<T>> after =
                    before.stream().filter(other -> other != claim).toList();
            return after.isEmpty() ? null : after;
        });
        changed.accept(entryId);
    }

    @Override
    public Optional<T> find(String entryId) {
        return Optional.ofNullable(claims.get(folded(entryId)))
                .map(list -> list.getFirst().entry());
    }

    @Override
    public Map<String, T> all() {
        Map<String, T> winners = new TreeMap<>();
        claims.forEach((entryId, list) -> winners.put(entryId, list.getFirst().entry()));
        return winners;
    }

    Optional<Clash> clash(String entryId) {
        return Optional.ofNullable(claims.get(entryId))
                .filter(list -> list.size() > 1)
                .map(list -> {
                    List<Contender> mods = list.stream().map(Claim::mod).toList();
                    return new Clash(id, name, entryId, mods.getFirst(), mods.subList(1, mods.size()));
                });
    }

    List<Clash> clashes() {
        return claims.keySet().stream()
                .sorted()
                .flatMap(entryId -> clash(entryId).stream())
                .toList();
    }
}
