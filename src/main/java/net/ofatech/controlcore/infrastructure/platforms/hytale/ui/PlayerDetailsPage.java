package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.ui.Anchor;
import com.hypixel.hytale.server.core.ui.DropdownEntryInfo;
import com.hypixel.hytale.server.core.ui.ItemGridSlot;
import com.hypixel.hytale.server.core.ui.LocalizableString;
import com.hypixel.hytale.server.core.ui.Value;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.application.text.PlainText;
import net.ofatech.controlcore.domain.model.players.DeathRule;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.PlayerAdmin;

final class PlayerDetailsPage {

    static final String CHOOSE = "PlayerRuleChoose";
    static final String ITEMS = "PlayerRuleItems";
    static final String WEAR = "PlayerRuleWear";
    static final String SAVE = "PlayerRuleSave";
    static final String BODY = "#PlayerDetailsBody";
    static final String ROOT = BODY + "[0]";

    private static final DeathRule CUSTOM_START = DeathRule.custom(50, 10);
    private static final List<String> SECTIONS = List.of("armor", "hotbar", "utility", "storage", "tools", "backpack");
    private static final int FACTS_PER_LINE = 3;
    private static final int SLOTS_PER_ROW = 9;
    private static final int SLOT_PIXELS = 50;

    private final Translator tr;
    private Optional<PlayersView.Profile> profile = Optional.empty();
    private Optional<DeathRule> draft = Optional.empty();

    PlayerDetailsPage(Translator tr) {
        this.tr = tr;
    }

    boolean isOpen() {
        return profile.isPresent();
    }

    Optional<PlayersView.Entry> entry() {
        return profile.map(PlayersView.Profile::entry);
    }

    void open(PlayersView.Profile shown) {
        if (!entry().map(PlayersView.Entry::id).equals(Optional.of(shown.entry().id()))) {
            draft = Optional.empty();
        }
        profile = Optional.of(shown);
    }

    void close() {
        profile = Optional.empty();
        draft = Optional.empty();
    }

    DeathRule rule() {
        return draft.or(() -> profile.map(PlayersView.Profile::rule)).orElse(DeathRule.DEFAULT);
    }

    Optional<DeathRule> choose(String choice) {
        if (DeathRule.Choice.CUSTOM.id().equals(choice)) {
            if (rule().choice() != DeathRule.Choice.CUSTOM) {
                draft = Optional.of(CUSTOM_START);
            }
            return Optional.empty();
        }
        draft = Optional.empty();
        DeathRule saved = rule();
        return DeathRule.parse(choice).filter(rule -> !rule.equals(saved));
    }

    void slide(String slider, Double position) {
        if (position == null || position.isNaN()) {
            return;
        }
        int percent = (int) Math.round(Math.clamp(position, 0, 100));
        DeathRule now = rule();
        draft = Optional.of(
                ITEMS.equals(slider) ? DeathRule.custom(percent, now.wear()) : DeathRule.custom(now.items(), percent));
    }

    void saved() {
        draft = Optional.empty();
    }

    void showRule(UICommandBuilder commands) {
        if (!isOpen()) {
            return;
        }
        DeathRule rule = rule();
        boolean mayChange = profile.get().mayChangeRule();
        commands.set(ROOT + " #RuleRow.Visible", mayChange);
        commands.set(ROOT + " #Rule.Value", rule.choice().id());
        commands.set(ROOT + " #RuleCustom.Visible", mayChange && rule.choice() == DeathRule.Choice.CUSTOM);
        commands.set(ROOT + " #ItemsSlider.Value", rule.items());
        commands.set(ROOT + " #WearSlider.Value", rule.wear());
        showAmounts(commands);
    }

    void showAmounts(UICommandBuilder commands) {
        commands.set(ROOT + " #ItemsAmount.Text", rule().items() + "%");
        commands.set(ROOT + " #WearAmount.Text", rule().wear() + "%");
    }

    void build(UICommandBuilder commands, UIEventBuilder events) {
        PlayersView.Profile shown = profile.orElseThrow();
        commands.append(BODY, "Pages/ControlCore/PlayerProfile.ui");
        commands.set(ROOT + " #Uuid.Text", shown.entry().id());
        for (int index = 0; index < shown.facts().size(); index++) {
            boolean top = index < FACTS_PER_LINE;
            String line = ROOT + (top ? " #FactsTop" : " #FactsBottom");
            String fact = line + "[" + (top ? index : index - FACTS_PER_LINE) + "]";
            commands.append(line, "Pages/ControlCore/PlayerFact.ui");
            commands.set(fact + " #FactLabel.Text", shown.facts().get(index).label());
            commands.set(fact + " #FactValue.Text", shown.facts().get(index).value());
        }
        commands.set(ROOT + " #Outcome.Text", shown.outcome());
        buildRule(commands, events);
        showRule(commands);

        int next = 1;
        for (String note : shown.notes()) {
            next = line(commands, next, note, false);
        }
        if (shown.maySeeInventory()) {
            next = line(commands, next, tr.t("controlcore.players.details.inventory"), true);
            if (shown.sections().isEmpty()) {
                next = line(commands, next, tr.t("controlcore.players.details.inventory_offline"), false);
            } else {
                next = buildSections(commands, next, shown.sections().get());
            }
        }
        next = line(commands, next, tr.t("controlcore.players.details.chat"), true);
        if (shown.chat().isEmpty()) {
            line(commands, next, tr.t("controlcore.players.details.no_chat"), false);
        }
        for (PlayersView.ChatLine said : shown.chat()) {
            next = line(commands, next, PlainText.clock(said.at()) + "  " + said.text(), false);
        }
    }

    private void buildRule(UICommandBuilder commands, UIEventBuilder events) {
        List<DropdownEntryInfo> choices = new ArrayList<>();
        for (DeathRule.Choice choice : DeathRule.Choice.values()) {
            choices.add(new DropdownEntryInfo(
                    LocalizableString.fromString(tr.t("controlcore.death.choice." + choice.id())), choice.id()));
        }
        commands.set(ROOT + " #RuleTitle.Text", tr.t("controlcore.config.section.on_death"));
        commands.set(ROOT + " #Rule.Entries", choices);
        events.addEventBinding(
                CustomUIEventBindingType.ValueChanged,
                ROOT + " #Rule",
                new EventData().append(PanelAction.KEY, CHOOSE).append(PanelAction.VALUE, ROOT + " #Rule.Value"));
        slider(commands, events, ROOT + " #ItemsSlider", ITEMS);
        slider(commands, events, ROOT + " #WearSlider", WEAR);
        events.addEventBinding(
                CustomUIEventBindingType.Activating, ROOT + " #SaveRule", EventData.of(PanelAction.KEY, SAVE));
    }

    private static void slider(UICommandBuilder commands, UIEventBuilder events, String bar, String action) {
        commands.set(bar + ".Min", 0);
        commands.set(bar + ".Max", 100);
        commands.set(bar + ".Step", 1);
        events.addEventBinding(
                CustomUIEventBindingType.ValueChanged,
                bar,
                new EventData().append(PanelAction.KEY, action).append(PanelAction.NUMBER, bar + ".Value"),
                false);
    }

    private int buildSections(UICommandBuilder commands, int first, List<PlayerAdmin.Section> sections) {
        int next = first;
        for (String id : SECTIONS) {
            for (PlayerAdmin.Section section : sections) {
                if (!section.id().equals(id) || section.capacity() <= 0) {
                    continue;
                }
                String element = BODY + "[" + next++ + "]";
                commands.append(BODY, "Pages/ControlCore/PlayerItems.ui");
                commands.set(element + " #SectionName.Text", tr.t("controlcore.players.section." + id));
                Anchor size = new Anchor();
                size.setWidth(Value.of(SLOTS_PER_ROW * SLOT_PIXELS));
                size.setHeight(Value.of(Math.ceilDiv(section.capacity(), SLOTS_PER_ROW) * SLOT_PIXELS));
                commands.setObject(element + " #Grid.Anchor", size);
                commands.set(
                        element + " #Grid.Slots",
                        slots(section).stream()
                                .map(item -> item.map(
                                                found -> new ItemGridSlot(new ItemStack(found.id(), found.quantity())))
                                        .orElseGet(ItemGridSlot::new))
                                .toArray(ItemGridSlot[]::new));
            }
        }
        return next;
    }

    static List<Optional<PlayerAdmin.Item>> slots(PlayerAdmin.Section section) {
        List<Optional<PlayerAdmin.Item>> slots =
                new ArrayList<>(Collections.nCopies(section.capacity(), Optional.empty()));
        for (PlayerAdmin.Item item : section.items()) {
            if (item.slot() >= 0 && item.slot() < slots.size()) {
                slots.set(item.slot(), Optional.of(item));
            }
        }
        return slots;
    }

    static int line(UICommandBuilder commands, int index, String text, boolean heading) {
        commands.append(
                BODY, heading ? "Pages/ControlCore/PlayerDetailHeading.ui" : "Pages/ControlCore/PlayerDetailLine.ui");
        commands.set(BODY + "[" + index + "].Text", text);
        return index + 1;
    }
}
