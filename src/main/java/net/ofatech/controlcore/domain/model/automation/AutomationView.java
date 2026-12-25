package net.ofatech.controlcore.domain.model.automation;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.result.Result;

public interface AutomationView {

    record Entry(String id, String name, boolean enabled, String summary, String lastRun) {}

    record Step(String kind, String value) {}

    record Form(
            String name,
            String trigger,
            String triggerValue,
            String condition,
            String conditionValue,
            List<Step> actions,
            String cooldown) {

        public Form {
            actions = List.copyOf(actions);
        }
    }

    record Choice(String id, String label) {}

    record Notice(String target, String kind, String style, String seconds, String text) {}

    List<Entry> list();

    boolean globallyOn();

    Optional<Form> form(String id);

    default Result<String> save(Optional<String> editing, Form form) {
        return save(editing, form, Optional.empty());
    }

    Result<String> save(Optional<String> editing, Form form, Optional<Boolean> enabled);

    List<String> modOffers();

    Result<String> toggle(String id);

    Result<String> test(String id);

    Result<String> remove(String id);

    String hint(String kind, String value);

    List<Choice> noticeTargets();

    Result<String> send(Notice notice);
}
