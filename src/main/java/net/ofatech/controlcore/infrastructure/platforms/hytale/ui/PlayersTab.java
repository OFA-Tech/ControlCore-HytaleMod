package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.ui.DropdownEntryInfo;
import com.hypixel.hytale.server.core.ui.LocalizableString;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.ofatech.controlcore.application.hub.ConfirmGate;
import net.ofatech.controlcore.application.hub.HubMenu;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.players.DeathRule;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.domain.model.server.MaintenanceView;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;

final class PlayersTab {

    private static final String DETAILS = "PlayerDetails";
    private static final String DETAILS_BACK = "PlayerDetailsBack";
    private static final String CHAT = "PlayerChat";
    private static final String UNBAN = "PlayerUnban";
    private static final String BAN = "PlayerBan";
    private static final String KICK = "PlayerKick";
    private static final String GAME_MODE = "PlayerGameMode";
    private static final String TELEPORT_TO = "PlayerTeleportTo";
    private static final String BRING = "PlayerBring";
    private static final String FILTER = "PlayerFilter";
    private static final String SEARCH = "PlayerSearch";
    private static final String REQUIRE = "WhitelistRequire";
    private static final int REQUIRE_HEIGHT = 42;
    private static final String MAINTENANCE = "MaintenanceToggle";
    private static final int MAINTENANCE_HEIGHT = 88;
    private static final String ROW = "PlayerRow.ui";
    private static final String LIST = "#PlayersRows";
    private static final int LIST_WITH_FORM = 478;
    private static final int NOTE_HEIGHT = 30;
    private static final int LIST_ALONE = 568;
    private static final int AVATAR_COLOURS = 8;
    private static final int HEADS_SHOWN = 24;
    private static final long QUIET_MILLIS = 2_000;
    private static final long CONFIRM_MILLIS = 5_000;
    private static final long ACTION_TIMEOUT_SECONDS = 20;
    private static final List<String[]> ROW_BUTTONS = List.of(
            new String[] {"#GameMode", GAME_MODE},
            new String[] {"#TeleportTo", TELEPORT_TO},
            new String[] {"#Bring", BRING},
            new String[] {"#Kick", KICK},
            new String[] {"#Ban", BAN},
            new String[] {"#Unban", UNBAN});

    interface Host {
        void rebuild();

        void send(UICommandBuilder update);

        void later(Runnable work);

        PlayerRef viewer();

        void resize(String element, int pixels, UICommandBuilder update);
    }

    private final Look look;
    private final PlayersView view;
    private final HubView hub;
    private final Optional<MaintenanceView> maintenance;
    private final Translator tr;
    private final Host host;
    private final Log log;
    private final PlayerActionForm form;
    private PlayersView.Filter filter = PlayersView.Filter.ALL;
    private String query = "";
    private final PlayerDetailsPage profile;
    private Optional<PlayersView.Details> chat = Optional.empty();
    private int detailsRequest;
    private final ConfirmGate confirm = new ConfirmGate(CONFIRM_MILLIS);
    private Optional<String> footer = Optional.empty();
    private List<PlayersView.Entry> rows = List.of();
    private int generation;
    private final Set<String> pendingRows = ConcurrentHashMap.newKeySet();
    private boolean stale;
    private final AtomicBoolean retryPlanned = new AtomicBoolean();
    private long lastTyped;

    PlayersTab(
            Look look,
            PlayersView view,
            HubView hub,
            Optional<MaintenanceView> maintenance,
            Translator tr,
            Host host,
            Log log) {
        this.hub = hub;
        this.look = look;
        this.view = view;
        this.maintenance = maintenance;
        this.tr = tr;
        this.host = host;
        this.log = log;
        this.form = new PlayerActionForm(view, tr);
        this.profile = new PlayerDetailsPage(look, tr);
    }

    PlayersView view() {
        return view;
    }

    void build(UICommandBuilder commands, UIEventBuilder events) {
        stale = false;
        form.build(commands, events);
        commands.set("#PlayerFilter.Entries", entries(view.filters()));
        commands.set("#PlayerFilter.Value", filter.id());
        commands.set("#PlayersSearch.Value", query);
        commands.set("#PlayersSearch.PlaceholderText", tr.t("controlcore.players.search_hint"));
        commands.set("#PlayerChat.Visible", view.rights().inspect());
        events.addEventBinding(CustomUIEventBindingType.Activating, "#PlayerChat", EventData.of(PanelAction.KEY, CHAT));
        events.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#WhitelistRequiredToggle",
                EventData.of(PanelAction.KEY, REQUIRE));
        buildMaintenance(commands, events);
        events.addEventBinding(
                CustomUIEventBindingType.Activating, "#PlayerDetailsBack", EventData.of(PanelAction.KEY, DETAILS_BACK));
        events.addEventBinding(
                CustomUIEventBindingType.ValueChanged,
                "#PlayerFilter",
                new EventData().append(PanelAction.KEY, FILTER).append(PanelAction.VALUE, "#PlayerFilter.Value"));
        events.addEventBinding(
                CustomUIEventBindingType.ValueChanged,
                "#PlayersSearch",
                new EventData().append(PanelAction.KEY, SEARCH).append(PanelAction.VALUE, "#PlayersSearch.Value"));
        rows = view.list();
        int built = ++generation;
        boolean heads = view.showHeads();
        int headsLeft = HEADS_SHOWN;
        for (int index = 0; index < rows.size(); index++) {
            boolean head = heads && headsLeft > 0 && rows.get(index).matches(filter, query);
            if (head) {
                headsLeft--;
            }
            buildRow(commands, events, index, built, head);
        }
        showCount(commands);
        resizeList(commands);
        showRequire(commands);
        showMaintenance(commands);
        showDetails(commands, events, built, heads);
        footer.ifPresent(text -> commands.set("#FooterStatus.Text", text));
        footer = Optional.empty();
    }

    private void buildRow(UICommandBuilder commands, UIEventBuilder events, int index, int built, boolean heads) {
        PlayersView.Entry entry = rows.get(index);
        String row = LIST + "[" + index + "]";
        commands.append(LIST, look.layout(ROW));
        commands.set(
                row + " #Name.Text",
                entry.name().isEmpty() ? tr.t("controlcore.panel.players.unknown_name") : entry.name());
        commands.set(row + " #Uuid.Text", entry.id());
        commands.set(row + " #Status.Text", entry.status());
        commands.set(row + " #BanInfo.Text", entry.ban());
        commands.set(row + " #BanInfo.Visible", !entry.ban().isEmpty());
        commands.set(row + ".Visible", entry.matches(filter, query));
        events.addEventBinding(
                CustomUIEventBindingType.Activating,
                row + " #Details",
                new EventData().append(PanelAction.KEY, DETAILS).append(PanelAction.ID, entry.id()));
        showPlayer(commands, row, entry);
        buildActions(commands, events, row, entry);
        if (entry.online()) {
            view.live(entry.id())
                    .thenAccept(text -> text.ifPresent(found -> host.later(() -> {
                        if (built == generation) {
                            UICommandBuilder update = new UICommandBuilder();
                            update.set(row + " #Status.Text", found);
                            host.send(update);
                        }
                    })));
        }
        if (entry.name().isEmpty()) {
            view.resolve(entry.id())
                    .thenAccept(found -> found.ifPresent(name -> host.later(() -> {
                        if (built != generation) {
                            return;
                        }
                        UICommandBuilder update = new UICommandBuilder();
                        update.set(row + " #Name.Text", name);
                        update.set(row + " #Initial.Text", name.substring(0, 1).toUpperCase(Locale.ROOT));
                        host.send(update);
                        if (heads) {
                            showPicture(row, PlayerHeads.Kind.HEAD, name, built);
                        }
                    })));
        } else if (heads) {
            showPicture(row, PlayerHeads.Kind.HEAD, entry.name(), built);
        }
    }

    private static void showPlayer(UICommandBuilder commands, String row, PlayersView.Entry entry) {
        commands.set(row + " #Initial.Text", entry.initial());
        int colour = entry.colour(AVATAR_COLOURS);
        for (int shade = 0; shade < AVATAR_COLOURS; shade++) {
            commands.set(row + " #Avatar" + shade + ".Visible", shade == colour);
        }
        commands.set(row + " #OnlineBadge.Visible", entry.online());
        commands.set(row + " #OfflineBadge.Visible", !entry.online());
        commands.set(row + " #BannedBadge.Visible", entry.banned());
        commands.set(row + " #WhitelistBadge.Visible", entry.whitelisted());
        commands.set(row + " #OpBadge.Visible", entry.operator());
        commands.set(row + " #MutedBadge.Visible", entry.muted());
        commands.set(row + " #FrozenBadge.Visible", entry.frozen());
    }

    private void buildActions(UICommandBuilder commands, UIEventBuilder events, String row, PlayersView.Entry entry) {
        PlayersView.Rights rights = view.rights();
        boolean other = !entry.id().equals(view.viewer());
        commands.set(row + " #Details.Visible", rights.inspect());
        commands.set(row + " #GameMode.Visible", entry.online() && rights.gameMode());
        commands.set(row + " #TeleportTo.Visible", entry.online() && other && rights.teleport());
        commands.set(row + " #Bring.Visible", entry.online() && other && rights.teleport());
        commands.set(row + " #Kick.Visible", entry.online() && other && rights.kick());
        commands.set(row + " #Ban.Visible", !entry.banned() && other && rights.ban());
        commands.set(row + " #Unban.Visible", !entry.ban().isEmpty() && rights.ban());
        for (String[] button : ROW_BUTTONS) {
            events.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    row + " " + button[0],
                    new EventData().append(PanelAction.KEY, button[1]).append(PanelAction.ID, entry.id()));
        }
    }

    private void resizeList(UICommandBuilder commands) {
        int height = form.isOpen() ? LIST_WITH_FORM - (form.showsNote() ? NOTE_HEIGHT : 0) : LIST_ALONE;
        host.resize(
                LIST,
                height - (showsRequire() ? REQUIRE_HEIGHT : 0) - (showsMaintenance() ? MAINTENANCE_HEIGHT : 0),
                commands);
    }

    private boolean showsRequire() {
        return filter == PlayersView.Filter.WHITELISTED
                && !detailsOpen()
                && view.rights().whitelist();
    }

    private void showRequire(UICommandBuilder commands) {
        boolean shown = showsRequire();
        commands.set("#WhitelistRequiredRow.Visible", shown);
        if (!shown) {
            return;
        }
        boolean required = view.whitelistRequired();
        commands.set(
                "#WhitelistRequiredText.Text",
                tr.t(
                        required
                                ? "controlcore.panel.players.whitelist_required_on"
                                : "controlcore.panel.players.whitelist_required_off"));
        commands.set(
                "#WhitelistRequiredToggle.Text",
                tr.t(
                        required
                                ? "controlcore.panel.players.whitelist_require_off"
                                : "controlcore.panel.players.whitelist_require_on"));
    }

    private void buildMaintenance(UICommandBuilder commands, UIEventBuilder events) {
        if (maintenance.isEmpty()) {
            return;
        }
        MaintenanceView shown = maintenance.get();
        List<DropdownEntryInfo> choices = new ArrayList<>();
        for (MaintenanceView.Choice choice : shown.offAfterChoices()) {
            choices.add(new DropdownEntryInfo(LocalizableString.fromString(choice.label()), choice.id()));
        }
        commands.set("#MaintenanceOffAfter.Entries", choices);
        commands.set("#MaintenanceOffAfter.Value", "never");
        commands.set("#MaintenanceMessage.Value", shown.message());
        commands.set("#MaintenanceMotd.Value", shown.motd());
        commands.set("#MaintenanceMessage.PlaceholderText", tr.t("controlcore.panel.maintenance.message_hint"));
        commands.set("#MaintenanceMotd.PlaceholderText", tr.t("controlcore.panel.maintenance.motd_hint"));
        events.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#MaintenanceToggle",
                new EventData()
                        .append(PanelAction.KEY, MAINTENANCE)
                        .append("@MaintenanceMessage", "#MaintenanceMessage.Value")
                        .append("@MaintenanceMotd", "#MaintenanceMotd.Value")
                        .append("@MaintenanceOffAfter", "#MaintenanceOffAfter.Value"));
    }

    private boolean showsMaintenance() {
        return maintenance.isPresent() && filter == PlayersView.Filter.WHITELISTED && !detailsOpen();
    }

    private void showMaintenance(UICommandBuilder commands) {
        boolean shown = showsMaintenance();
        commands.set("#MaintenanceRow.Visible", shown);
        if (!shown) {
            return;
        }
        boolean on = maintenance.get().on();
        commands.set("#MaintenanceText.Text", maintenance.get().status());
        commands.set(
                "#MaintenanceToggle.Text",
                tr.t(on ? "controlcore.panel.maintenance.turn_off" : "controlcore.panel.maintenance.turn_on"));
    }

    private void toggleMaintenance(PanelAction action) {
        if (maintenance.isEmpty()) {
            host.send(new UICommandBuilder());
            return;
        }
        MaintenanceView shown = maintenance.get();
        if (shown.on()) {
            confirm.disarm();
            show(shown.turnOff());
            return;
        }
        if (!confirm.confirmed(MAINTENANCE)) {
            UICommandBuilder update = new UICommandBuilder();
            update.set("#FooterStatus.Text", tr.t("controlcore.panel.maintenance.confirm_on"));
            host.send(update);
            return;
        }
        show(shown.turnOn(
                action.form("MaintenanceMessage"), action.form("MaintenanceMotd"), action.form("MaintenanceOffAfter")));
    }

    private boolean detailsOpen() {
        return chat.isPresent() || profile.isOpen();
    }

    private void closeDetails() {
        detailsRequest++;
        chat = Optional.empty();
        profile.close();
    }

    private void showDetails(UICommandBuilder commands, UIEventBuilder events, int built, boolean heads) {
        boolean open = detailsOpen();
        commands.set("#PlayerDetails.Visible", open);
        commands.set("#PlayerFilterRow.Visible", !open);
        commands.set(LIST + ".Visible", !open);
        if (!open) {
            return;
        }
        commands.set(PlayerActionForm.FORM + ".Visible", false);
        commands.set("#PlayerListEmpty.Visible", false);
        if (profile.isOpen()) {
            PlayersView.Entry entry = profile.entry().orElseThrow();
            commands.set("#PlayerDetailsTitle.Text", entry.name().isEmpty() ? nameOf(entry.id()) : entry.name());
            profile.build(commands, events, hub.hasExtras(HubMenu.profile(entry.id())));
            showPlayer(commands, PlayerDetailsPage.ROOT, entry);
            if (heads) {
                showPicture(PlayerDetailsPage.ROOT, PlayerHeads.Kind.FULL, entry.name(), built);
            }
            return;
        }
        PlayersView.Details shown = chat.get();
        commands.set("#PlayerDetailsTitle.Text", shown.title());
        int next = 0;
        for (PlayersView.Line line : shown.lines()) {
            next = profile.line(commands, next, line.text(), line.heading());
        }
    }

    private void showCount(UICommandBuilder commands) {
        long shown = rows.stream().filter(entry -> entry.matches(filter, query)).count();
        commands.set("#PlayerListEmpty.Visible", shown == 0);
        commands.set("#PlayerListEmpty.Text", tr.t("controlcore.players.empty"));
        commands.set("#PlayerCount.Text", tr.t("controlcore.players.count", "shown", shown, "total", rows.size()));
    }

    private void showPicture(String row, PlayerHeads.Kind kind, String name, int built) {
        PlayerHeads.show(
                host.viewer(),
                kind,
                name,
                texture -> host.later(() -> {
                    if (built != generation) {
                        return;
                    }
                    UICommandBuilder update = new UICommandBuilder();
                    update.set(row + " #Head.Background", texture);
                    update.set(row + " #Head.Visible", true);
                    update.set(row + " #Initial.Visible", false);
                    for (int shade = 0; shade < AVATAR_COLOURS; shade++) {
                        update.set(row + " #Avatar" + shade + ".Visible", false);
                    }
                    host.send(update);
                }));
    }

    boolean handle(PanelAction action) {
        if (form.handle(
                action,
                this::sendFormUpdate,
                pending -> finish(pending.orTimeout(ACTION_TIMEOUT_SECONDS, TimeUnit.SECONDS), form::finished))) {
            return true;
        }
        switch (action.name()) {
            case DETAILS -> openDetails(action);
            case CHAT -> {
                if (asksAboutUnsavedRule(action)) {
                    return true;
                }
                confirm.disarm();
                closeDetails();
                chat = Optional.of(view.chat());
                host.rebuild();
            }
            case DETAILS_BACK -> {
                if (asksAboutUnsavedRule(action)) {
                    return true;
                }
                confirm.disarm();
                closeDetails();
                host.rebuild();
            }
            case PlayerDetailsPage.CHOOSE -> {
                profile.choose(text(action.value));
                sendRule();
            }
            case PlayerDetailsPage.ITEMS, PlayerDetailsPage.WEAR -> {
                lastTyped = System.currentTimeMillis();
                profile.slide(action.name(), action.number);
                UICommandBuilder update = new UICommandBuilder();
                if (profile.isOpen()) {
                    profile.showAmounts(update);
                }
                host.send(update);
            }
            case PlayerDetailsPage.SAVE -> saveRule(profile.rule());
            case FILTER, SEARCH -> narrow(action);
            case MAINTENANCE -> toggleMaintenance(action);
            case REQUIRE -> {
                confirm.disarm();
                Result<String> result = view.requireWhitelist(!view.whitelistRequired());
                UICommandBuilder update = new UICommandBuilder();
                showRequire(update);
                update.set("#FooterStatus.Text", result.isSuccess() ? result.value() : tr.error(result.error()));
                host.send(update);
            }
            case UNBAN -> confirmed(action, "controlcore.panel.players.confirm_unban", () -> view.unban(action.id));
            case KICK -> confirmed(action, "controlcore.players.confirm_kick", () -> view.kick(action.id, ""));
            case BAN -> {
                if (asksAboutUnsavedRule(action)) {
                    return true;
                }
                confirm.disarm();
                if (form.busy()) {
                    showError(PlayerErrorText.busy(tr));
                    return true;
                }
                closeDetails();
                form.prefillBan(nameOf(text(action.id)));
                footer = Optional.of(tr.t("controlcore.players.ban_prefilled", "player", nameOf(text(action.id))));
                host.rebuild();
            }
            case GAME_MODE -> rowAction(action, () -> view.toggleGameMode(action.id));
            case TELEPORT_TO -> rowAction(action, () -> view.teleportTo(action.id));
            case BRING -> rowAction(action, () -> view.bring(action.id));
            case PlayerDetailsPage.OPEN_INVENTORY -> openInventory(text(action.id));
            default -> {
                return false;
            }
        }
        return true;
    }

    private boolean asksAboutUnsavedRule(PanelAction action) {
        if (!profile.unsaved() || confirm.confirmed(action.name())) {
            return false;
        }
        UICommandBuilder update = new UICommandBuilder();
        update.set("#FooterStatus.Text", tr.t("controlcore.players.details.unsaved_rule"));
        host.send(update);
        return true;
    }

    private void sendFormUpdate(UICommandBuilder update) {
        resizeList(update);
        host.send(update);
        if (stale && !form.isOpen()) {
            host.rebuild();
        }
    }

    boolean refreshNow() {
        boolean typing = System.currentTimeMillis() - lastTyped < QUIET_MILLIS;
        boolean formShown = form.isOpen() && !profile.isOpen();
        if (formShown || typing || !pendingRows.isEmpty()) {
            stale = true;
            if (typing && !formShown && retryPlanned.compareAndSet(false, true)) {
                retryWhenQuiet();
            }
            return false;
        }
        if (profile.isOpen()) {
            reloadProfile();
            return false;
        }
        return true;
    }

    private void retryWhenQuiet() {
        CompletableFuture.delayedExecutor(QUIET_MILLIS, TimeUnit.MILLISECONDS).execute(() -> {
            retryPlanned.set(false);
            host.later(() -> {
                if (stale && refreshNow()) {
                    host.rebuild();
                }
            });
        });
    }

    private void sendRule() {
        UICommandBuilder update = new UICommandBuilder();
        profile.showRule(update);
        host.send(update);
    }

    private void saveRule(DeathRule rule) {
        if (!profile.isOpen()) {
            host.send(new UICommandBuilder());
            return;
        }
        String id = profile.entry().orElseThrow().id();
        boolean started = rowAction(PlayerDetailsPage.SAVE + ":" + id, () -> view.setDeathRule(id, rule), result -> {
            if (!showsProfileOf(id)) {
                return;
            }
            if (result.isSuccess()) {
                profile.saved(rule);
            } else {
                sendRule();
            }
        });
        if (!started) {
            sendRule();
        }
    }

    private boolean showsProfileOf(String id) {
        return profile.entry().map(entry -> entry.id().equals(id)).orElse(false);
    }

    private void rowAction(PanelAction action, Supplier<CompletableFuture<Result<String>>> work) {
        rowAction(action.name() + ":" + text(action.id), work, result -> {});
    }

    private boolean rowAction(
            String key, Supplier<CompletableFuture<Result<String>>> work, Consumer<Result<String>> done) {
        if (!pendingRows.add(key)) {
            showError(PlayerErrorText.busy(tr));
            return false;
        }
        CompletableFuture<Result<String>> pending;
        try {
            pending = work.get().orTimeout(ACTION_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (RuntimeException e) {
            pendingRows.remove(key);
            throw e;
        }
        // Freed when the answer is in, not in the world task, which a closing world may drop.
        finish(pending.whenComplete((result, failure) -> pendingRows.remove(key)), done);
        return true;
    }

    private void openDetails(PanelAction action) {
        confirm.disarm();
        String id = text(action.id);
        UICommandBuilder waiting = new UICommandBuilder();
        waiting.set("#FooterStatus.Text", tr.t("controlcore.players.details.loading", "player", nameOf(id)));
        host.send(waiting);
        loadProfile(id);
    }

    /** The game's window replaces the panel, so once it is open nothing may be sent to the panel any more. */
    private void openInventory(String id) {
        confirm.disarm();
        host.send(new UICommandBuilder());
        view.openInventory(id).whenComplete((result, failure) -> {
            if (failure != null || result.isFailure()) {
                host.later(() -> showError(failure == null ? result.error() : failed(failure)));
            }
        });
    }

    private void reloadProfile() {
        loadProfile(profile.entry().orElseThrow().id());
    }

    private void loadProfile(String id) {
        int request = ++detailsRequest;
        view.profile(id)
                .whenComplete((result, failure) -> host.later(() -> {
                    if (request != detailsRequest) {
                        return;
                    }
                    Result<PlayersView.Profile> found = failure == null ? result : Result.failure(failed(failure));
                    if (found.isSuccess()) {
                        chat = Optional.empty();
                        profile.open(found.value());
                        host.rebuild();
                    } else {
                        showError(found.error());
                    }
                }));
    }

    private void narrow(PanelAction action) {
        confirm.disarm();
        if (FILTER.equals(action.name())) {
            filter = PlayersView.Filter.of(action.value);
        } else {
            query = text(action.value);
            lastTyped = System.currentTimeMillis();
        }
        UICommandBuilder update = new UICommandBuilder();
        for (int index = 0; index < rows.size(); index++) {
            update.set(LIST + "[" + index + "].Visible", rows.get(index).matches(filter, query));
        }
        showCount(update);
        showRequire(update);
        showMaintenance(update);
        resizeList(update);
        host.send(update);
    }

    private void confirmed(PanelAction action, String question, Supplier<Result<String>> work) {
        if (action.id == null) {
            host.send(new UICommandBuilder());
            return;
        }
        if (!confirm.confirmed(action.name() + ":" + action.id)) {
            UICommandBuilder update = new UICommandBuilder();
            update.set("#FooterStatus.Text", tr.t(question, "player", nameOf(action.id)));
            host.send(update);
            return;
        }
        show(work.get());
    }

    private void finish(CompletableFuture<Result<String>> pending, Consumer<Result<String>> done) {
        confirm.disarm();
        host.send(new UICommandBuilder());
        pending.whenComplete((result, failure) -> host.later(() -> {
            Result<String> outcome = failure == null ? result : Result.failure(failed(failure));
            done.accept(outcome);
            show(outcome);
            if (stale && outcome.isFailure() && refreshNow()) {
                host.rebuild();
            }
        }));
    }

    private Error failed(Throwable failure) {
        log.error("A Players panel action failed", Failures.withoutText(failure));
        return Error.failure("Players.Failed", tr.t("controlcore.panel.failed"));
    }

    private void show(Result<String> result) {
        if (result.isSuccess() && profile.isOpen()) {
            footer = Optional.of(result.value());
            reloadProfile();
        } else if (result.isSuccess() && form.isOpen()) {
            stale = true;
            UICommandBuilder update = new UICommandBuilder();
            update.set("#FooterStatus.Text", result.value());
            host.send(update);
        } else if (result.isSuccess()) {
            footer = Optional.of(result.value());
            host.rebuild();
        } else {
            showError(result.error());
        }
    }

    private void showError(Error error) {
        UICommandBuilder update = new UICommandBuilder();
        update.set("#FooterStatus.Text", tr.error(error));
        host.send(update);
    }

    private String nameOf(String id) {
        return rows.stream()
                .filter(entry -> entry.id().equals(id))
                .map(entry -> entry.name().isEmpty() ? entry.id() : entry.name())
                .findFirst()
                .orElse(id);
    }

    static List<DropdownEntryInfo> entries(List<PlayersView.Choice> choices) {
        List<DropdownEntryInfo> entries = new ArrayList<>();
        for (PlayersView.Choice choice : choices) {
            entries.add(new DropdownEntryInfo(LocalizableString.fromString(choice.label()), choice.id()));
        }
        return entries;
    }

    private static String text(String value) {
        return value == null ? "" : value.strip();
    }
}
