package net.ofatech.controlcore.application.hub;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.ControlPanelContent;
import net.ofatech.controlcore.domain.model.ControlPanelRequest;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.MenuEntry;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class HubMenu {

    private static final List<ControlPanelTab> ORDER = List.of(
            ControlPanelTab.HOME,
            ControlPanelTab.LAND,
            ControlPanelTab.PEOPLE,
            ControlPanelTab.WORLD,
            ControlPanelTab.GUIDE,
            ControlPanelTab.PLAYER_PREFS,
            ControlPanelTab.KEYMAPS,
            ControlPanelTab.MODS,
            ControlPanelTab.MOD_HUB,
            ControlPanelTab.SERVER_CONFIGS,
            ControlPanelTab.PLAYERS,
            ControlPanelTab.MOD_SETTINGS,
            ControlPanelTab.PERMISSIONS,
            ControlPanelTab.HISTORY,
            ControlPanelTab.HEALTH,
            ControlPanelTab.AUTOMATION);

    private enum Group {
        YOU("You"),
        MODS("Mods"),
        SERVER("Server");

        private final Text heading;

        Group(String heading) {
            this.heading = Text.key("controlcore.hub.group." + Text.slug(heading), heading);
        }
    }

    private static final String PROFILE = "controlcore:profile/";
    private static final Comparator<MenuEntry> BY_ORDER =
            Comparator.comparingInt(MenuEntry::order).thenComparing(MenuEntry::id);

    private HubMenu() {}

    /** The built-in pages this viewer gets, in menu order. */
    public static List<ControlPanelTab> tabs(ControlPanelRequest request, ControlPanelContent content) {
        return ORDER.stream().filter(tab -> shown(tab, request, content)).toList();
    }

    private static boolean shown(ControlPanelTab tab, ControlPanelRequest request, ControlPanelContent content) {
        boolean admin = request.includeServerSettings();
        return switch (tab) {
            // Everyone may open it, but only admins have it in the menu.
            case SERVER_CONFIGS, MOD_SETTINGS -> admin;
            case PLAYERS -> admin && content.players().isPresent();
            case PERMISSIONS -> admin && content.permissions().isPresent();
            case HISTORY ->
                admin && (content.history().isPresent() || content.snapshots().isPresent());
            case HEALTH ->
                admin
                        && (content.diagnostics().isPresent()
                                || content.restart().isPresent()
                                || content.maintenance().isPresent());
            case AUTOMATION ->
                admin
                        && (content.automation().isPresent()
                                || content.announcements().isPresent());
            case PLAYER_PREFS -> request.includePlayerPreferences();
            case KEYMAPS -> request.includeRegisteredActions();
            // Only for somebody whom Hytale lets use its warp commands, whoever they are.
            case WORLD -> content.showsWorld();
            // Hidden while no mod has added a chapter.
            case GUIDE -> content.showsGuide();
            case HOME, LAND, PEOPLE, MODS, MOD_HUB -> true;
        };
    }

    public static String id(ControlPanelTab tab) {
        return "controlcore:" + Text.slug(tab.label()).replace('_', '-');
    }

    public static Optional<ControlPanelTab> tab(String id) {
        return ORDER.stream()
                .filter(tab -> id(tab).equalsIgnoreCase(id.strip()))
                .findFirst();
    }

    /** The page with what mods show about one player. */
    public static String profile(String playerId) {
        return PROFILE + playerId;
    }

    static Optional<PlayerId> profileOf(String pageId) {
        String id = pageId.strip().toLowerCase(Locale.ROOT);
        if (!id.startsWith(PROFILE)) {
            return Optional.empty();
        }
        try {
            return Optional.of(PlayerId.of(UUID.fromString(id.substring(PROFILE.length()))));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** The same answer for a page that is hidden and one that does not exist. */
    public static <T> Result<T> unknownPage(String pageId) {
        return Result.failure(Error.notFound(
                "Hub.UnknownPage",
                Text.key("controlcore.errors.hub.unknown_page", "There is no page {page} that you can open.")
                        .with("page", pageId)));
    }

    public static MenuEntry entry(ControlPanelTab tab, int count) {
        return new MenuEntry(
                id(tab),
                Text.key("controlcore.tabs." + Text.slug(tab.label()), tab.label()),
                "Pages/ControlCore/Icons/Menu" + tab.label().replace(" ", "") + ".png",
                ORDER.indexOf(tab),
                count);
    }

    public static List<MenuEntry> entries(List<MenuEntry> builtIn, List<MenuEntry> pinned) {
        List<MenuEntry> all = new ArrayList<>(builtIn.stream().sorted(BY_ORDER).toList());
        all.addAll(pinned.stream().sorted(BY_ORDER).toList());
        // The sort keeps the order inside a group, so pinned pages come after the Mod Hub.
        return all.stream().sorted(Comparator.comparing(HubMenu::groupOf)).toList();
    }

    /** The heading above this entry; empty if the entry before it is in the same group. */
    public static Optional<Text> heading(List<MenuEntry> menu, int index) {
        Group group = groupOf(menu.get(index));
        return index > 0 && groupOf(menu.get(index - 1)) == group ? Optional.empty() : Optional.of(group.heading);
    }

    private static Group groupOf(MenuEntry entry) {
        return tab(entry.id())
                .map(tab -> switch (tab) {
                    case HOME, LAND, PEOPLE, WORLD, GUIDE, PLAYER_PREFS, KEYMAPS -> Group.YOU;
                    case MODS, MOD_HUB -> Group.MODS;
                    case SERVER_CONFIGS, PLAYERS, MOD_SETTINGS, PERMISSIONS, HISTORY, HEALTH, AUTOMATION ->
                        Group.SERVER;
                })
                .orElse(Group.MODS);
    }
}
