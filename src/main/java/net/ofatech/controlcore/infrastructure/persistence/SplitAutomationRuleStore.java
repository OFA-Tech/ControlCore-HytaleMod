package net.ofatech.controlcore.infrastructure.persistence;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.model.automation.Rule;
import net.ofatech.controlcore.domain.model.automation.Trigger;
import net.ofatech.controlcore.domain.ports.config.AutomationRuleStore;
import net.ofatech.controlcore.domain.ports.system.Log;

/**
 * Keeps today's {@code AutomationRules.json} for the old triggers and a second file,
 * {@code AutomationEventRules.json}, for the event triggers ({@code player-dies} and later
 * {@code player-chats}, {@code command-run}). Older versions never open the second file.
 * The two stores are presented as one: {@link #all()} merges them and returns them in the
 * order the admin last saved.
 *
 * <p>When the same rule id exists in both files, the {@link JsonAutomationRuleStore.FileRule#replaces}
 * SHA-256 fingerprint decides which copy is newest: if one copy's {@code replaces} matches the
 * other copy's fingerprint, it replaced that copy and wins. Including each copy's own {@code
 * replaces} in its fingerprint means two copies can never point at each other and both win; when
 * they do point at each other (a cycle), they are two different rules and both are kept, one with
 * a suffixed id.
 *
 * <p>A rule moving between triggers is written to the file that gains it first, with a
 * {@code replaces} fingerprint of the other file's current copy, and the first failing save stops:
 * a rule is briefly in both files at most but never in neither. A file is rewritten only when its
 * content or order changed. The merged list is cached and refreshed on every write.
 */
public final class SplitAutomationRuleStore implements AutomationRuleStore {

    private final JsonAutomationRuleStore oldStore;
    private final JsonAutomationRuleStore eventStore;
    private final Log log;
    private volatile List<Rule> cached;

    public SplitAutomationRuleStore(JsonAutomationRuleStore oldStore, JsonAutomationRuleStore eventStore, Log log) {
        this.oldStore = oldStore;
        this.eventStore = eventStore;
        this.log = log;
    }

    /** Every rule from both files, as one list, in saved order. Same id in both files: newest wins. */
    @Override
    public synchronized List<Rule> all() {
        if (cached == null) {
            cached = merged();
        }
        return new ArrayList<>(cached);
    }

    /** Refresh the merged cache from disk; called after every write, successful or not. */
    public synchronized void refresh() {
        cached = merged();
    }

    private List<Rule> merged() {
        List<JsonAutomationRuleStore.FileRule> oldFile = oldStore.allAsFileRules();
        List<JsonAutomationRuleStore.FileRule> eventFile = eventStore.allAsFileRules();
        Map<String, JsonAutomationRuleStore.FileRule> byId = new LinkedHashMap<>();
        List<JsonAutomationRuleStore.FileRule> merged = new ArrayList<>();
        for (JsonAutomationRuleStore.FileRule rule : oldFile) {
            addMerged(merged, byId, rule);
        }
        for (JsonAutomationRuleStore.FileRule rule : eventFile) {
            addMerged(merged, byId, rule);
        }
        merged.sort((a, b) -> Long.compare(a.getOrder(), b.getOrder()));
        List<Rule> out = new ArrayList<>();
        Set<String> names = new HashSet<>();
        for (JsonAutomationRuleStore.FileRule rule : merged) {
            Optional<Rule> parsed = rule.toRule();
            if (parsed.isPresent()) {
                String name = parsed.get().name();
                for (int number = 2; !names.add(name.toLowerCase(Locale.ROOT)); number++) {
                    name = parsed.get().name() + " " + number;
                }
                out.add(parsed.get().withName(name));
            } else {
                // A rule that could not be read is skipped and logged, like a damaged line.
                String id = rule.getId() == null ? "<no id>" : rule.getId();
                log.warn("Skipping an automation rule '" + id + "' that could not be read");
            }
        }
        return out;
    }

    private void addMerged(
            List<JsonAutomationRuleStore.FileRule> merged,
            Map<String, JsonAutomationRuleStore.FileRule> byId,
            JsonAutomationRuleStore.FileRule rule) {
        String id = rule.getId();
        if (id == null || id.isBlank()) {
            // A damaged rule with no id must not come back as "null-2".
            log.warn("Skipping an automation rule with no id that could not be read");
            return;
        }
        JsonAutomationRuleStore.FileRule existing = byId.get(id);
        if (existing == null) {
            byId.put(id, rule);
            merged.add(rule);
        } else if (fingerprint(existing).equals(fingerprint(rule))) {
            // The same rule in both files: identical copies, keep one.
            return;
        } else if (replaces(rule).equals(fingerprint(existing))
                && !replaces(existing).equals(fingerprint(rule))) {
            // The incoming rule replaced the existing one: the incoming (newer) copy wins.
            replaceInMerged(merged, byId, id, existing, rule);
        } else if (replaces(existing).equals(fingerprint(rule))
                && !replaces(rule).equals(fingerprint(existing))) {
            // The existing rule replaced the incoming one: keep the existing copy.
            return;
        } else if (isCollision(existing, rule)) {
            // Two different rules sharing an id (or a cycle): keep both, give one a new id.
            JsonAutomationRuleStore.FileRule renamed = clone(rule);
            renamed.setReplaces(null);
            String newId = freeId(byId, id);
            renamed.setId(newId);
            byId.put(newId, renamed);
            merged.add(renamed);
        }
    }

    private void replaceInMerged(
            List<JsonAutomationRuleStore.FileRule> merged,
            Map<String, JsonAutomationRuleStore.FileRule> byId,
            String id,
            JsonAutomationRuleStore.FileRule existing,
            JsonAutomationRuleStore.FileRule replacement) {
        int index = merged.indexOf(existing);
        if (index >= 0) {
            merged.set(index, replacement);
        }
        byId.put(id, replacement);
    }

    private static String replaces(JsonAutomationRuleStore.FileRule rule) {
        return rule.getReplaces() == null ? "" : rule.getReplaces();
    }

    /** SHA-256 fingerprint of the stored content fields, including {@code replaces}, so two copies
     * can never point at each other and both win. */
    private static String fingerprint(JsonAutomationRuleStore.FileRule rule) {
        return sha256(
                rule.getId() == null ? "" : rule.getId(),
                rule.getName() == null ? "" : rule.getName(),
                Boolean.toString(rule.isEnabled()),
                rule.getTrigger() == null ? "" : rule.getTrigger(),
                rule.getTriggerValue() == null ? "" : rule.getTriggerValue(),
                parts(rule.getConditions()),
                parts(rule.getActions()),
                Long.toString(rule.getCooldownSeconds()),
                replaces(rule));
    }

    /** Two copies of the same id are a collision when they differ and neither's {@code replaces}
     * points at the other's fingerprint. When both copies' replaces point at each other (a cycle
     * from a half-finished move both ways), they are also two different rules. */
    private static boolean isCollision(
            JsonAutomationRuleStore.FileRule oldRule, JsonAutomationRuleStore.FileRule eventRule) {
        if (fingerprint(oldRule).equals(fingerprint(eventRule))) {
            return false;
        }
        boolean oldPointsToEvent = replaces(oldRule).equals(fingerprint(eventRule));
        boolean eventPointsToOld = replaces(eventRule).equals(fingerprint(oldRule));
        return oldPointsToEvent == eventPointsToOld;
    }

    private static String sha256(String... fields) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            for (String field : fields) {
                digest.update(field.getBytes(StandardCharsets.UTF_8));
                digest.update((byte) 0);
            }
            byte[] hash = digest.digest();
            StringBuilder out = new StringBuilder(hash.length * 2);
            for (byte b : hash) {
                out.append(Character.forDigit((b >> 4) & 0xF, 16));
                out.append(Character.forDigit(b & 0xF, 16));
            }
            return out.toString();
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is always available on the JVM.
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    private static String parts(List<JsonAutomationRuleStore.FilePart> parts) {
        if (parts == null) {
            return "";
        }
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < parts.size(); i++) {
            if (i > 0) {
                b.append(';');
            }
            JsonAutomationRuleStore.FilePart p = parts.get(i);
            if (p == null) {
                b.append("null");
                continue;
            }
            String kind = p.getKind() == null ? "" : p.getKind();
            String value = p.getValue() == null ? "" : p.getValue();
            b.append(kind.length())
                    .append(':')
                    .append(kind)
                    .append(';')
                    .append(value.length())
                    .append(':')
                    .append(value);
        }
        return b.toString();
    }

    private static String freeId(Map<String, JsonAutomationRuleStore.FileRule> taken, String preferred) {
        String candidate = preferred;
        int number = 2;
        while (taken.containsKey(candidate)) {
            candidate = preferred + "-" + number++;
        }
        return candidate;
    }

    private static JsonAutomationRuleStore.FileRule clone(JsonAutomationRuleStore.FileRule rule) {
        JsonAutomationRuleStore.FileRule copy = new JsonAutomationRuleStore.FileRule();
        copy.setId(rule.getId());
        copy.setName(rule.getName());
        copy.setEnabled(rule.isEnabled());
        copy.setTrigger(rule.getTrigger());
        copy.setTriggerValue(rule.getTriggerValue());
        copy.setConditions(rule.getConditions() == null ? null : new ArrayList<>(rule.getConditions()));
        copy.setActions(rule.getActions() == null ? null : new ArrayList<>(rule.getActions()));
        copy.setCooldownSeconds(rule.getCooldownSeconds());
        copy.setOrder(rule.getOrder());
        copy.setReplaces(null);
        return copy;
    }

    private static Map<String, JsonAutomationRuleStore.FileRule> byId(List<JsonAutomationRuleStore.FileRule> rules) {
        Map<String, JsonAutomationRuleStore.FileRule> map = new LinkedHashMap<>();
        for (JsonAutomationRuleStore.FileRule rule : rules) {
            if (rule != null && rule.getId() != null && !rule.getId().isBlank()) {
                map.put(rule.getId(), rule);
            }
        }
        return map;
    }

    /** The rules among {@code candidates} whose id occurs in {@code present}. */
    private static List<JsonAutomationRuleStore.FileRule> rulesWithIdIn(
            List<JsonAutomationRuleStore.FileRule> candidates, List<JsonAutomationRuleStore.FileRule> present) {
        Map<String, JsonAutomationRuleStore.FileRule> presentById = byId(present);
        List<JsonAutomationRuleStore.FileRule> found = new ArrayList<>();
        for (JsonAutomationRuleStore.FileRule rule : candidates) {
            if (rule != null && presentById.containsKey(rule.getId())) {
                found.add(rule);
            }
        }
        return found;
    }

    private static boolean idIn(List<JsonAutomationRuleStore.FileRule> rules, String id) {
        return rules.stream().anyMatch(rule -> rule != null && id.equals(rule.getId()));
    }

    private static boolean isEventTrigger(Trigger trigger) {
        return trigger == Trigger.PLAYER_DIES || trigger == Trigger.PLAYER_CHATS || trigger == Trigger.COMMAND_RUN;
    }

    /** True when the two lists hold the same rules in the same order with the same content. */
    private static boolean sameList(
            List<JsonAutomationRuleStore.FileRule> current, List<JsonAutomationRuleStore.FileRule> wanted) {
        if (current.size() != wanted.size()) {
            return false;
        }
        for (int i = 0; i < wanted.size(); i++) {
            if (!fingerprint(current.get(i)).equals(fingerprint(wanted.get(i)))
                    || current.get(i).getOrder() != wanted.get(i).getOrder()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Writes each rule to the file matching its trigger, assigning the saved order by input
     * position. A rule moving between triggers is written to the file that gains it first, with a
     * {@code replaces} fingerprint of the other file's current copy, and the first failing save
     * stops: a rule is briefly in both files at most but never in neither. A file is rewritten only
     * when its content or order changed.
     */
    @Override
    public synchronized boolean saveAll(List<Rule> rules) {
        // Assign the order the admin sees by the input position.
        List<Rule> ordered = new ArrayList<>();
        long order = 0;
        for (Rule rule : rules) {
            ordered.add(rule.withOrder(order++));
        }

        List<JsonAutomationRuleStore.FileRule> oldRules = toFileRules(ordered, false);
        List<JsonAutomationRuleStore.FileRule> eventRules = toFileRules(ordered, true);

        List<JsonAutomationRuleStore.FileRule> currentOld = oldStore.allAsFileRules();
        List<JsonAutomationRuleStore.FileRule> currentEvent = eventStore.allAsFileRules();
        Map<String, JsonAutomationRuleStore.FileRule> currentOldById = byId(currentOld);
        Map<String, JsonAutomationRuleStore.FileRule> currentEventById = byId(currentEvent);

        // Ids present in both files but as two different rules: neither copy replaced the other.
        Set<String> collisionIds = new HashSet<>();
        for (Map.Entry<String, JsonAutomationRuleStore.FileRule> entry : currentOldById.entrySet()) {
            JsonAutomationRuleStore.FileRule other = currentEventById.get(entry.getKey());
            if (other != null && isCollision(entry.getValue(), other)) {
                collisionIds.add(entry.getKey());
            }
        }

        // Recompute 'replaces' for every rule that shares an id with the other file's current copy.
        // Only the old-file side of a collision is left out: old rules are read first, so their
        // raw copy really is the rule called x. The event-file side keeps replaces and stays in
        // movesToEvent, so an edit of x to player-dies that fails on the old file does not resurrect x.
        for (JsonAutomationRuleStore.FileRule rule : eventRules) {
            JsonAutomationRuleStore.FileRule other = currentOldById.get(rule.getId());
            if (other != null && !fingerprint(other).equals(fingerprint(rule))) {
                rule.setReplaces(fingerprint(other));
            } else {
                rule.setReplaces(null);
            }
        }
        for (JsonAutomationRuleStore.FileRule rule : oldRules) {
            JsonAutomationRuleStore.FileRule other = currentEventById.get(rule.getId());
            if (other != null
                    && !collisionIds.contains(rule.getId())
                    && !fingerprint(other).equals(fingerprint(rule))) {
                rule.setReplaces(fingerprint(other));
            } else {
                rule.setReplaces(null);
            }
        }

        List<JsonAutomationRuleStore.FileRule> movesToOld = rulesWithIdIn(oldRules, currentEvent); // event -> old
        List<JsonAutomationRuleStore.FileRule> movesToEvent = rulesWithIdIn(eventRules, currentOld); // old -> event
        // A colliding id stays where it is: neither copy replaced the other.
        movesToOld.removeIf(r -> collisionIds.contains(r.getId()));

        boolean ok;
        if (!movesToOld.isEmpty() && !movesToEvent.isEmpty()) {
            // Both directions at once. Bridge: event first gains the arriving rules and keeps the
            // leaving ones, then old gains the leaving and loses the arriving, then event finally
            // loses the leaving rules. No rule is ever in neither file.
            List<JsonAutomationRuleStore.FileRule> eventFirst = new ArrayList<>(eventRules);
            for (JsonAutomationRuleStore.FileRule rule : movesToOld) {
                if (!idIn(eventFirst, rule.getId())) {
                    eventFirst.add(rule);
                }
            }
            ok = eventStore.writeFileRules(eventFirst) && oldStore.writeFileRules(oldRules);
            if (ok) {
                List<JsonAutomationRuleStore.FileRule> eventLast = new ArrayList<>(eventRules);
                eventLast.removeIf(r -> idIn(movesToOld, r.getId()));
                ok = eventStore.writeFileRules(eventLast);
            }
        } else if (!movesToOld.isEmpty()) {
            // event -> old: old gains first, then event loses the leaving rules.
            ok = oldStore.writeFileRules(oldRules);
            if (ok) {
                List<JsonAutomationRuleStore.FileRule> eventLast = new ArrayList<>(eventRules);
                eventLast.removeIf(r -> idIn(movesToOld, r.getId()));
                ok = eventStore.writeFileRules(eventLast);
            }
        } else if (!movesToEvent.isEmpty()) {
            // old -> event: event gains first, then old loses the leaving rules.
            ok = eventStore.writeFileRules(eventRules);
            if (ok) {
                List<JsonAutomationRuleStore.FileRule> oldLast = new ArrayList<>(oldRules);
                oldLast.removeIf(r -> idIn(movesToEvent, r.getId()));
                ok = oldStore.writeFileRules(oldLast);
            }
        } else {
            // No rule changes file: rewrite each file only when its content or order changed.
            ok = true;
            if (!sameList(currentEvent, eventRules)) {
                ok = eventStore.writeFileRules(eventRules);
            }
            if (ok && !sameList(currentOld, oldRules)) {
                ok = oldStore.writeFileRules(oldRules);
            }
        }

        // Rebuild the cache from disk after every save, successful or not, so all() always
        // reflects what is persisted (a partly written move must not leave a stale cache).
        refresh();
        return ok;
    }

    private List<JsonAutomationRuleStore.FileRule> toFileRules(List<Rule> ordered, boolean eventTrigger) {
        List<JsonAutomationRuleStore.FileRule> out = new ArrayList<>();
        for (Rule rule : ordered) {
            if (isEventTrigger(rule.trigger()) == eventTrigger) {
                out.add(new JsonAutomationRuleStore.FileRule(rule));
            }
        }
        return out;
    }
}
