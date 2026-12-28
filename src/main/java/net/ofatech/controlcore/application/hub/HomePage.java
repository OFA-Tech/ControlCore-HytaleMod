package net.ofatech.controlcore.application.hub;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Stream;
import net.ofatech.controlcore.api.AddonTable;
import net.ofatech.controlcore.api.HubHomeApi;
import net.ofatech.controlcore.application.bans.BansService;
import net.ofatech.controlcore.application.clashes.ClashesService;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.settings.ModNames;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HomeCard;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.hub.Shortcut;
import net.ofatech.controlcore.domain.model.hub.Upcoming;
import net.ofatech.controlcore.domain.model.hub.WaitingItem;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.PlayerTuning;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/** The cards on Home, and under them the admins' shortcuts, what waits for an answer and the player's favourites. */
public final class HomePage implements HubHomeApi {

    private record Owner(String modId, String cardId) {}

    private record Added(String modId, HomeCard card, ModCode code) {}

    /**
     * Home for one player.
     *
     * @param onClick for what no extension put there
     */
    record Shown(List<HubElement> elements, Function<HubClick, HubReply> onClick, Map<String, String> places) {

        Shown(List<HubElement> elements, Function<HubClick, HubReply> onClick) {
            this(elements, onClick, Map.of());
        }
    }

    private final AddonTable<Added> table;
    private final ModNames modNames;
    private final Log log;
    private final Texts texts;
    private final BansService bans;
    private final WaitingService waiting;
    private final ShortcutService shortcuts;
    private final ShortcutEditor shortcutEditor;
    private final FavouriteService favourites;
    private final TrackingService tracking;
    private final UpcomingService upcoming;
    private static final int PEOPLE_SHOWN = 5;

    private final Players players;
    private final PlayerTuning tuning;
    private final Map<Owner, Subscription> registered = new ConcurrentHashMap<>();

    private final ActingPlayers acting;

    public HomePage(
            ClashesService clashes,
            ModNames modNames,
            Log log,
            Texts texts,
            BansService bans,
            WaitingService waiting,
            ShortcutService shortcuts,
            FavouriteService favourites,
            AdminCards adminCards,
            TrackingService tracking,
            UpcomingService upcoming,
            ActingPlayers acting,
            Players players,
            PlayerTuning tuning) {
        this.players = players;
        this.tuning = tuning;
        this.upcoming = upcoming;
        this.acting = acting;
        this.tracking = tracking;
        this.bans = bans;
        this.favourites = favourites;
        this.shortcuts = shortcuts;
        this.shortcutEditor = new ShortcutEditor(shortcuts, texts);
        this.table = clashes.table("controlcore:hub-home", Text.key("controlcore.hub.home.cards", "Cards on Home"));
        this.modNames = modNames;
        this.log = log;
        this.texts = texts;
        this.waiting = waiting;
        adminCards.all().forEach(card -> register("controlcore", 0, card));
    }

    @Override
    public HubHomeApi actingFor(PlayerId player) {
        return new ActingHome(this, acting.of(player));
    }

    @Override
    public Subscription register(String modId, int priority, HomeCard card) {
        String mod = folded(Guard.notBlank(modId, "modId"));
        String id = Guard.notNull(card, "card").id();
        Owner owner = new Owner(mod, id);
        ModCode code = new ModCode("Home card " + id, mod, modNames, log);
        Subscription put = table.put(modId, id, priority, new Added(mod, card, code));
        Subscription entry = () -> {
            code.stop();
            put.close();
        };
        registered.put(owner, entry);
        return () -> {
            registered.remove(owner, entry);
            entry.close();
        };
    }

    @Override
    public void unregister(String modId, String cardId) {
        Subscription entry = registered.remove(new Owner(folded(modId), folded(cardId)));
        if (entry != null) {
            entry.close();
        }
    }

    @Override
    public List<HomeCard> visibleTo(PlayerId player) {
        Guard.notNull(player, "player");
        return seenBy(player).map(Added::card).toList();
    }

    private Stream<Added> seenBy(PlayerId player) {
        return table.all().values().stream()
                .filter(added -> added.code()
                        .ask("visibleTo", () -> added.card().visibleTo().test(player))
                        .orElse(false))
                .sorted(Comparator.comparingInt((Added added) -> added.card().order())
                        .thenComparing(added -> added.card().id()));
    }

    FavouriteService favourites() {
        return favourites;
    }

    boolean showsHeads() {
        return bans.showHeads();
    }

    Map<String, Text> timesLeft(PlayerId player) {
        Map<String, Text> times = new HashMap<>();
        waiting.of(player).forEach(item -> waiting.timeLeft(item).ifPresent(left -> times.put(idOnPage(item), left)));
        return times;
    }

    int waitingFor(PlayerId player) {
        return waiting.of(player).size();
    }

    /** Two cards may use the same button id, so on the page a button's id has its card or item in front. */
    Shown read(PlayerId player, BooleanSupplier mayOpenWorld) {
        Map<String, Function<HubClick, HubReply>> actions = new HashMap<>();
        List<HubElement> elements = new ArrayList<>();
        List<Added> seen = seenBy(player).toList();
        Map<String, String> places = new HashMap<>();
        for (HomeCard.Place place : HomeCard.Place.values()) {
            int from = elements.size();
            addPlain(place, player, mayOpenWorld, actions, elements);
            String grid = place.name().toLowerCase(Locale.ROOT) + "-cards";
            addGrid(grid, Optional.of(place), seen, player, actions, elements);
            String name = place.name().charAt(0) + place.name().substring(1).toLowerCase(Locale.ROOT);
            mark(places, elements, from, name);
        }
        int beforeRest = elements.size();
        addGrid("cards", Optional.empty(), seen, player, actions, elements);
        mark(places, elements, beforeRest, "Cards");
        int from = elements.size();
        comingUp(player, actions).ifPresent(elements::add);
        mark(places, elements, from, "ComingUp");
        int tracked = elements.size();
        tracking.current(player).ifPresent(what -> {
            HubButton stop = HubButton.of("tracked/stop", Text.key("controlcore.hub.tracking.stop", "Stop tracking"));
            actions.put(stop.id(), click -> {
                tracking.stop(player);
                return HubReply.of(Text.key("controlcore.hub.tracking.stopped", "Stopped tracking."));
            });
            elements.add(HubElement.Heading.of(
                    "tracked-title", Text.key("controlcore.hub.tracking.title", "On your screen")));
            Card card = Card.of("tracked/goal", what.title(), what.line());
            elements.add(HubElement.CardGrid.of(
                    "tracked",
                    List.of(new Card(
                            card.id(),
                            card.title(),
                            card.corner(),
                            card.body(),
                            card.mark(),
                            card.state(),
                            card.accent(),
                            Optional.of(stop)))));
            what.progress()
                    .ifPresent(progress -> elements.add(HubElement.Progress.of(
                            "tracked/progress", Text.of(""), progress.done(), progress.total())));
        });
        mark(places, elements, tracked, "Tracked");
        int commandsFrom = elements.size();
        List<HubButton> commands = shortcuts.list(Optional.of(player)).stream()
                .map(shortcut -> draw(player, shortcut, actions))
                .toList();
        if (shortcuts.mayManage(Optional.of(player))) {
            elements.add(HubElement.Heading.of("shortcuts", Text.key("controlcore.hub.shortcuts", "Shortcuts")));
            if (!commands.isEmpty()) {
                elements.add(HubElement.Buttons.of("shortcut-buttons", commands.toArray(HubButton[]::new)));
            }
            elements.add(shortcutEditor.draw(player, actions));
        }
        mark(places, elements, commandsFrom, "Shortcuts");
        int waitingFrom = elements.size();
        List<WaitingItem> items = waiting.of(player);
        if (!items.isEmpty()) {
            elements.add(HubElement.Heading.of("waiting", Text.key("controlcore.hub.home.waiting", "Waiting for you")));
            items.forEach(item -> elements.addAll(draw(player, item, actions)));
        }
        mark(places, elements, waitingFrom, "Waiting");
        int favouritesFrom = elements.size();
        List<String> kept = favourites.of(player);
        if (!kept.isEmpty()) {
            elements.add(HubElement.Heading.of("favourites", Text.key("controlcore.hub.favourites", "Favourites")));
            kept.forEach(id -> elements.add(HubElement.SettingRow.of("favourite:" + id, id)));
        }
        mark(places, elements, favouritesFrom, "Favourites");
        if (elements.size() == beforeRest) {
            elements.add(HubElement.Empty.of(
                    "nothing", Text.key("controlcore.hub.home.empty", "Nothing here yet. The menu has your pages.")));
        }
        return new Shown(
                List.copyOf(elements),
                click -> Optional.ofNullable(actions.get(click.elementId()))
                        .map(action -> action.apply(click))
                        .orElseGet(HubReply::none),
                Map.copyOf(places));
    }

    private static void mark(Map<String, String> places, List<HubElement> elements, int from, String place) {
        elements.subList(from, elements.size()).forEach(element -> places.put(element.id(), place));
    }

    /** What ControlCore itself knows for a place; mods add their cards under it. */
    private void addPlain(
            HomeCard.Place place,
            PlayerId player,
            BooleanSupplier mayOpenWorld,
            Map<String, Function<HubClick, HubReply>> actions,
            List<HubElement> elements) {
        switch (place) {
            case YOU ->
                players.find(player).ifPresent(me -> {
                    elements.add(HubElement.Heading.of("you-title", Text.key("controlcore.hub.home.you", "You")));
                    elements.add(HubElement.Person.of("you", me, Text.of(me.name())));
                });
            case WHERE ->
                tuning.worldOf(player).ifPresent(world -> {
                    elements.add(HubElement.Heading.of(
                            "where-title", Text.key("controlcore.hub.home.where", "Where you are")));
                    elements.add(HubElement.Paragraph.of("where", Text.of(world)));
                    if (mayOpenWorld.getAsBoolean()) {
                        open(
                                "where-open",
                                Text.key("controlcore.hub.home.open_world", "Open World"),
                                ControlPanelTab.WORLD,
                                actions,
                                elements);
                    }
                });
            case PEOPLE -> {
                List<PlayerInfo> others = players.online().stream()
                        .filter(other -> !other.id().equals(player) && !players.hidden(player, other.id()))
                        .sorted(Comparator.comparing(PlayerInfo::name, String.CASE_INSENSITIVE_ORDER))
                        .toList();
                elements.add(HubElement.Heading.of("people", Text.key("controlcore.hub.home.people", "People")));
                others.stream()
                        .limit(PEOPLE_SHOWN)
                        .forEach(other -> elements.add(
                                HubElement.Person.of("person:" + other.id(), other, Text.of(other.name()))));
                if (others.isEmpty()) {
                    elements.add(HubElement.Paragraph.of(
                            "people-none", Text.key("controlcore.hub.home.alone", "Nobody else is online.")));
                } else if (others.size() > PEOPLE_SHOWN) {
                    elements.add(HubElement.Paragraph.of(
                            "people-more",
                            Text.key("controlcore.hub.home.people_more", "{count} more on the People page.")
                                    .with("count", others.size() - PEOPLE_SHOWN)));
                }
                open(
                        "people-open",
                        Text.key("controlcore.hub.home.open_people", "Open People"),
                        ControlPanelTab.PEOPLE,
                        actions,
                        elements);
            }
        }
    }

    private static void open(
            String id,
            Text label,
            ControlPanelTab page,
            Map<String, Function<HubClick, HubReply>> actions,
            List<HubElement> elements) {
        actions.put(id, click -> HubReply.none().opening(HubMenu.id(page)));
        elements.add(HubElement.Buttons.of(id, HubButton.of(id, label)));
    }

    private void addGrid(
            String id,
            Optional<HomeCard.Place> place,
            List<Added> seen,
            PlayerId player,
            Map<String, Function<HubClick, HubReply>> actions,
            List<HubElement> elements) {
        List<Card> cards = seen.stream()
                .filter(added -> added.card().place().equals(place))
                .map(added -> draw(player, added, actions))
                .toList();
        if (!cards.isEmpty()) {
            elements.add(HubElement.CardGrid.of(id, cards));
        }
    }

    /** The next three with their times, and the whole list behind it with a Track button on each row. */
    private Optional<HubElement> comingUp(PlayerId player, Map<String, Function<HubClick, HubReply>> actions) {
        List<Upcoming> entries = upcoming.of(player);
        if (entries.isEmpty()) {
            return Optional.empty();
        }
        Translator tr = texts.forPlayer(Optional.of(player));
        String soon = String.join(
                "\n",
                entries.stream().limit(3).map(entry -> upcoming.line(entry, tr)).toList());
        Optional<String> tracked = tracking.of(player);
        List<HubElement> rows = new ArrayList<>();
        for (Upcoming entry : entries) {
            String id = "upcoming:" + entry.id() + "/" + mark(entry);
            HubButton track = HubButton.of(id + "/track", Text.key("controlcore.hub.upcoming.track", "Track"));
            if (tracked.filter(entry.id()::equals).isPresent()) {
                track = track.unavailable(Text.key("controlcore.hub.upcoming.tracked", "You are tracking this."));
            }
            actions.put(track.id(), click -> {
                tracking.trackEntry(player, entry);
                return HubReply.of(Text.key("controlcore.hub.upcoming.tracking", "Tracking it on your screen."));
            });
            rows.add(Card.of(id, Text.of(upcoming.title(entry, tr)), Text.of(""))
                    .withCorner(upcoming.in(entry))
                    .withButton(track));
        }
        Card card = Card.of("upcoming/list", Text.key("controlcore.hub.upcoming.title", "Coming up"), Text.of(soon));
        return Optional.of(HubElement.CardGrid.of("upcoming", List.of(card)).withDetails(Map.of(card.id(), rows)));
    }

    private Card draw(PlayerId player, Added added, Map<String, Function<HubClick, HubReply>> actions) {
        String id = added.card().id();
        Card card = added.code()
                .ask("card", () -> added.card().card().apply(player))
                .orElseGet(() ->
                        Card.of(id, modNames.of(added.modId()), added.code().problem()));
        Optional<HubButton> button = card.button().map(own -> {
            String onPage = id + "/" + own.id();
            actions.put(onPage, click -> press(added, new HubClick(player, click.pageId(), own.id(), click.value())));
            return new HubButton(onPage, own.label(), own.unavailable(), own.danger());
        });
        return new Card(id, card.title(), card.corner(), card.body(), card.mark(), card.state(), card.accent(), button);
    }

    private static HubReply press(Added added, HubClick click) {
        HubLater.handed(click);
        return added.code()
                .ask("onClick", () -> added.card().onClick().apply(click))
                .orElseGet(() -> HubReply.refused(added.code().problem()));
    }

    private HubButton draw(PlayerId player, Shortcut shortcut, Map<String, Function<HubClick, HubReply>> actions) {
        String id = "shortcut:" + shortcut.name() + "/" + mark(shortcut);
        actions.put(
                id,
                click -> reply(
                        texts,
                        player,
                        shortcuts.run(player, shortcut),
                        Text.key("controlcore.hub.shortcut.ran", "Sent /{command}.")
                                .with("command", shortcut.command())));
        HubButton button = HubButton.of(id, Text.of(shortcut.name()));
        return shortcut.confirm() ? button.dangerous() : button;
    }

    private List<HubElement> draw(
            PlayerId player, WaitingItem item, Map<String, Function<HubClick, HubReply>> actions) {
        String id = idOnPage(item);
        List<HubButton> answers = new ArrayList<>();
        item.answers().forEach((answer, label) -> {
            String onPage = id + "/" + answer;
            answers.add(HubButton.of(onPage, label));
            actions.put(
                    onPage,
                    click -> reply(
                            texts,
                            player,
                            waiting.answer(player, item, answer),
                            Text.key("controlcore.hub.waiting.answered", "Your answer was sent.")));
        });
        List<HubElement> elements = new ArrayList<>();
        elements.add(Card.of(id, item.title(), item.body())
                .withMark(HubElement.Mark.PLAIN, waiting.timeLeft(item).orElse(Text.of(""))));
        waiting.timeBar(id + "//time", item).ifPresent(elements::add);
        item.from()
                .ifPresent(sender ->
                        elements.add(HubElement.Person.of(id + "//from", sender, WaitingService.sentBy(sender))));
        if (!answers.isEmpty()) {
            elements.add(HubElement.Buttons.of(id + "/", answers.toArray(HubButton[]::new)));
        }
        return elements;
    }

    private static String idOnPage(WaitingItem item) {
        return "waiting:" + item.id() + "/" + mark(item);
    }

    /** In the id of a button, so that a press on what has changed since it was drawn finds nothing. */
    static String mark(Object drawn) {
        return UUID.nameUUIDFromBytes(drawn.toString().getBytes(StandardCharsets.UTF_8))
                .toString();
    }

    static HubReply reply(Texts texts, PlayerId player, Result<Void> result, Text done) {
        return result.fold(
                nothing -> HubReply.of(done),
                error -> HubReply.refused(
                        Text.of(texts.forPlayer(Optional.of(player)).error(error))));
    }

    static Result<Void> gone() {
        return Result.failure(
                Error.conflict("Hub.Gone", Text.key("controlcore.hub.gone", "That is no longer available.")));
    }

    private static String folded(String id) {
        return id.strip().toLowerCase(Locale.ROOT);
    }
}
