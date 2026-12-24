package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.ui.DropdownEntryInfo;
import com.hypixel.hytale.server.core.ui.LocalizableString;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.application.hub.HubMenu;
import net.ofatech.controlcore.application.text.PlainText;
import net.ofatech.controlcore.domain.model.players.DeathRule;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;

final class PlayerDetailsPage {

    static final String CHOOSE = "PlayerRuleChoose";
    static final String ITEMS = "PlayerRuleItems";
    static final String WEAR = "PlayerRuleWear";
    static final String SAVE = "PlayerRuleSave";
    static final String OPEN_INVENTORY = "PlayerOpenInventory";
    static final String BODY = "#PlayerDetailsBody";
    static final String ROOT = BODY + "[0]";

    private static final int FACTS_PER_LINE = 3;

    private final Look look;
    private final Translator tr;
    private Optional<PlayersView.Profile> profile = Optional.empty();
    private Optional<DeathRule> draft = Optional.empty();

    PlayerDetailsPage(Look look, Translator tr) {
        this.look = look;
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
        return draft.or(this::savedRule).orElse(DeathRule.DEFAULT);
    }

    boolean unsaved() {
        return !draft.or(this::savedRule).equals(savedRule());
    }

    private Optional<DeathRule> savedRule() {
        return profile.map(PlayersView.Profile::rule);
    }

    void choose(String choice) {
        if (!DeathRule.Choice.CUSTOM.id().equals(choice)) {
            draft = DeathRule.parse(choice).or(() -> draft);
        } else if (rule().choice() != DeathRule.Choice.CUSTOM) {
            draft = savedRule()
                    .filter(saved -> saved.choice() == DeathRule.Choice.CUSTOM)
                    .or(() -> Optional.of(DeathRule.CUSTOM_START));
        }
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

    /** A choice made while the save was running stays unsaved. */
    void saved(DeathRule rule) {
        draft = draft.filter(chosen -> !chosen.equals(rule));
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
        commands.set(ROOT + " #SaveRule.Visible", unsaved());
    }

    void build(UICommandBuilder commands, UIEventBuilder events, boolean fromMods) {
        PlayersView.Profile shown = profile.orElseThrow();
        commands.append(BODY, look.layout("PlayerProfile.ui"));
        commands.set(ROOT + " #Uuid.Text", shown.entry().id());
        for (int index = 0; index < shown.facts().size(); index++) {
            boolean top = index < FACTS_PER_LINE;
            String line = ROOT + (top ? " #FactsTop" : " #FactsBottom");
            String fact = line + "[" + (top ? index : index - FACTS_PER_LINE) + "]";
            commands.append(line, look.layout("PlayerFact.ui"));
            commands.set(fact + " #FactLabel.Text", shown.facts().get(index).label());
            commands.set(fact + " #FactValue.Text", shown.facts().get(index).value());
        }
        commands.set(ROOT + " #Outcome.Text", shown.outcome());
        commands.set(ROOT + " #OpenInventory.Visible", shown.entry().online() && shown.maySeeInventory());
        events.addEventBinding(
                CustomUIEventBindingType.Activating,
                ROOT + " #OpenInventory",
                new EventData()
                        .append(PanelAction.KEY, OPEN_INVENTORY)
                        .append(PanelAction.ID, shown.entry().id()));
        commands.set(ROOT + " #FromMods.Visible", fromMods);
        events.addEventBinding(
                CustomUIEventBindingType.Activating,
                ROOT + " #FromMods",
                new EventData()
                        .append(PanelAction.KEY, HubPageTab.OPEN)
                        .append(PanelAction.ID, HubMenu.profile(shown.entry().id())));
        buildRule(commands, events);
        showRule(commands);

        int next = 1;
        for (String note : shown.notes()) {
            next = line(commands, next, note, false);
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

    int line(UICommandBuilder commands, int index, String text, boolean heading) {
        commands.append(BODY, look.layout(heading ? "PlayerDetailHeading.ui" : "PlayerDetailLine.ui"));
        commands.set(BODY + "[" + index + "].Text", text);
        return index + 1;
    }
}
