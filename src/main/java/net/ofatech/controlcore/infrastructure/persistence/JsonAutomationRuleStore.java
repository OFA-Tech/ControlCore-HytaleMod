package net.ofatech.controlcore.infrastructure.persistence;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.automation.ActionKind;
import net.ofatech.controlcore.domain.model.automation.ConditionKind;
import net.ofatech.controlcore.domain.model.automation.Rule;
import net.ofatech.controlcore.domain.model.automation.Trigger;
import net.ofatech.controlcore.domain.ports.config.AutomationRuleStore;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class JsonAutomationRuleStore implements AutomationRuleStore, OwnFile {

    private final JsonFile file;
    private final Log log;
    private List<Rule> cached;

    public JsonAutomationRuleStore(Path file, Log log) {
        this.file = new JsonFile(file, log, "automation rules");
        this.log = log;
    }

    @Override
    public Optional<OwnFiles.Problem> problem() {
        return file.problem();
    }

    @Override
    public synchronized List<Rule> all() {
        if (cached == null) {
            cached = toRules(readAsFileRules());
        }
        return cached;
    }

    /** Reads the stored file form, preserving the {@link FileRule#replaces} fingerprint. */
    public synchronized List<FileRule> allAsFileRules() {
        return readAsFileRules();
    }

    private List<FileRule> readAsFileRules() {
        List<FileRule> rules = new ArrayList<>();
        for (FileRule rule : file.<FileRule[]>read(FileRule[].class).orElse(new FileRule[0])) {
            if (rule != null) {
                rules.add(rule);
            }
        }
        return rules;
    }

    /**
     * Writes the given file form directly. The caller is responsible for the order and for any
     * {@link FileRule#replaces} fingerprint that disambiguates a rule moved between the two rule files.
     */
    public synchronized boolean writeFileRules(List<FileRule> rules) {
        if (!file.write(rules.toArray(new FileRule[0]), FileRule[].class)) {
            return false;
        }
        cached = toRules(rules);
        return true;
    }

    @Override
    public synchronized boolean saveAll(List<Rule> rules) {
        List<FileRule> form = new ArrayList<>();
        for (Rule rule : rules) {
            form.add(new FileRule(rule));
        }
        return writeFileRules(form);
    }

    /** Converts file form back to domain rules (replaces is a store-level concern, not domain). */
    private static List<Rule> toRules(List<FileRule> rules) {
        List<Rule> out = new ArrayList<>();
        for (FileRule rule : rules) {
            Optional<Rule> parsed = rule == null ? Optional.empty() : rule.toRule();
            parsed.ifPresent(out::add);
        }
        return out;
    }

    private List<Rule> read() {
        List<Rule> rules = new ArrayList<>();
        for (FileRule rule : file.<FileRule[]>read(FileRule[].class).orElse(new FileRule[0])) {
            Optional<Rule> parsed = rule == null ? Optional.empty() : rule.toRule();
            if (parsed.isPresent()) {
                rules.add(parsed.get());
            } else {
                log.warn("Skipping an automation rule in " + file.path() + " that could not be read");
            }
        }
        return rules;
    }

    /** One rule as stored on disk. {@code replaces} holds the content fingerprint of the copy this
     * rule replaced in the other rule file, so a crash between the two file writes can still tell
     * which copy is newest. */
    public static final class FileRule {
        private String id;
        private String name;
        private boolean enabled;
        private String trigger;
        private String triggerValue;
        private List<FilePart> conditions;
        private List<FilePart> actions;
        private int cooldownSeconds;
        private long order;
        /** Fingerprint of the other file's copy that this rule replaced, or null. */
        private String replaces;

        public FileRule() {}

        public FileRule(Rule rule) {
            this.id = rule.id();
            this.name = rule.name();
            this.enabled = rule.enabled();
            this.trigger = rule.trigger().id();
            this.triggerValue = rule.triggerValue();
            this.conditions = new ArrayList<>();
            for (Rule.Condition condition : rule.conditions()) {
                this.conditions.add(new FilePart(condition.kind().id(), condition.value()));
            }
            this.actions = new ArrayList<>();
            for (Rule.Action action : rule.actions()) {
                this.actions.add(new FilePart(action.kind().id(), action.value()));
            }
            this.cooldownSeconds = rule.cooldownSeconds();
            this.order = rule.order();
        }

        public String getId() {
            return id;
        }

        public void setId(String id) {
            this.id = id;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getTrigger() {
            return trigger;
        }

        public void setTrigger(String trigger) {
            this.trigger = trigger;
        }

        public String getTriggerValue() {
            return triggerValue;
        }

        public void setTriggerValue(String triggerValue) {
            this.triggerValue = triggerValue;
        }

        public List<FilePart> getConditions() {
            return conditions;
        }

        public void setConditions(List<FilePart> conditions) {
            this.conditions = conditions;
        }

        public List<FilePart> getActions() {
            return actions;
        }

        public void setActions(List<FilePart> actions) {
            this.actions = actions;
        }

        public int getCooldownSeconds() {
            return cooldownSeconds;
        }

        public void setCooldownSeconds(int cooldownSeconds) {
            this.cooldownSeconds = cooldownSeconds;
        }

        public long getOrder() {
            return order;
        }

        public void setOrder(long order) {
            this.order = order;
        }

        public String getReplaces() {
            return replaces;
        }

        public void setReplaces(String replaces) {
            this.replaces = replaces;
        }

        Optional<Rule> toRule() {
            try {
                Optional<Trigger> parsed = Trigger.of(trigger);
                if (id == null || id.isBlank() || name == null || name.isBlank() || parsed.isEmpty()) {
                    return Optional.empty();
                }
                List<Rule.Condition> conditionList = new ArrayList<>();
                for (FilePart part : conditions == null ? List.<FilePart>of() : conditions) {
                    Optional<ConditionKind> kind = part == null ? Optional.empty() : ConditionKind.of(part.kind);
                    if (kind.isEmpty()) {
                        return Optional.empty();
                    }
                    conditionList.add(new Rule.Condition(kind.get(), part.value));
                }
                List<Rule.Action> actionList = new ArrayList<>();
                for (FilePart part : actions == null ? List.<FilePart>of() : actions) {
                    Optional<ActionKind> kind = part == null ? Optional.empty() : ActionKind.of(part.kind);
                    if (kind.isEmpty()) {
                        return Optional.empty();
                    }
                    actionList.add(new Rule.Action(kind.get(), part.value));
                }
                return Optional.of(new Rule(
                        id,
                        name,
                        enabled,
                        parsed.get(),
                        triggerValue,
                        conditionList,
                        actionList,
                        Math.max(0, cooldownSeconds),
                        order));
            } catch (Exception e) {
                return Optional.empty();
            }
        }
    }

    public static final class FilePart {
        private String kind;
        private String value;

        public FilePart() {}

        public FilePart(String kind, String value) {
            this.kind = kind;
            this.value = value;
        }

        public String getKind() {
            return kind;
        }

        public void setKind(String kind) {
            this.kind = kind;
        }

        public String getValue() {
            return value;
        }

        public void setValue(String value) {
            this.value = value;
        }
    }
}
