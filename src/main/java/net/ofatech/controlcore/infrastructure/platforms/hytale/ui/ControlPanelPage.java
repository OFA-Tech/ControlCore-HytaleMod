package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.packets.interface_.CustomPage;
import com.hypixel.hytale.protocol.packets.interface_.CustomPageLifetime;
import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.pages.CustomUIPage;
import com.hypixel.hytale.server.core.entity.entities.player.pages.InteractiveCustomUIPage;
import com.hypixel.hytale.server.core.ui.Anchor;
import com.hypixel.hytale.server.core.ui.Value;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import javax.annotation.Nonnull;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.application.hub.HubMenu;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.ControlPanelContent;
import net.ofatech.controlcore.domain.model.ControlPanelRequest;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.keys.GameActionMode;
import net.ofatech.controlcore.domain.model.mods.ModsView;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingSnapshot;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.capability.ControlPanelView;
import net.ofatech.controlcore.domain.ports.game.KeyDetection;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.infrastructure.platforms.hytale.OnceLater;
import net.ofatech.controlcore.infrastructure.platforms.hytale.WorldTasks;
import net.ofatech.controlcore.infrastructure.platforms.hytale.mapping.Messages;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;

final class ControlPanelPage extends InteractiveCustomUIPage<PanelAction> {

    static final String LAYOUT = "ControlPanel.ui";

    private static final String CLOSE = "Close";
    private static final String EXTRAS = "HubExtras";
    private static final long PLAYERS_REFRESH_DELAY_MILLIS = 750;

    private final Look look;
    private final ControlPanelView.Listener listener;
    private final Log log;
    private final Translator tr;
    private final List<PanelTab> tabs;
    private final Map<PanelSection, SettingsSection> sections = new EnumMap<>(PanelSection.class);
    private final Map<PanelSection, SectionState> states = new EnumMap<>(PanelSection.class);
    private final List<Subscription> subscriptions = new CopyOnWriteArrayList<>();
    private final ModsTab modsTab;
    private final Optional<KeyBindForm> bindForm;
    private final Optional<PermissionsTab> permissionsTab;
    private final Optional<HistoryTab> historyTab;
    private final Optional<SnapshotsTab> snapshotsTab;
    private final Optional<ProfilesTab> profilesTab;
    private final Optional<HealthTab> healthTab;
    private final Optional<AutomationTab> automationTab;
    private final Optional<PlayersTab> playersTab;
    private final Optional<BackupsTab> backupsTab;
    private final RestartControls restart;
    private final HealthMaintenance maintenance;
    private final HubView hub;
    private final HubPageTab hubTab;
    private final SettingRowEditor rows;
    private final SectionSearch search;
    private final KeymapTools keys;
    private final ServerScope scope;
    private final PanelKeyDetect keyDetect;
    private final PlayerId viewerId;
    private final String viewerName;
    private final BooleanSupplier stillAdmin;
    private final OnceLater playersRefresh = new OnceLater();
    private final HistoryModes modes;
    private final PanelMenu menu;
    private final PanelHelp help;
    private PanelTab selected;
    private boolean replied;
    private boolean playersStale;
    private boolean dismissed;

    ControlPanelPage(
            Look look,
            PlayerRef player,
            ControlPanelRequest request,
            ControlPanelContent content,
            ControlPanelTab startTab,
            ControlPanelView.Listener listener,
            Log log) {
        super(player, CustomPageLifetime.CanDismiss, PanelAction.CODEC);
        this.look = look;
        this.listener = listener;
        this.log = log;
        this.tr = content.translator();
        Hooks hooks = new Hooks();
        this.modsTab = new ModsTab(look, content.mods(), tr, hooks);
        ControlPanelRequest shownSections = request.isEmpty() ? ControlPanelRequest.PLAYER_PREFERENCES : request;
        boolean manageKeys = content.manageKeys() && shownSections.includeRegisteredActions();
        this.bindForm = manageKeys
                ? Optional.of(new KeyBindForm(content.customKeyBinds(), tr, hooks, content.keyDetection()::allKeys))
                : Optional.empty();
        this.permissionsTab = shownSections.includeServerSettings()
                ? content.permissions().map(view -> new PermissionsTab(look, view, tr, hooks))
                : Optional.empty();
        this.historyTab = shownSections.includeServerSettings()
                ? content.history().map(view -> new HistoryTab(look, view, tr, hooks, log))
                : Optional.empty();
        this.snapshotsTab = shownSections.includeServerSettings()
                ? content.snapshots().map(view -> new SnapshotsTab(look, view, tr, hooks))
                : Optional.empty();
        this.profilesTab = shownSections.includeServerSettings()
                ? content.profiles().map(view -> new ProfilesTab(look, view, tr, hooks))
                : Optional.empty();
        this.healthTab = shownSections.includeServerSettings()
                ? content.diagnostics().map(view -> new HealthTab(look, view, tr, hooks))
                : Optional.empty();
        this.automationTab = shownSections.includeServerSettings()
                ? (content.automation().isPresent() || content.announcements().isPresent()
                        ? Optional.of(new AutomationTab(look, content.automation(), content.announcements(), tr, hooks))
                        : Optional.empty())
                : Optional.empty();
        this.modes = new HistoryModes(look, historyTab, snapshotsTab, profilesTab);
        this.playersTab = shownSections.includeServerSettings()
                ? content.players()
                        .map(view -> new PlayersTab(look, view, content.hub(), content.maintenance(), tr, hooks, log))
                : Optional.empty();
        this.backupsTab = shownSections.includeServerSettings()
                ? content.backups().map(view -> new BackupsTab(look, view, tr, hooks))
                : Optional.empty();
        this.restart = new RestartControls(
                shownSections.includeServerSettings() ? content.restart() : Optional.empty(), tr, hooks);
        this.maintenance = new HealthMaintenance(
                shownSections.includeServerSettings() ? content.maintenance() : Optional.empty(), tr, hooks);
        this.viewerId = PlayerId.of(player.getUuid());
        this.viewerName = player.getUsername();
        this.stillAdmin = content.stillAdmin();
        this.hub = content.hub();
        this.hubTab = new HubPageTab(look, content, viewerId, hooks, log);
        this.keyDetect = new PanelKeyDetect(content.keyDetection(), content.rights(), tr, hooks, log);
        for (PanelSection key : PanelSection.values()) {
            states.put(key, new SectionState());
        }
        this.rows = new SettingRowEditor(
                look, sections, states, content.pendingRestart(), content.defaults(), tr, hooks, log);
        this.search = new SectionSearch(look, sections, states, tr, hooks);
        this.keys = new KeymapTools(
                look,
                states,
                content.customKeyBinds(),
                bindForm,
                shownSections.includeRegisteredActions() ? content.debug() : Optional.empty(),
                keyDetect,
                viewerId,
                () -> content.rights().get().inputProbe(),
                tr,
                hooks);
        this.scope = new ServerScope(look, sections, content.worlds(), backupsTab.isPresent(), hooks);
        this.tabs =
                HubMenu.tabs(shownSections, content).stream().map(PanelTab::of).toList();
        this.menu = new PanelMenu(look, tr, hub, tabs);
        this.help = new PanelHelp(tr, snapshotsTab.isPresent(), profilesTab.isPresent(), backupsTab.isPresent());
        PanelTab start = PanelTab.of(startTab);
        this.selected = tabs.contains(start) ? start : tabs.getFirst();
        Optional<PlayerId> viewer = Optional.of(PlayerId.of(player.getUuid()));
        PanelSections.fill(sections, content, shownSections, manageKeys, viewer, tr);
        content.focus().ifPresent(search::focusMod);
    }

    @Override
    public void build(
            @Nonnull Ref<EntityStore> ref,
            @Nonnull UICommandBuilder commands,
            @Nonnull UIEventBuilder events,
            @Nonnull Store<EntityStore> store) {
        playersStale = false;
        dismissed = false;
        commands.append(look.layout(LAYOUT));
        rows.showRestartNotice(commands);
        sections.forEach((key, section) -> {
            rows.build(key, section, commands, events);
            search.build(key, commands, events);
            search.apply(key, section, commands, false);
        });
        modsTab.build(
                commands,
                events,
                tabs.contains(PanelTab.SETTINGS),
                tabs.contains(PanelTab.PLAYER),
                tabs.contains(PanelTab.KEYMAP));
        permissionsTab.ifPresent(tab -> {
            tab.build(commands, events, search.of(PermissionsTab.SECTION));
            search.build(PermissionsTab.SECTION, commands, events);
        });
        historyTab.ifPresent(tab -> tab.build(commands, events));
        snapshotsTab.ifPresent(tab -> tab.build(commands, events));
        profilesTab.ifPresent(tab -> tab.build(commands, events));
        healthTab.ifPresent(tab -> tab.build(commands, events));
        automationTab.ifPresent(tab -> tab.build(commands, events));
        playersTab.ifPresent(tab -> tab.build(commands, events));
        backupsTab.ifPresent(tab -> tab.build(commands, events));
        hubTab.build(commands, events);
        boolean health = tabs.contains(PanelTab.HEALTH);
        restart.build(commands, events, health);
        maintenance.build(commands, events, health, restart.present());
        if (healthTab.isEmpty()) {
            for (String element : List.of("#HealthRefresh", "#HealthReport", "#HealthPauseMinutes")) {
                commands.set(element + ".Visible", false);
            }
        }
        rows.disarmDefaults();
        modes.bind(events);
        modes.show(commands);
        scope.build(commands, events);
        keys.buildDebugTools(commands, events);
        menu.build(commands, events);
        keys.buildModeSwitch(commands, events);
        showTab(commands);
        keys.showKeymapMode(commands);

        events.addEventBinding(
                CustomUIEventBindingType.Activating, "#CloseButton", EventData.of(PanelAction.KEY, CLOSE));
        events.addEventBinding(
                CustomUIEventBindingType.Activating, "#HubExtras", EventData.of(PanelAction.KEY, EXTRAS));
        help.bind(events);
        search.bindLegend(events);
        if (subscriptions.isEmpty()) {
            sections.forEach((key, section) ->
                    subscriptions.add(section.listen(change -> rows.onSettingChanged(key, section, change))));
            playersTab.ifPresent(tab -> subscriptions.add(tab.view().onChange(this::refreshPlayers)));
            restart.listen().ifPresent(subscriptions::add);
            subscriptions.addAll(hubTab.listen());
        }
    }

    private void showHistoryOf(String target) {
        if (historyTab.isEmpty() || !tabs.contains(PanelTab.HISTORY) || target == null) {
            return;
        }
        HistoryTab tab = historyTab.get();
        selected = PanelTab.HISTORY;
        modes.showChanges();
        if (tab.stale()) {
            rebuild();
        }
        UICommandBuilder update = new UICommandBuilder();
        tab.focus(target, update);
        modes.show(update);
        showTab(update);
        sendUpdate(update, false);
    }

    private Optional<PanelSection> currentSection() {
        PanelSection key = switch (selected) {
            case SERVER -> scope.showingRows() ? PanelSection.SERVER_CONFIG : null;
            case SETTINGS -> PanelSection.SETTINGS;
            case PLAYER -> PanelSection.PREFS;
            case KEYMAP -> keys.keymapSection();
            case HOME, PLAYERS, MODS, PERMISSIONS, HISTORY, HEALTH, AUTOMATION, MOD_HUB, LAND, PEOPLE, WORLD, GUIDE ->
                null;
        };
        return key != null && sections.containsKey(key) ? Optional.of(key) : Optional.empty();
    }

    @Override
    public void onDismiss(@Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store) {
        dismissed = true;
        stopListening();
        listener.closed();
        super.onDismiss(ref, store);
    }

    @Override
    public void handleDataEvent(
            @Nonnull Ref<EntityStore> ref, @Nonnull Store<EntityStore> store, @Nonnull PanelAction action) {
        replied = false;
        try {
            ChangeContext.fromPanel(viewerId, viewerName, () -> handle(action));
        } catch (Throwable e) {
            log.error("A control panel action of " + viewerName + " failed: " + action.name(), Failures.withoutText(e));
            Failures.throwIfFatal(e);
            UICommandBuilder update = new UICommandBuilder();
            update.set("#FooterStatus.Text", tr.t("controlcore.panel.failed"));
            sendUpdate(update, false);
            return;
        }
        if (!replied) {
            sendUpdate(new UICommandBuilder(), false);
        }
    }

    @Override
    protected void sendUpdate(UICommandBuilder commands, boolean clear) {
        sendUpdate(commands, null, clear);
    }

    @Override
    protected void sendUpdate(UICommandBuilder commands, UIEventBuilder events, boolean clear) {
        send(commands, events, clear, "");
    }

    /**
     * Sends only while this page is still the open one, or the client disconnects. Hytale's own sendUpdate queues on
     * the world without looking, so a page opened by a click handler can get there first.
     *
     * @param notice told in chat if the update is dropped; empty for none
     */
    void send(UICommandBuilder commands, UIEventBuilder events, boolean clear, String notice) {
        replied = true;
        Runnable dropped = () -> {
            stopListening();
            if (!notice.isEmpty()) {
                playerRef.sendMessage(Messages.text(notice));
            }
        };
        Ref<EntityStore> ref = playerRef.getReference();
        if (ref == null) {
            dropped.run();
            return;
        }
        Store<EntityStore> store = ref.getStore();
        sendWhileOpen(
                store.getExternalData().getWorld(),
                () -> isOpen(ref, store),
                () -> store.getComponent(ref, Player.getComponentType())
                        .getPageManager()
                        .updateLegacyCustomPage(new CustomPage(
                                getClass().getName(),
                                false,
                                clear,
                                lifetime,
                                commands.getCommands(),
                                events == null ? UIEventBuilder.EMPTY_EVENT_BINDING_ARRAY : events.getEvents())),
                dropped);
    }

    void later(Runnable work) {
        Ref<EntityStore> ref = playerRef.getReference();
        if (ref == null || !ref.isValid()) {
            return;
        }
        Store<EntityStore> store = ref.getStore();
        // A page closed or replaced meanwhile would draw over whatever is open now.
        WorldTasks.run(store.getExternalData().getWorld(), onlyWhileOpen(() -> isOpen(ref, store), work));
    }

    @Override
    protected void rebuild() {
        replied = true;
        Ref<EntityStore> ref = playerRef.getReference();
        if (ref != null && ref.isValid() && isOpen(ref, ref.getStore())) {
            super.rebuild();
        }
    }

    private void handle(PanelAction action) {
        String name = action.name();
        boolean serverKeys = KeyBindForm.changesServerBinds(name)
                || PanelSection.SERVER_KEYMAPS.name().equals(action.section);
        if (serverKeys && sections.containsKey(PanelSection.SERVER_KEYMAPS) && !stillAdmin.getAsBoolean()) {
            UICommandBuilder update = new UICommandBuilder();
            SettingRowEditor.footer(update, tr.t("controlcore.panel.no_longer_admin"));
            sendUpdate(update, false);
            return;
        }
        if (bindForm.map(form -> form.handle(action)).orElse(false)
                || modsTab.handle(action)
                || permissionsTab.map(tab -> tab.handle(action)).orElse(false)
                || historyTab.map(tab -> tab.handle(action)).orElse(false)
                || snapshotsTab.map(tab -> tab.handle(action)).orElse(false)
                || profilesTab.map(tab -> tab.handle(action)).orElse(false)
                || healthTab.map(tab -> tab.handle(action)).orElse(false)
                || automationTab.map(tab -> tab.handle(action)).orElse(false)
                || playersTab.map(tab -> tab.handle(action)).orElse(false)
                || backupsTab.map(tab -> tab.handle(action)).orElse(false)
                || hubTab.handle(action)
                || restart.handle(action)
                || maintenance.handle(action)) {
            return;
        }
        if (CLOSE.equals(name)) {
            close();
        } else if (help.handle(name)) {
            UICommandBuilder update = new UICommandBuilder();
            help.show(update, selected);
            sendUpdate(update, false);
        } else if (EXTRAS.equals(name)) {
            // A late second click arrives when the additions are already open.
            if (selected != PanelTab.MOD_HUB) {
                hubTab.open(HubMenu.id(selected.tab));
            }
        } else if (SettingRowEditor.RESTORE_DEFAULTS.equals(name)) {
            rows.restoreDefaults(action.section);
        } else if (HistoryModes.isSwitch(name)) {
            modes.choose(name);
            UICommandBuilder update = new UICommandBuilder();
            modes.show(update);
            sendUpdate(update, false);
        } else if (SettingRowEditor.HISTORY_LINK.equals(name)) {
            showHistoryOf(action.id);
        } else if (name.startsWith(PanelMenu.TAB_PREFIX)) {
            selectTab(name.substring(PanelMenu.TAB_PREFIX.length()));
        } else if (!scope.handle(action) && !keys.handle(action) && !search.handle(action)) {
            search.sectionOf(action.section).ifPresent(key -> {
                if (!keys.handleRow(key, sections.get(key), name, action)) {
                    rows.handle(key, sections.get(key), name, action);
                }
            });
        }
    }

    private void refreshPlayers() {
        playersRefresh.request(
                CompletableFuture.delayedExecutor(PLAYERS_REFRESH_DELAY_MILLIS, TimeUnit.MILLISECONDS), () -> {
                    Ref<EntityStore> ref = playerRef.getReference();
                    if (ref == null || !ref.isValid()) {
                        stopListening();
                        return;
                    }
                    Store<EntityStore> store = ref.getStore();
                    WorldTasks.run(store.getExternalData().getWorld(), () -> {
                        try {
                            if (!isOpen(ref, store)) {
                                stopListening();
                            } else if (selected != PanelTab.PLAYERS) {
                                playersStale = true;
                            } else if (playersTab.map(PlayersTab::refreshNow).orElse(false)) {
                                rebuild();
                            }
                        } catch (RuntimeException e) {
                            log.error(
                                    "Could not refresh the Players list of " + playerRef.getUsername(),
                                    Failures.withoutText(e));
                        }
                    });
                });
    }

    static void sendWhileOpen(Executor world, BooleanSupplier open, Runnable send, Runnable dropped) {
        boolean queued = WorldTasks.run(world, () -> (open.getAsBoolean() ? send : dropped).run());
        if (!queued) {
            dropped.run();
        }
    }

    static Runnable onlyWhileOpen(BooleanSupplier open, Runnable work) {
        return () -> {
            if (open.getAsBoolean()) {
                work.run();
            }
        };
    }

    private boolean isOpen(Ref<EntityStore> ref, Store<EntityStore> store) {
        if (!ref.isValid()) {
            return false;
        }
        Player player = store.getComponent(ref, Player.getComponentType());
        return player != null && player.getPageManager().getCustomPage() == this;
    }

    private void stopListening() {
        for (Subscription subscription : subscriptions) {
            subscriptions.remove(subscription);
            subscription.close();
        }
    }

    void showTimesLeft() {
        if (selected == PanelTab.HOME) {
            hubTab.showTimesLeft();
        }
    }

    private void selectTab(String tabName) {
        if (PanelTab.MOD_HUB.name().equals(tabName)) {
            hubTab.openModHub();
            return;
        }
        if (PanelTab.HOME.name().equals(tabName)
                || PanelTab.LAND.name().equals(tabName)
                || PanelTab.PEOPLE.name().equals(tabName)
                || PanelTab.WORLD.name().equals(tabName)
                || PanelTab.GUIDE.name().equals(tabName)) {
            hubTab.open(HubMenu.id(PanelTab.valueOf(tabName).tab));
            return;
        }
        for (PanelTab tab : tabs) {
            if (tab.name().equals(tabName) && tab != selected) {
                selected = tab;
                boolean stale = tab == PanelTab.HISTORY
                                && historyTab.map(HistoryTab::stale).orElse(false)
                        || tab == PanelTab.PLAYERS
                                && playersStale
                                && playersTab.map(PlayersTab::refreshNow).orElse(false);
                if (stale) {
                    rebuild();
                    return;
                }
                UICommandBuilder update = new UICommandBuilder();
                showTab(update);
                sendUpdate(update, false);
                return;
            }
        }
    }

    private void showTab(UICommandBuilder commands) {
        for (PanelTab tab : PanelTab.values()) {
            boolean on = tab.group.equals(selected.group);
            commands.set(tab.group + ".Visible", on);
        }
        menu.light(commands, selected);
        help.show(commands, selected);
        commands.set("#HubExtras.Visible", hub.hasExtras(HubMenu.id(selected.tab)));
        search.showLegend(commands);
        // A click that opened another page has already closed this one for the listener.
        if (!dismissed) {
            listener.shown(selected.tab);
        }
    }

    static Anchor height(int pixels) {
        Anchor anchor = new Anchor();
        anchor.setHeight(Value.of(pixels));
        return anchor;
    }

    private final class Hooks
            implements ModsTab.Host,
                    KeyBindForm.Host,
                    PermissionsTab.Host,
                    HistoryTab.Host,
                    SnapshotsTab.Host,
                    ProfilesTab.Host,
                    HealthTab.Host,
                    AutomationTab.Host,
                    PlayersTab.Host,
                    BackupsTab.Host,
                    HubPageTab.Host,
                    RestartControls.Host,
                    HealthMaintenance.Host,
                    PanelKeyDetect.Host,
                    SettingRowEditor.Host,
                    SectionSearch.Host,
                    KeymapTools.Host,
                    ServerScope.Host {

        @Override
        public PlayerRef viewer() {
            return playerRef;
        }

        @Override
        public void showHub(UICommandBuilder commands, UIEventBuilder events, String notice) {
            selected = HubMenu.tab(hub.pageId())
                    .map(PanelTab::of)
                    .filter(tab -> tab == PanelTab.HOME
                            || (tab == PanelTab.LAND
                                            || tab == PanelTab.PEOPLE
                                            || tab == PanelTab.WORLD
                                            || tab == PanelTab.GUIDE)
                                    && tabs.contains(tab))
                    .orElse(PanelTab.MOD_HUB);
            commands.clear("#Menu");
            menu.build(commands, events);
            showTab(commands);
            ControlPanelPage.this.send(commands, events, false, notice);
        }

        @Override
        public boolean showBuiltIn(ControlPanelTab wanted, String notice) {
            PanelTab tab = PanelTab.of(wanted);
            if (!tabs.contains(tab)) {
                return false;
            }
            selectTab(tab.name());
            UICommandBuilder update = new UICommandBuilder();
            SettingRowEditor.footer(update, notice);
            ControlPanelPage.this.send(update, null, false, notice);
            return true;
        }

        @Override
        public CustomUIPage page() {
            return ControlPanelPage.this;
        }

        @Override
        public void closePanel() {
            close();
        }

        @Override
        public String asViewer(Supplier<String> work) {
            return ChangeContext.fromPanel(viewerId, viewerName, work);
        }

        @Override
        public void later(Runnable work) {
            ControlPanelPage.this.later(work);
        }

        @Override
        public void rebuild() {
            ControlPanelPage.this.rebuild();
        }

        @Override
        public void send(UICommandBuilder update) {
            sendUpdate(update, false);
        }

        @Override
        public void showSettingsOf(ModsView.Entry entry, boolean keys) {
            search.showSettingsOf(entry, keys);
        }

        @Override
        public void formToggled(UICommandBuilder update) {
            keys.listHeights(update);
        }

        @Override
        public void detect(BiFunction<String, KeyDetection.Mode, String> applyKeys) {
            keyDetect.start(PanelKeyDetect.Target.BIND_FORM, applyKeys);
        }

        @Override
        public void showRestartNotice(UICommandBuilder update) {
            rows.showRestartNotice(update);
        }

        @Override
        public void restartBanner(UICommandBuilder update, boolean pending) {
            restart.showBanner(update, pending);
        }

        @Override
        public void whileOpen(Runnable work) {
            whileOpenOrTell(work, "");
        }

        @Override
        public void whileOpenOrTell(Runnable work, String closedText) {
            Ref<EntityStore> ref = playerRef.getReference();
            if (ref == null || !ref.isValid()) {
                ControlPanelPage.this.stopListening();
                tell(closedText);
                return;
            }
            Store<EntityStore> store = ref.getStore();
            Runnable gone = () -> {
                ControlPanelPage.this.stopListening();
                tell(closedText);
            };
            Runnable task = () -> {
                if (!ControlPanelPage.this.isOpen(ref, store)) {
                    ControlPanelPage.this.stopListening();
                    tell(closedText);
                    return;
                }
                try {
                    work.run();
                } catch (RuntimeException e) {
                    log.error(
                            "Could not update the control panel of " + playerRef.getUsername(),
                            Failures.withoutText(e));
                }
            };
            if (!WorldTasks.run(store.getExternalData().getWorld(), task, gone, log)) {
                gone.run();
            }
        }

        private void tell(String text) {
            if (!text.isEmpty()) {
                playerRef.sendMessage(Messages.text(text));
            }
        }

        @Override
        public void resize(String element, int pixels, UICommandBuilder update) {
            update.setObject(element + ".Anchor", height(pixels));
        }

        @Override
        public void stopListening() {
            ControlPanelPage.this.stopListening();
        }

        @Override
        public boolean isOpen(Ref<EntityStore> ref, Store<EntityStore> store) {
            return ControlPanelPage.this.isOpen(ref, store);
        }

        @Override
        public void showLegend(UICommandBuilder update) {
            search.showLegend(update);
        }

        @Override
        public void worldChanged(SettingId changed) {
            scope.worldChanged(changed);
        }

        @Override
        public boolean hasHistory(SettingId id) {
            return historyTab.map(tab -> tab.has(id.toString())).orElse(false);
        }

        @Override
        public Optional<Boolean> favourite(PanelSection key, SettingId id) {
            return switch (key) {
                case SETTINGS, PREFS, HUB_SERVER, HUB_PLAYER -> Optional.of(hub.isFavourite(id));
                // A hub page cannot draw these rows, so Home cannot either.
                case SERVER_CONFIG, KEYMAPS, SERVER_KEYMAPS, PERMISSIONS -> Optional.empty();
            };
        }

        @Override
        public void toggleFavourite(PanelSection key, SettingId id) {
            String problem = hub.toggleFavourite(id);
            if (key == PanelSection.HUB_SERVER || key == PanelSection.HUB_PLAYER) {
                hubTab.redraw(problem);
            }
            UICommandBuilder update = new UICommandBuilder();
            for (PanelSection shown : List.of(PanelSection.SETTINGS, PanelSection.PREFS)) {
                rows.favouriteChanged(shown, id, update);
            }
            SettingRowEditor.footer(update, problem);
            sendUpdate(update, false);
        }

        @Override
        public boolean customBind(PanelSection key, SettingId id) {
            return keys.customBind(key, id);
        }

        @Override
        public Optional<GameActionMode> gameAction(PanelSection key, SettingId id) {
            return keys.gameAction(key, id);
        }

        @Override
        public String conflictNote(PanelSection key, SettingsSection section, SettingSnapshot saved) {
            return keys.conflictNote(key, section, saved);
        }

        @Override
        public Set<String> shownIds(PanelSection key) {
            return search.shownIds(key);
        }

        @Override
        public Optional<Set<String>> permissionTargets() {
            return permissionsTab.map(PermissionsTab::shownTargets);
        }

        @Override
        public Optional<PanelSection> currentSection() {
            return ControlPanelPage.this.currentSection();
        }

        @Override
        public boolean inScope(PanelSection key, SettingId id) {
            return scope.inScope(key, id) && states.get(key).applies(id);
        }

        @Override
        public boolean headingInScope(PanelSection key, List<SettingsSection.Entry> entries, int heading) {
            return scope.headingInScope(key, entries, heading);
        }

        @Override
        public SettingRows.State state(PanelSection key, SettingSnapshot snapshot) {
            return rows.state(key, snapshot);
        }

        @Override
        public Optional<PermissionsTab> permissionsTab() {
            return permissionsTab;
        }

        @Override
        public boolean hasTab(ControlPanelTab tab) {
            return tabs.contains(PanelTab.of(tab));
        }

        @Override
        public void select(ControlPanelTab tab) {
            selected = PanelTab.of(tab);
        }

        @Override
        public void showTab(UICommandBuilder update) {
            ControlPanelPage.this.showTab(update);
        }

        @Override
        public PanelSection keymapSection() {
            return keys.keymapSection();
        }

        @Override
        public SettingSnapshot latestOf(PanelSection key, String idText) {
            return rows.latestOf(key, idText);
        }

        @Override
        public Integer indexOf(PanelSection key, String idText) {
            return rows.indexOf(key, idText);
        }

        @Override
        public Result<SettingSnapshot> saveValue(
                PanelSection key,
                SettingsSection section,
                String id,
                Supplier<Result<SettingSnapshot>> change,
                boolean controlAlreadyShowsValue,
                UICommandBuilder update) {
            return rows.saveValue(key, section, id, change, controlAlreadyShowsValue, update);
        }

        @Override
        public void applySearch(PanelSection key, SettingsSection section, UICommandBuilder update, boolean report) {
            search.apply(key, section, update, report);
        }

        @Override
        public void refresh(
                Ref<EntityStore> ref,
                Store<EntityStore> store,
                PanelSection key,
                SettingsSection section,
                SettingId id) {
            rows.refresh(ref, store, key, section, id);
        }
    }
}
