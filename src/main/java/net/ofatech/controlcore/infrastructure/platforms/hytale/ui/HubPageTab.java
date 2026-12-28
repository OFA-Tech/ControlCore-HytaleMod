package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.ui.Anchor;
import com.hypixel.hytale.server.core.ui.DropdownEntryInfo;
import com.hypixel.hytale.server.core.ui.LocalizableString;
import com.hypixel.hytale.server.core.ui.Value;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import net.ofatech.controlcore.application.hub.HubMenu;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.ControlPanelContent;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.avatar.AvatarRequest;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingScope;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;

/** The Mod Hub and the pages of mods. Every element of a page is one child of the list, in the same order. */
final class HubPageTab {

    /** Opens the page in {@link PanelAction#id}; the menu uses it for pinned pages. */
    static final String OPEN = "HubOpen";

    private static final String CLICK = "HubClick";
    private static final String TYPED = "HubTyped";
    private static final String BACK = "HubBack";
    private static final String LIST = "#HubList";
    private static final String HOME = HubMenu.id(ControlPanelTab.HOME);
    private static final String MOD_HUB = HubMenu.id(ControlPanelTab.MOD_HUB);
    private static final Text GONE = Text.key("controlcore.hub.gone", "That is no longer available.");
    private static final int BAR_WIDTH = 400;
    private static final int HOME_BAR_WIDTH = 220;
    private static final int BAR_HEIGHT = 14;
    private static final int URGENT_MILLIS = 30_000;

    interface Host {
        /**
         * Sends what the tab drew, with the menu and the selected page brought up to date. The notice is in the
         * footer; it is also given here in case another page has taken over.
         */
        void showHub(UICommandBuilder commands, UIEventBuilder events, String notice);

        /** @return false if this panel does not have the page */
        boolean showBuiltIn(ControlPanelTab tab, String notice);

        void send(UICommandBuilder update);

        void later(Runnable work);

        PlayerRef viewer();
    }

    private record TimeLeft(String row, Text words) {}

    private final Look look;
    private final HubView hub;
    private final Translator tr;
    private final Host host;
    private final Map<PanelSection, SettingsSection> sections = new EnumMap<>(PanelSection.class);
    private final Map<PanelSection, SectionState> states = new EnumMap<>(PanelSection.class);
    private final SettingRowEditor rows;
    private final Map<String, TimeLeft> times = new HashMap<>();
    private String drawnPlace = "";
    private int generation;

    <H extends Host & SettingRowEditor.Host> HubPageTab(
            Look look, ControlPanelContent content, PlayerId viewer, H host, Log log) {
        this.look = look;
        this.hub = content.hub();
        this.tr = content.translator();
        this.host = host;
        addSection(PanelSection.HUB_SERVER, SettingScope.SERVER, content, viewer);
        addSection(PanelSection.HUB_PLAYER, SettingScope.PLAYER, content, viewer);
        this.rows = new SettingRowEditor(
                look, sections, states, content.pendingRestart(), content.defaults(), tr, host, log);
    }

    private void addSection(PanelSection key, SettingScope scope, ControlPanelContent content, PlayerId viewer) {
        sections.put(key, new SettingsSection(content.settings(), scope, Optional.of(viewer), "", tr));
        states.put(key, new SectionState());
    }

    List<Subscription> listen() {
        return sections.entrySet().stream()
                .map(entry -> entry.getValue()
                        .listen(change -> rows.onSettingChanged(entry.getKey(), entry.getValue(), change)))
                .toList();
    }

    void build(UICommandBuilder commands, UIEventBuilder events) {
        events.addEventBinding(CustomUIEventBindingType.Activating, "#HubBack", EventData.of(PanelAction.KEY, BACK));
        HubView.View view = hub.current();
        draw(view.closed() ? hub.open(MOD_HUB) : view, commands, events);
    }

    boolean handle(PanelAction action) {
        for (Map.Entry<PanelSection, SettingsSection> section : sections.entrySet()) {
            if (section.getKey().name().equals(action.section)) {
                rows.handle(section.getKey(), section.getValue(), action.name(), action);
                return true;
            }
        }
        switch (action.name()) {
            case CLICK ->
                hub.click(text(action.section), text(action.item), text(action.id), value(action))
                        .ifPresent(next -> {
                            // The dropdown already shows its new value; a redraw would discard the unsent report text.
                            if (!text(action.id).startsWith("report-reason:")
                                    || !next.pageId().equals("controlcore:people")
                                    || !next.notice().isEmpty()) {
                                show(next);
                            }
                        });
            case TYPED -> hub.typed(text(action.section), text(action.item), text(action.id), text(action.value));
            case BACK -> show(hub.back());
            case OPEN -> open(text(action.id));
            default -> {
                return false;
            }
        }
        return true;
    }

    /** Draws the page again, with an answer in the footer. */
    void redraw(String notice) {
        show(hub.current(), notice);
    }

    /** Changes only the texts that say how long an item still waits. */
    void showTimesLeft() {
        if (times.isEmpty()) {
            return;
        }
        Map<String, Text> now = hub.timesLeft();
        UICommandBuilder update = new UICommandBuilder();
        boolean changed = false;
        for (Map.Entry<String, TimeLeft> shown : times.entrySet()) {
            Text words = now.getOrDefault(shown.getKey(), GONE);
            String row = shown.getValue().row();
            if (!words.equals(shown.getValue().words())) {
                update.set(row + " #State.Text", tr.translate(words));
                shown.setValue(new TimeLeft(row, words));
                changed = true;
            }
        }
        if (changed) {
            host.send(update);
        }
    }

    void openModHub() {
        open(MOD_HUB);
    }

    void open(String pageId) {
        show(hub.open(pageId));
    }

    private void show(HubView.View next) {
        show(next, next.notice());
    }

    private void show(HubView.View next, String notice) {
        if (next.builtIn().isPresent() && host.showBuiltIn(next.builtIn().get(), notice)) {
            return;
        }
        UICommandBuilder commands = new UICommandBuilder();
        UIEventBuilder events = new UIEventBuilder();
        draw(next.closed() ? hub.open(MOD_HUB) : next, commands, events);
        SettingRowEditor.footer(commands, notice);
        host.showHub(commands, events, notice);
    }

    private static String text(String sent) {
        return sent == null ? "" : sent;
    }

    private static Optional<String> value(PanelAction action) {
        if (action.checked != null) {
            return Optional.of(action.checked.toString());
        }
        return action.number != null ? Optional.of(action.number.toString()) : Optional.ofNullable(action.value);
    }

    private void draw(HubView.View view, UICommandBuilder commands, UIEventBuilder events) {
        states.values().forEach(SectionState::startBuild);
        commands.set("#HubTitle.Text", tr.translate(view.title()));
        commands.set("#HubBack.Visible", view.canGoBack());
        commands.clear(LIST);
        generation++;
        times.clear();
        Map<String, Text> left = hub.timesLeft();
        boolean home = view.pageId().equals(HOME) && view.cardId().isEmpty();
        if (home) {
            commands.append(LIST, look.layout("Home.ui"));
        }
        Map<String, Integer> drawn = new HashMap<>();
        // Slate keeps its stacked rows; every other look puts one waiting item into one box.
        boolean boxes = home && !look.equals(Look.SLATE);
        String boxed = "";
        String box = "";
        String squares = "";
        int square = 0;
        for (int index = 0; index < view.elements().size(); index++) {
            HubElement element = view.elements().get(index);
            String place = home ? view.placeOf(element.id()) : "";
            String list = home ? LIST + "[0] #" + (place.isEmpty() ? "More" : place) : LIST;
            if (!boxed.isEmpty() && element.id().startsWith(boxed)) {
                drawIntoBox(view, element, box, commands, events);
                continue;
            }
            String row = list + "[" + (drawn.merge(list, 1, Integer::sum) - 1) + "]";
            rows.place(index, row);
            if (boxes && place.equals("Waiting") && element instanceof HubElement.Card card) {
                boxed = card.id() + "/";
                box = row;
                drawBox(card, list, row, commands);
            } else if (boxes && place.equals("Tracked") && element instanceof HubElement.CardGrid grid) {
                boxed = "tracked/progress";
                box = row;
                drawTracked(view, grid.cards().getFirst(), list, row, commands, events);
            } else if (boxes && place.equals("ComingUp") && element instanceof HubElement.CardGrid grid) {
                // The only element of its place, so its several rows shift nothing after it.
                drawComingUp(view, grid, list, drawn.get(list) - 1, commands, events);
            } else if (boxes && place.equals("People") && element instanceof HubElement.Person person) {
                if (squares.isEmpty()) {
                    squares = row;
                    commands.append(list, look.layout("HomeSquares.ui"));
                } else {
                    // Every further person goes into the same row of the list.
                    drawn.merge(list, -1, Integer::sum);
                }
                drawSquare(person, squares, square++, commands);
            } else {
                draw(view, element, index, list, row, commands, events);
            }
            if (boxes && element.id().equals("waiting")) {
                commands.set(row + " #Count.Visible", true);
                commands.set(row + " #Count.Text", number(waitingItems(view)));
            }
            if (left.containsKey(element.id())) {
                times.put(element.id(), new TimeLeft(row, left.get(element.id())));
            }
        }
        String place = view.pageId() + "\n" + view.cardId();
        if (!drawnPlace.isEmpty()
                && !drawnPlace.equals(place)
                && !view.elements().isEmpty()) {
            commands.set(LIST + ".ScrollChildIndexIntoView", 0);
        }
        drawnPlace = place;
    }

    private void drawBox(HubElement.Card card, String list, String box, UICommandBuilder commands) {
        commands.append(list, look.layout("HomeWaiting.ui"));
        commands.set(box + " #Title.Text", tr.translate(card.title()));
        commands.set(box + " #Body.Text", tr.translate(card.body()));
        commands.set(box + " #State.Text", tr.translate(card.state()));
    }

    private static long waitingItems(HubView.View view) {
        return view.elements().stream()
                .filter(element -> element instanceof HubElement.Card
                        && view.placeOf(element.id()).equals("Waiting"))
                .count();
    }

    private void drawTracked(
            HubView.View view,
            HubElement.Card card,
            String list,
            String box,
            UICommandBuilder commands,
            UIEventBuilder events) {
        commands.append(list, look.layout("HomeTracked.ui"));
        commands.set(box + " #Title.Text", tr.translate(card.title()));
        commands.set(box + " #Body.Text", tr.translate(card.body()));
        card.button().ifPresent(button -> {
            commands.append(box + " #Answers", look.layout("HubButton.ui"));
            drawButton(view, button, box + " #Answers[0]", commands, events);
        });
    }

    /** The heading, the next three with their times on the right, and the way to the whole list. */
    private void drawComingUp(
            HubView.View view,
            HubElement.CardGrid grid,
            String list,
            int first,
            UICommandBuilder commands,
            UIEventBuilder events) {
        HubElement.Card all = grid.cards().getFirst();
        commands.append(list, look.layout("HubHeading.ui"));
        commands.set(list + "[" + first + "] #Text.Text", tr.translate(all.title()));
        int at = first + 1;
        for (HubElement entry : soon(grid)) {
            HubElement.Card line = (HubElement.Card) entry;
            commands.append(list, look.layout("HomeLine.ui"));
            commands.set(list + "[" + at + "] #Text.Text", tr.translate(line.title()));
            commands.set(list + "[" + at + "] #Value.Text", tr.translate(line.corner()));
            at++;
        }
        commands.append(list, look.layout("HomeOpen.ui"));
        events.addEventBinding(CustomUIEventBindingType.Activating, list + "[" + at + "] #Open", click(view, all.id()));
    }

    private static List<HubElement> soon(HubElement.CardGrid grid) {
        List<HubElement> all = grid.details().get(grid.cards().getFirst().id());
        return all.subList(0, Math.min(3, all.size()));
    }

    private void drawSquare(HubElement.Person person, String squares, int at, UICommandBuilder commands) {
        commands.append(squares + " #Squares", look.layout("HomeSquare.ui"));
        String square = squares + " #Squares[" + at + "]";
        commands.set(square + " #Square.TooltipText", person.player().name());
        drawPerson(person, square, commands);
    }

    // Only Home has places, and the only bars ControlCore puts among its waiting items are their time bars.
    private static boolean isTimeBar(HubView.View view, HubElement.Progress bar) {
        return view.placeOf(bar.id()).equals("Waiting");
    }

    /** The bar, the sender and the answers of the box that is being filled. */
    private void drawIntoBox(
            HubView.View view, HubElement element, String box, UICommandBuilder commands, UIEventBuilder events) {
        switch (element) {
            case HubElement.Progress goal
            when !isTimeBar(view, goal) -> {
                commands.set(
                        box + " #Value.Text",
                        tr.t("controlcore.hub.tracking.of", "done", number(goal.value()), "total", number(goal.max())));
                commands.set(box + " #Bar.Visible", true);
                commands.setObject(box + " #Fill.Anchor", bar(barWidth(goal, HOME_BAR_WIDTH)));
            }
            case HubElement.Progress time -> {
                boolean urgent = time.value() <= URGENT_MILLIS;
                commands.set(box + " #Bar.Visible", true);
                commands.setObject(
                        box + (urgent ? " #Late.Anchor" : " #Fill.Anchor"), bar(barWidth(time, HOME_BAR_WIDTH)));
                if (urgent) {
                    commands.set(box + " #State.Style", Value.ref(look.kit(), "CardTitleRed"));
                }
            }
            case HubElement.Person sender -> {
                commands.set(box + " #Picture.Visible", true);
                commands.set(box + " #Text.Visible", true);
                drawPerson(sender, box, commands);
            }
            case HubElement.Buttons answers -> {
                for (int button = 0; button < answers.buttons().size(); button++) {
                    commands.append(box + " #Answers", look.layout("HubButton.ui"));
                    String place = box + " #Answers[" + button + "]";
                    drawButton(view, answers.buttons().get(button), place, commands, events);
                }
            }
            default -> throw new IllegalStateException("Not part of a box: " + element.id());
        }
    }

    private void drawPerson(HubElement.Person person, String row, UICommandBuilder commands) {
        String name = person.player().name();
        commands.set(row + " #Text.Text", tr.translate(person.text()));
        commands.set(row + " #Initial.Text", name.substring(0, 1).toUpperCase(Locale.ROOT));
        if (!hub.showsHeads()) {
            return;
        }
        int drawn = generation;
        hub.picture(person.player().id(), AvatarRequest.Shot.HEAD)
                .thenAccept(found -> found.ifPresent(avatar -> host.later(() -> {
                    if (drawn != generation) {
                        return;
                    }
                    UICommandBuilder update = new UICommandBuilder();
                    update.set(row + " #Head.Background", avatar.texturePath());
                    update.set(row + " #Head.Visible", true);
                    update.set(row + " #Initial.Visible", false);
                    host.send(update);
                })));
    }

    private void draw(
            HubView.View view,
            HubElement element,
            int index,
            String list,
            String row,
            UICommandBuilder commands,
            UIEventBuilder events) {
        if (element instanceof HubElement.SettingRow setting && drawSetting(setting, index, commands, events)) {
            return;
        }
        boolean narrow = view.pageId().equals(HOME) && element instanceof HubElement.Progress;
        commands.append(list, look.layout(narrow ? "HomeProgress.ui" : layoutOf(element)));
        switch (element) {
            case HubElement.Heading heading -> commands.set(row + " #Text.Text", tr.translate(heading.text()));
            case HubElement.Paragraph paragraph -> commands.set(row + " #Text.Text", tr.translate(paragraph.text()));
            case HubElement.Items items ->
                commands.set(
                        row + " #Text.Text",
                        items.lines().stream()
                                .map(line -> "- " + tr.translate(line))
                                .collect(Collectors.joining("\n")));
            case HubElement.SettingRow setting ->
                commands.set(row + " #Text.Text", tr.t("controlcore.hub.no_setting", "id", setting.settingId()));
            case HubElement.Fact fact -> {
                commands.set(row + " #Label.Text", tr.translate(fact.label()));
                commands.set(row + " #Value.Text", tr.translate(fact.value()));
            }
            case HubElement.Progress progress -> {
                commands.set(row + " #Label.Text", tr.translate(progress.label()));
                // A waiting item's bar is time; its card already says how much is left.
                boolean time = isTimeBar(view, progress);
                commands.set(
                        row + " #Value.Text", time ? "" : number(progress.value()) + " / " + number(progress.max()));
                commands.setObject(row + " #Fill.Anchor", bar(barWidth(progress, narrow ? HOME_BAR_WIDTH : BAR_WIDTH)));
            }
            case HubElement.Person person -> drawPerson(person, row, commands);
            case HubElement.Card card -> drawCard(view, card, false, row, commands, events);
            case HubElement.CardGrid grid -> {
                commands.set(row + " #Total.Visible", grid.total().isPresent());
                grid.total()
                        .ifPresent(total -> commands.set(
                                row + " #Total.Text",
                                tr.t(
                                        "controlcore.hub.total",
                                        "count",
                                        grid.cards().size(),
                                        "total",
                                        total)));
                for (int card = 0; card < grid.cards().size(); card++) {
                    HubElement.Card shown = grid.cards().get(card);
                    commands.append(row + " #Cards", look.layout("HubCard.ui"));
                    boolean opens = grid.details().containsKey(shown.id());
                    drawCard(view, shown, opens, row + " #Cards[" + card + "]", commands, events);
                }
            }
            case HubElement.Buttons buttons -> {
                for (int button = 0; button < buttons.buttons().size(); button++) {
                    commands.append(row + " #Buttons", look.layout("HubButton.ui"));
                    String place = row + " #Buttons[" + button + "]";
                    drawButton(view, buttons.buttons().get(button), place, commands, events);
                }
            }
            case HubElement.Empty empty -> {
                commands.set(row + " #Text.Text", tr.translate(empty.text()));
                empty.button().ifPresent(button -> drawButton(view, button, row, commands, events));
            }
            case HubElement.Toggle toggle -> {
                commands.set(row + " #Label.Text", tr.translate(toggle.label()));
                commands.set(row + " #Input.Value", toggle.on());
                events.addEventBinding(
                        CustomUIEventBindingType.ValueChanged,
                        row + " #Input",
                        click(view, toggle.id()).append(PanelAction.CHECKED, row + " #Input.Value"));
            }
            case HubElement.Slider slider -> {
                commands.set(row + " #Label.Text", tr.translate(slider.label()));
                commands.set(row + " #Input.Min", (float) slider.min());
                commands.set(row + " #Input.Max", (float) slider.max());
                commands.set(row + " #Input.Step", (float) slider.step());
                commands.set(row + " #Input.Value", (float) slider.value());
                commands.set(row + " #Value.Text", number(slider.value()));
                events.addEventBinding(
                        CustomUIEventBindingType.MouseButtonReleased,
                        row + " #Input",
                        click(view, slider.id()).append(PanelAction.NUMBER, row + " #Input.Value"));
            }
            case HubElement.Dropdown dropdown -> {
                commands.set(row + " #Label.Text", tr.translate(dropdown.label()));
                commands.set(
                        row + " #Input.Entries",
                        dropdown.options().entrySet().stream()
                                .map(option -> new DropdownEntryInfo(
                                        LocalizableString.fromString(tr.translate(option.getValue())), option.getKey()))
                                .toList());
                commands.set(row + " #Input.Value", dropdown.value());
                events.addEventBinding(
                        CustomUIEventBindingType.ValueChanged,
                        row + " #Input",
                        click(view, dropdown.id()).append(PanelAction.VALUE, row + " #Input.Value"));
            }
            case HubElement.Field field -> {
                commands.set(row + " #Label.Text", tr.translate(field.label()));
                commands.set(row + " #Input.Value", field.value());
                commands.set(row + " #Save.Disabled", hub.pending(field.id()));
                field.submitLabel().ifPresent(label -> commands.set(row + " #Save.Text", tr.translate(label)));
                // Unlocked, so typing is not blocked while the text is kept.
                events.addEventBinding(
                        CustomUIEventBindingType.ValueChanged,
                        row + " #Input",
                        new EventData()
                                .append(PanelAction.KEY, TYPED)
                                .append(PanelAction.SECTION, view.pageId())
                                .append(PanelAction.ITEM, view.cardId())
                                .append(PanelAction.ID, field.id())
                                .append(PanelAction.VALUE, row + " #Input.Value"),
                        false);
                events.addEventBinding(
                        CustomUIEventBindingType.Activating,
                        row + " #Save",
                        click(view, field.id()).append(PanelAction.VALUE, row + " #Input.Value"));
            }
        }
    }

    /** @return false if there is no such setting, or this player may not see it */
    private boolean drawSetting(
            HubElement.SettingRow element, int index, UICommandBuilder commands, UIEventBuilder events) {
        SettingId id = SettingId.of(element.settingId());
        for (Map.Entry<PanelSection, SettingsSection> section : sections.entrySet()) {
            Optional<SettingsSection.Row> row = section.getValue().row(id);
            if (row.isPresent()) {
                rows.buildRow(section.getKey(), section.getValue(), row.get(), index, commands, events);
                return true;
            }
        }
        return false;
    }

    private void drawCard(
            HubView.View view,
            HubElement.Card card,
            boolean opens,
            String element,
            UICommandBuilder commands,
            UIEventBuilder events) {
        commands.set(element + " #Title.Text", tr.translate(card.title()));
        commands.set(element + " #Title.Style", Value.ref(look.kit(), titleStyle(card.accent())));
        commands.set(element + " #Corner.Text", tr.translate(card.corner()));
        commands.set(element + " #Body.Text", tr.translate(card.body()));
        commands.set(element + " #State.Text", tr.translate(card.state()));
        commands.set(element + " #Open.Visible", opens);
        if (opens) {
            events.addEventBinding(CustomUIEventBindingType.Activating, element + " #Open", click(view, card.id()));
        }
        card.button().ifPresent(button -> drawButton(view, button, element, commands, events));
    }

    private void drawButton(
            HubView.View view, HubButton button, String element, UICommandBuilder commands, UIEventBuilder events) {
        commands.set(element + " #Act.Visible", true);
        commands.set(element + " #Act.Text", tr.translate(button.label()));
        commands.set(element + " #Act.Disabled", button.unavailable().isPresent() || hub.pending(button.id()));
        commands.set(element + " #Why.Visible", button.unavailable().isPresent());
        button.unavailable().ifPresent(why -> commands.set(element + " #Why.Text", tr.translate(why)));
        if (button.unavailable().isEmpty()) {
            events.addEventBinding(CustomUIEventBindingType.Activating, element + " #Act", click(view, button.id()));
        }
    }

    /** Says where it was drawn, so that a late click does nothing on another page. */
    private static EventData click(HubView.View view, String elementId) {
        return new EventData()
                .append(PanelAction.KEY, CLICK)
                .append(PanelAction.SECTION, view.pageId())
                .append(PanelAction.ITEM, view.cardId())
                .append(PanelAction.ID, elementId);
    }

    static String layoutOf(HubElement element) {
        return switch (element) {
            case HubElement.Heading heading -> "HubHeading.ui";
            case HubElement.Paragraph paragraph -> "HubText.ui";
            case HubElement.Items items -> "HubText.ui";
            // Only for a setting that cannot be shown; the others get the row of their type.
            case HubElement.SettingRow setting -> "HubText.ui";
            case HubElement.Fact fact -> "HubFact.ui";
            case HubElement.Person person -> "HubPerson.ui";
            case HubElement.Progress progress -> "HubProgress.ui";
            case HubElement.Card card -> "HubCard.ui";
            case HubElement.CardGrid grid -> "HubGrid.ui";
            case HubElement.Buttons buttons -> "HubButtons.ui";
            case HubElement.Toggle toggle -> "HubToggle.ui";
            case HubElement.Slider slider -> "HubSlider.ui";
            case HubElement.Dropdown dropdown -> "HubDropdown.ui";
            case HubElement.Field field -> "HubField.ui";
            case HubElement.Empty empty -> "HubEmpty.ui";
        };
    }

    static String titleStyle(HubElement.Accent accent) {
        if (accent == HubElement.Accent.NONE) {
            return "CardTitle";
        }
        String name = accent.name();
        return "CardTitle" + name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT);
    }

    static int barWidth(HubElement.Progress progress, int full) {
        return (int) Math.round(progress.fraction() * full);
    }

    private static Anchor bar(int width) {
        Anchor anchor = new Anchor();
        anchor.setLeft(Value.of(0));
        anchor.setTop(Value.of(0));
        anchor.setWidth(Value.of(width));
        anchor.setHeight(Value.of(BAR_HEIGHT));
        return anchor;
    }

    private static String number(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }
}
