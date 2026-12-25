package net.ofatech.controlcore.application.hub;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import net.ofatech.controlcore.application.world.WarpService;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.Messenger;
import net.ofatech.controlcore.domain.ports.game.Warps;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Hytale's own warps, spawn, time and weather for one open panel. Nothing is kept here: Hytale holds the data and
 * decides, through its commands' permissions, who may. Only the warps are on it so far.
 */
final class WorldPage {

    private static final int NAME_LENGTH = WarpService.MAX_NAME;
    private static final int SEARCH_LENGTH = 40;
    private static final int MOST = 30;

    private final PlayerId player;
    private final WarpService warps;
    private final Messenger messenger;
    private final Log log;
    private final Translator tr;
    private String search = "";
    private String warpName = "";

    WorldPage(PlayerId player, WarpService warps, Messenger messenger, Log log, Translator tr) {
        this.player = player;
        this.warps = warps;
        this.messenger = messenger;
        this.log = log;
        this.tr = tr;
    }

    /** Whether Hytale lets this player use at least one of its warp commands. Asked every time. */
    boolean mayOpen() {
        return warps.mayOpen(Optional.of(player));
    }

    HomePage.Shown read() {
        Map<String, Function<HubClick, HubReply>> actions = new HashMap<>();
        List<HubElement> elements = new ArrayList<>();
        Optional<PlayerId> who = Optional.of(player);
        elements.add(HubElement.Heading.of("warps", Text.key("controlcore.world.warps", "Warps")));
        boolean list = warps.mayList(who);
        boolean go = warps.mayGo(who);
        boolean remove = warps.mayRemove(who);
        List<Warps.Warp> all = warps.list(who);
        if (list) {
            elements.add(HubElement.Field.of(
                    "warp-search", Text.key("controlcore.world.search", "Search by name"), search, SEARCH_LENGTH));
            actions.put("warp-search", click -> {
                search = click.value().orElse("").strip();
                return HubReply.none();
            });
            String wanted = search.toLowerCase(Locale.ROOT);
            List<Warps.Warp> shown = all.stream()
                    .filter(warp -> warp.id().toLowerCase(Locale.ROOT).contains(wanted))
                    .toList();
            if (shown.isEmpty()) {
                elements.add(HubElement.Empty.of("warps-none", Text.key("controlcore.world.none", "No warps.")));
            } else {
                if (shown.size() > MOST) {
                    elements.add(HubElement.Paragraph.of(
                            "warps-more",
                            Text.key("controlcore.world.more", "Showing {shown} of {all}. Search to find the others.")
                                    .with("shown", MOST)
                                    .with("all", shown.size())));
                }
                elements.add(grid(shown.subList(0, Math.min(MOST, shown.size())), go, remove, actions));
            }
        }
        if (warps.maySet(who)) {
            setHere(elements, actions, all);
        }
        return new HomePage.Shown(
                List.copyOf(elements),
                click -> Optional.ofNullable(actions.get(click.elementId()))
                        .map(action -> action.apply(click))
                        .orElseGet(HubReply::none));
    }

    private CardGrid grid(
            List<Warps.Warp> shown, boolean go, boolean remove, Map<String, Function<HubClick, HubReply>> actions) {
        List<Card> cards = new ArrayList<>();
        Map<String, List<HubElement>> details = new LinkedHashMap<>();
        for (Warps.Warp warp : shown) {
            String id = "warp:" + warp.id();
            cards.add(Card.of(id, Text.of(warp.id()), Text.of(warp.where())));
            List<HubElement> about = new ArrayList<>();
            about.add(HubElement.Heading.of("name:" + id, Text.of(warp.id())));
            about.add(HubElement.Fact.of(
                    "where:" + id, Text.key("controlcore.world.where", "Where"), Text.of(warp.where())));
            about.add(HubElement.Fact.of(
                    "creator:" + id, Text.key("controlcore.world.creator", "Set by"), Text.of(warp.creator())));
            List<HubButton> buttons = new ArrayList<>();
            if (go) {
                buttons.add(HubButton.of("go:" + warp.id(), Text.key("controlcore.world.go", "Go")));
                actions.put(
                        "go:" + warp.id(),
                        click -> later(warps.go(Optional.of(player), player, warp.id()), "controlcore.world.went"));
            }
            if (remove) {
                buttons.add(HubButton.of("remove:" + warp.id(), Text.key("controlcore.world.remove", "Remove"))
                        .dangerous());
                actions.put(
                        "remove:" + warp.id(),
                        click -> later(warps.remove(Optional.of(player), warp.id()), "controlcore.world.removed"));
            }
            if (!buttons.isEmpty()) {
                about.add(HubElement.Buttons.of("buttons:" + id, buttons.toArray(HubButton[]::new)));
            }
            details.put(id, about);
        }
        return CardGrid.of("warp-list", cards).withDetails(details);
    }

    private void setHere(
            List<HubElement> elements, Map<String, Function<HubClick, HubReply>> actions, List<Warps.Warp> all) {
        elements.add(HubElement.Field.of(
                "warp-name", Text.key("controlcore.world.name", "Name of the new warp"), warpName, NAME_LENGTH));
        actions.put("warp-name", click -> {
            warpName = click.value().orElse("").strip();
            return HubReply.none();
        });
        // Setting a name that is taken overwrites without asking in Hytale's call, so the button asks first.
        Optional<Warps.Warp> taken = all.stream()
                .filter(warp -> warp.id().equalsIgnoreCase(warpName))
                .findFirst();
        // A separate id, so a press on Set here can never count as the second press of a replace.
        String button = taken.isPresent() ? "warp-replace" : "warp-set";
        HubButton set = taken.isPresent()
                ? HubButton.of(
                                button,
                                Text.key("controlcore.world.replace", "Replace the warp {warp} with here")
                                        .with("warp", taken.get().id()))
                        .dangerous()
                : HubButton.of(button, Text.key("controlcore.world.set", "Set here"));
        elements.add(HubElement.Buttons.of("warp-set-row", set));
        boolean replace = taken.isPresent();
        actions.put(button, click -> {
            if (warpName.isBlank()) {
                return HubReply.of(Text.of(tr.t("controlcore.world.name_first")));
            }
            return later(warps.set(Optional.of(player), player, warpName, replace), "controlcore.world.was_set");
        });
    }

    /** Waits for no one: what the server did not answer at once goes to the player's chat. */
    private HubReply later(CompletableFuture<Result<String>> started, String done) {
        CompletableFuture<Result<String>> work = started.exceptionally(failure -> {
            log.error("A warp action failed", Failures.withoutText(failure));
            return Result.failure(net.ofatech.controlcore.domain.result.Error.failure(
                    "Warps.Failed",
                    Text.key("controlcore.errors.warps.failed", "That didn't work. The server log has the details.")));
        });
        if (work.isDone()) {
            return HubReply.of(Text.of(said(work.join(), done)));
        }
        work.thenAccept(result -> messenger.send(player, said(result, done)));
        return HubReply.none();
    }

    private String said(Result<String> result, String key) {
        return result.fold(warp -> tr.t(key, "warp", warp), tr::error);
    }
}
