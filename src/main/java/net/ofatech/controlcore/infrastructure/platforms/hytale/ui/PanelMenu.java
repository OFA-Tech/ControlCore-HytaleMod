package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.ui.Value;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import java.util.List;
import net.ofatech.controlcore.application.hub.HubMenu;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.hub.MenuEntry;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;

/** The menu on the left of the control panel: its rows, their events and which one is lit. */
final class PanelMenu {

    static final String MENU_ENTRY = "MenuEntry.ui";
    static final String TAB_PREFIX = "Tab:";

    private final Look look;
    private final Translator tr;
    private final HubView hub;
    private final List<PanelTab> tabs;
    private List<MenuEntry> menu = List.of();

    PanelMenu(Look look, Translator tr, HubView hub, List<PanelTab> tabs) {
        this.look = look;
        this.tr = tr;
        this.hub = hub;
        this.tabs = tabs;
    }

    void build(UICommandBuilder commands, UIEventBuilder events) {
        menu = HubMenu.entries(
                tabs.stream()
                        .map(tab -> HubMenu.entry(tab.tab, tab == PanelTab.HOME ? hub.waiting() : 0))
                        .toList(),
                hub.pinned());
        commands.set("#Menu.Visible", menu.size() > 1);
        for (int index = 0; index < menu.size(); index++) {
            MenuEntry entry = menu.get(index);
            String row = menuRow(index);
            commands.append("#Menu", look.layout(MENU_ENTRY));
            HubMenu.heading(menu, index).ifPresent(heading -> {
                commands.set(row + " #Heading.Visible", true);
                commands.set(row + " #HeadingText.Text", tr.translate(heading));
            });
            if (!entry.icon().isBlank()) {
                commands.set(row + " #Icon.Background", entry.icon());
            }
            commands.set(row + " #Name.Text", tr.translate(entry.name()));
            commands.set(row + " #Badge.Visible", !entry.badge().isEmpty());
            commands.set(row + " #Badge.Text", entry.badge());
            events.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    row + " #Open",
                    HubMenu.tab(entry.id())
                            .map(tab -> EventData.of(
                                    PanelAction.KEY,
                                    TAB_PREFIX + PanelTab.of(tab).name()))
                            .orElseGet(() -> new EventData()
                                    .append(PanelAction.KEY, HubPageTab.OPEN)
                                    .append(PanelAction.ID, entry.id())));
        }
    }

    /** Lights the row of the selected tab, or of the mod's page that the hub shows. */
    void light(UICommandBuilder commands, PanelTab selected) {
        String current = selected == PanelTab.MOD_HUB
                        && menu.stream().anyMatch(entry -> entry.id().equals(hub.pageId()))
                ? hub.pageId()
                : HubMenu.id(selected.tab);
        for (int index = 0; index < menu.size(); index++) {
            boolean on = menu.get(index).id().equals(current);
            String row = menuRow(index);
            commands.set(row + " #Edge.Visible", on);
            commands.set(row + " #Open.Style", Value.ref(look.kit(), on ? "MenuOnStyle" : "MenuStyle"));
            commands.set(row + " #Name.Style", Value.ref(look.kit(), on ? "MenuLabelOn" : "MenuLabel"));
        }
    }

    private static String menuRow(int index) {
        return "#Menu[" + index + "]";
    }
}
