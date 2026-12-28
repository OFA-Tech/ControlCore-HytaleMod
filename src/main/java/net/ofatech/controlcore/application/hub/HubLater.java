package net.ofatech.controlcore.application.hub;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.capability.ControlPanelView;
import net.ofatech.controlcore.domain.ports.game.Messenger;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.system.Log;

/**
 * Clicks that are answered later. A mod's stage may complete on any thread: nothing here touches a page, it only
 * keeps the answer and asks for a redraw, which the view does on the player's world thread.
 */
public final class HubLater {

    static final Duration LIMIT = Duration.ofSeconds(30);

    /** What one running click handler asked for. */
    static final class Call {
        private HubClick click;
        private ModCode code;
        private CompletionStage<HubReply> answer;
        private boolean failed;
    }

    private record Key(PlayerId player, String page, String element) {}

    /** {@code joined} changes when the player leaves, so an old answer is told apart from a new one. */
    private record Waiting(Key key, ModCode code, Translator tr, String notice, Object joined) {}

    private record Answer(Waiting entry, HubReply reply) {}

    private record Late(String page, List<Answer> answers) {}

    private static final ThreadLocal<Call> CALL = new ThreadLocal<>();

    private final Scheduler scheduler;
    private final Messenger messenger;
    private final ControlPanelView view;
    private final Log log;
    private final Map<Key, Waiting> waiting = new ConcurrentHashMap<>();
    private final Map<PlayerId, String> showing = new ConcurrentHashMap<>();
    private final Map<PlayerId, Late> late = new ConcurrentHashMap<>();
    private final Map<PlayerId, Object> joined = new ConcurrentHashMap<>();

    public HubLater(Scheduler scheduler, Messenger messenger, ControlPanelView view, Log log) {
        this.scheduler = scheduler;
        this.messenger = messenger;
        this.view = view;
        this.log = log;
    }

    /** Called by the handler, through the API. */
    void later(HubClick click, CompletionStage<HubReply> answer) {
        Call call = CALL.get();
        if (call == null || call.click != click || answer == null) {
            refuse("it needs the click the handler was given, during that call, and an answer");
        } else if (call.answer != null) {
            refuse("this click already has an answer coming");
        } else {
            call.answer = answer;
        }
    }

    void refuse(String why) {
        log.error("A mod's hub().later was refused: " + why, new IllegalStateException(why));
    }

    static Call begin(HubClick click) {
        Call call = new Call();
        call.click = click;
        CALL.set(call);
        return call;
    }

    static void end() {
        CALL.remove();
    }

    /** ControlCore gave the handler its own copy of the click. */
    static void handed(HubClick copy) {
        Call call = CALL.get();
        if (call != null) {
            call.click = copy;
        }
    }

    static void running(ModCode code) {
        Call call = CALL.get();
        if (call != null) {
            call.code = code;
        }
    }

    static void handlerFailed() {
        Call call = CALL.get();
        if (call != null) {
            call.failed = true;
        }
    }

    /** Starts waiting, if the handler asked to and did not fail. Gives the notice to show while waiting. */
    Optional<String> await(Call call, String page, String element, Translator tr, HubReply reply) {
        if (call.answer == null || call.failed || call.code == null) {
            return Optional.empty();
        }
        PlayerId player = call.click.player();
        String text = tr.translate(reply.notice());
        Waiting entry = new Waiting(
                new Key(player, page, element),
                call.code,
                tr,
                text.isEmpty() ? tr.t("controlcore.hub.working") : text,
                joined.computeIfAbsent(player, id -> new Object()));
        waiting.put(entry.key(), entry);
        scheduler.runLater(LIMIT, () -> {
            if (waiting.remove(entry.key(), entry)) {
                deliver(
                        entry,
                        HubReply.refused(
                                Text.key("controlcore.hub.no_answer", "No answer yet. Check before you try again.")));
            }
        });
        call.answer.whenComplete((answered, error) -> {
            waiting.remove(entry.key(), entry);
            if (error != null || answered == null) {
                entry.code().failed(error != null ? error : new NullPointerException("onClick"));
                deliver(entry, HubReply.refused(entry.code().problem()));
            } else {
                deliver(entry, answered);
            }
        });
        return Optional.of(entry.notice());
    }

    private void deliver(Waiting entry, HubReply reply) {
        PlayerId player = entry.key().player();
        if (entry.code().isStopped() || joined.get(player) != entry.joined()) {
            return;
        }
        if (isShowing(player, entry.key().page())) {
            late.compute(player, (id, held) -> {
                List<Answer> answers = new ArrayList<>(held == null ? List.of() : held.answers());
                answers.add(new Answer(entry, reply));
                return new Late(entry.key().page(), answers);
            });
            view.refresh(player);
            return;
        }
        chat(entry, reply);
    }

    private void chat(Waiting entry, HubReply reply) {
        PlayerId player = entry.key().player();
        String notice = entry.tr().translate(reply.notice());
        if (!notice.isEmpty()) {
            messenger.send(player, notice);
        }
    }

    private boolean isShowing(PlayerId player, String page) {
        String shown = showing.getOrDefault(player, "");
        // A profile is shown inside the Players tab.
        return shown.equals(page)
                || HubMenu.profileOf(page).isPresent() && shown.equals(HubMenu.id(ControlPanelTab.PLAYERS));
    }

    boolean isWaiting(PlayerId player, String page, String element) {
        Waiting entry = waiting.get(new Key(player, page, element));
        return entry != null && !entry.code().isStopped();
    }

    Optional<String> waitingNotice(PlayerId player, String page) {
        return waiting.values().stream()
                .filter(entry -> entry.key().player().equals(player)
                        && entry.key().page().equals(page)
                        && !entry.code().isStopped())
                .map(Waiting::notice)
                .findFirst();
    }

    /** The answers for the page about to be drawn, oldest first, once. */
    List<Map.Entry<String, HubReply>> take(PlayerId player, String page) {
        Late held = late.get(player);
        return held != null && held.page().equals(page) && late.remove(player, held)
                ? held.answers().stream()
                        .map(answer -> Map.entry(answer.entry().key().element(), answer.reply()))
                        .toList()
                : List.of();
    }

    /** The page the player has in front of them; empty when the panel is closed. */
    public void showing(PlayerId player, String page) {
        showing.put(player, page);
        Late held = late.get(player);
        if (held != null && !isShowing(player, held.page()) && late.remove(player, held)) {
            held.answers().forEach(answer -> chat(answer.entry(), answer.reply()));
        }
    }

    void forget(PlayerId player) {
        joined.remove(player);
        showing.remove(player);
        late.remove(player);
        waiting.keySet().removeIf(key -> key.player().equals(player));
    }
}
