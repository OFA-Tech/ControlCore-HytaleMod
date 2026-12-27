package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import java.nio.file.Path;
import java.time.DateTimeException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.health.LagSpike;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.domain.ports.system.LagSpikeStore;
import net.ofatech.controlcore.domain.ports.system.Log;

/** {@code LagSpikes.json}: the recorded lag-spike history, with a save version marker like the other files. */
public final class JsonLagSpikeStore implements LagSpikeStore, OwnFile {

    private final JsonFile file;
    private final Log log;
    private boolean copyFailed;

    public JsonLagSpikeStore(Path file, Log log) {
        this.file = new JsonFile(file, log, "lag spikes", null, true, false);
        this.log = log;
    }

    public Optional<OwnFiles.Problem> problem() {
        return file.problem();
    }

    @Override
    public boolean newer() {
        return file.problem().flatMap(OwnFiles.Problem::newer).isPresent();
    }

    @Override
    public synchronized Optional<List<LagSpike>> load() {
        Optional<Map<String, JsonElement>> form = file.read(JsonFile.AS_READ_TYPE);
        if (form.isEmpty() || !form.get().containsKey("spikes")) {
            return Optional.empty();
        }
        List<LagSpike> spikes = new ArrayList<>();
        boolean skipped = false;
        try {
            Entry[] entries = JsonFile.GSON.fromJson(form.get().get("spikes"), Entry[].class);
            if (entries != null) {
                for (Entry entry : entries) {
                    if (entry == null) {
                        skipped = true;
                        continue;
                    }
                    Optional<LagSpike> spike = entry.toSpike();
                    if (spike.isPresent()) {
                        spikes.add(spike.get());
                    } else {
                        skipped = true;
                    }
                }
            }
        } catch (JsonParseException e) {
            skipped = true;
        }
        if (skipped) {
            keepOriginal();
        }
        return Optional.of(spikes);
    }

    @Override
    public synchronized boolean save(List<LagSpike> spikes) {
        if (!file.writable() || copyFailed) {
            return false;
        }
        Map<String, JsonElement> form = new LinkedHashMap<>();
        form.put(
                "spikes",
                JsonFile.GSON.toJsonTree(spikes.stream().map(Entry::of).toList()));
        return file.writeAsRead(form);
    }

    private void keepOriginal() {
        if (copyFailed) {
            return;
        }
        if (!file.keepCopyBeforeRemoval()) {
            copyFailed = true;
            log.warn("Could not keep a copy of the damaged lag-spike history; it is left untouched");
        } else {
            log.warn("Some lag-spike history could not be read; a copy of the original file was kept");
        }
    }

    private static final class Entry {
        String world;
        String start;
        String end;
        Integer lengthSeconds;
        Double lowestTps;
        Double worstTickMillis;
        Integer players;
        Integer entities;
        String during;

        static Entry of(LagSpike spike) {
            Entry entry = new Entry();
            entry.world = spike.world();
            entry.start = spike.start().toString();
            entry.end = spike.end() == null ? null : spike.end().toString();
            entry.lengthSeconds = spike.lengthSeconds();
            entry.lowestTps = spike.lowestTps();
            entry.worstTickMillis = spike.worstTickMillis();
            entry.players = spike.players();
            entry.entities = spike.entities();
            entry.during = spike.during();
            return entry;
        }

        Optional<LagSpike> toSpike() {
            if (world == null
                    || world.isBlank()
                    || start == null
                    || lengthSeconds == null
                    || lowestTps == null
                    || worstTickMillis == null
                    || players == null
                    || entities == null) {
                return Optional.empty();
            }
            try {
                Instant from;
                Instant to;
                if (end == null) {
                    from = Instant.parse(start);
                    to = from.plusSeconds(Math.max(0, lengthSeconds));
                } else {
                    from = Instant.parse(start);
                    to = Instant.parse(end);
                }
                return Optional.of(new LagSpike(
                        world,
                        from,
                        to,
                        lengthSeconds,
                        lowestTps,
                        worstTickMillis,
                        players,
                        entities,
                        during == null ? "" : during));
            } catch (DateTimeException | ArithmeticException e) {
                return Optional.empty();
            }
        }
    }
}
