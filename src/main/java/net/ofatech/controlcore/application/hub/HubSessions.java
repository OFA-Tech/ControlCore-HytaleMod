package net.ofatech.controlcore.application.hub;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.ofatech.controlcore.application.avatar.AvatarService;
import net.ofatech.controlcore.application.claims.ClaimDesk;
import net.ofatech.controlcore.application.frequencies.FrequencyService;
import net.ofatech.controlcore.application.guide.GuideService;
import net.ofatech.controlcore.application.players.MessageService;
import net.ofatech.controlcore.application.players.ModerationService;
import net.ofatech.controlcore.application.players.TeleportRequestService;
import net.ofatech.controlcore.application.world.SpawnService;
import net.ofatech.controlcore.application.world.TimeService;
import net.ofatech.controlcore.application.world.WarpService;
import net.ofatech.controlcore.application.world.WeatherService;
import net.ofatech.controlcore.domain.event.HubPageClosed;
import net.ofatech.controlcore.domain.event.HubPageOpened;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.settings.SettingsEditor;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.capability.ControlPanelView;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.game.Messenger;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.system.Log;

/** Which page each player has open, and the one they used last. */
public final class HubSessions {

    private static final String LAST_PAGE = "hub:last-page";

    private record Shown(ControlPanelView.Listener panel, String page) {}

    private final EventPublisher publisher;
    private final PlayerData data;
    private final HubPages pages;
    private final HomePage home;
    private final ProfileFactsService profiles;
    private final ClaimDesk desk;
    private final FrequencyService frequencies;
    private final MessageService messages;
    private final ModerationService moderation;
    private final TeleportRequestService teleports;
    private final Players players;
    private final WarpService warps;
    private final SpawnService spawn;
    private final TimeService time;
    private final WeatherService weather;
    private final Messenger messenger;
    private final GuideService guide;
    private final Log log;
    private final AvatarService avatars;
    private final Map<PlayerId, Shown> open = new HashMap<>();

    public HubSessions(
            EventPublisher publisher,
            PlayerData data,
            HubPages pages,
            HomePage home,
            ProfileFactsService profiles,
            ClaimDesk desk,
            FrequencyService frequencies,
            MessageService messages,
            ModerationService moderation,
            TeleportRequestService teleports,
            Players players,
            WarpService warps,
            SpawnService spawn,
            TimeService time,
            WeatherService weather,
            Messenger messenger,
            GuideService guide,
            Log log,
            AvatarService avatars) {
        this.avatars = avatars;
        this.guide = guide;
        this.weather = weather;
        this.warps = warps;
        this.spawn = spawn;
        this.time = time;
        this.messenger = messenger;
        this.log = log;
        this.messages = messages;
        this.moderation = moderation;
        this.teleports = teleports;
        this.players = players;
        this.desk = desk;
        this.frequencies = frequencies;
        this.profiles = profiles;
        this.home = home;
        this.pages = pages;
        this.publisher = publisher;
        this.data = data;
    }

    /** Whether there is a Guide to open: at least one chapter that is listed. */
    public boolean showsGuide() {
        return !guide.chapters().isEmpty();
    }

    public synchronized Optional<String> openPage(PlayerId player) {
        return Optional.ofNullable(open.get(player)).map(Shown::page);
    }

    public Optional<String> lastPage(PlayerId player) {
        return data.get(player, LAST_PAGE);
    }

    /** The pages of mods for one panel that is about to open. */
    public HubView start(
            PlayerId player,
            Predicate<ControlPanelTab> mayOpen,
            SettingsEditor settings,
            Translator tr,
            Consumer<PlayerId> redraw,
            Optional<String> readEntry) {
        GuidePage reader = new GuidePage(player, guide, redraw, tr);
        readEntry.ifPresent(reader::show);
        return new HubSession(
                player,
                pages,
                home,
                profiles,
                avatars,
                new LandPage(player, desk, frequencies, tr),
                new PeoplePage(player, messages, moderation.actingFor(player), teleports, players, tr),
                new WorldPage(player, warps, spawn, time, weather, messenger, log, tr),
                reader,
                mayOpen,
                settings,
                tr,
                publisher);
    }

    /**
     * Follows one panel. It may close and be shown again, as key detection does.
     *
     * @param modPage the page that is open inside the Mod Hub
     */
    public ControlPanelView.Listener follow(PlayerId player, Supplier<String> modPage) {
        return new ControlPanelView.Listener() {
            @Override
            public void shown(ControlPanelTab tab) {
                String inside = tab == ControlPanelTab.MOD_HUB ? modPage.get() : "";
                show(player, new Shown(this, inside.isEmpty() ? HubMenu.id(tab) : inside));
            }

            @Override
            public void closed() {
                // A panel that was replaced may close after the new one was shown.
                end(player, this);
            }
        };
    }

    public void forget(PlayerId player) {
        end(player, null);
        pages.later().forget(player);
    }

    private void show(PlayerId player, Shown now) {
        Shown before;
        synchronized (this) {
            before = open.put(player, now);
        }
        pages.later().showing(player, now.page());
        if (before != null && before.page().equals(now.page())) {
            return;
        }
        data.put(player, LAST_PAGE, now.page());
        if (before != null) {
            publisher.publish(new HubPageClosed(player, before.page()));
        }
        publisher.publish(new HubPageOpened(player, now.page()));
    }

    private void end(PlayerId player, ControlPanelView.Listener panel) {
        Shown before;
        synchronized (this) {
            before = open.get(player);
            if (before == null || (panel != null && before.panel() != panel)) {
                return;
            }
            open.remove(player);
        }
        pages.later().showing(player, "");
        publisher.publish(new HubPageClosed(player, before.page()));
    }
}
