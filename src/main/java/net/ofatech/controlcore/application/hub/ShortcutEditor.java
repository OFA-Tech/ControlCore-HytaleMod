package net.ofatech.controlcore.application.hub;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.hub.Shortcut;
import net.ofatech.controlcore.domain.model.keys.KeyAction;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;

/** The card on Home where admins change the shortcuts. The page sends one field at a time, so each is saved alone. */
final class ShortcutEditor {

    private static final int NAME_LENGTH = 60;
    private static final int COMMAND_LENGTH = 256;

    private final ShortcutService shortcuts;
    private final Texts texts;

    ShortcutEditor(ShortcutService shortcuts, Texts texts) {
        this.shortcuts = shortcuts;
        this.texts = texts;
    }

    HubElement draw(PlayerId player, Map<String, Function<HubClick, HubReply>> actions) {
        List<HubElement> inside = new ArrayList<>();
        inside.add(HubElement.Field.of(
                "shortcut-new", Text.key("controlcore.hub.shortcut.new", "New command"), "", COMMAND_LENGTH));
        actions.put("shortcut-new", click -> add(player, typedIn(click)));

        List<Card> cards = new ArrayList<>();
        Map<String, List<HubElement>> details = new LinkedHashMap<>();
        for (Shortcut shortcut : shortcuts.list(Optional.of(player))) {
            // Without the mark, so the card stays open when its command is changed.
            String id = "shortcut-edit:" + shortcut.name().toLowerCase(Locale.ROOT);
            cards.add(Card.of(id, Text.of(shortcut.name()), Text.of("/" + shortcut.command())));
            details.put(id, controls(player, shortcut, actions));
        }
        if (!cards.isEmpty()) {
            inside.add(CardGrid.of("shortcut-list", cards).withDetails(details));
        }
        Card card = Card.of(
                "shortcut-edit",
                Text.key("controlcore.hub.shortcut.editor", "Change shortcuts"),
                Text.key("controlcore.hub.shortcut.editor_body", "Add, change or remove command buttons."));
        return CardGrid.of("shortcut-editor", List.of(card)).withDetails(Map.of(card.id(), inside));
    }

    private List<HubElement> controls(
            PlayerId player, Shortcut shortcut, Map<String, Function<HubClick, HubReply>> actions) {
        String mark = "/" + HomePage.mark(shortcut);
        String name = "shortcut-name" + mark;
        String command = "shortcut-command" + mark;
        String confirm = "shortcut-confirm" + mark;
        String remove = "shortcut-remove" + mark;
        actions.put(name, click -> edit(player, shortcut, typedIn(click), shortcut.command(), shortcut.confirm()));
        actions.put(command, click -> edit(player, shortcut, shortcut.name(), typedIn(click), shortcut.confirm()));
        actions.put(
                confirm,
                click -> edit(
                        player, shortcut, shortcut.name(), shortcut.command(), Boolean.parseBoolean(typedIn(click))));
        actions.put(
                remove,
                click -> HomePage.reply(
                        texts,
                        player,
                        shortcuts.remove(shortcut.name(), Optional.of(player)),
                        Text.key("controlcore.hub.shortcut.removed", "Shortcut {name} was removed.")
                                .with("name", shortcut.name())));
        return List.of(
                HubElement.Field.of(
                        name, Text.key("controlcore.hub.shortcut.name", "Name"), shortcut.name(), NAME_LENGTH),
                HubElement.Field.of(
                        command,
                        Text.key("controlcore.hub.shortcut.command", "Command"),
                        shortcut.command(),
                        COMMAND_LENGTH),
                HubElement.Toggle.of(
                        confirm,
                        Text.key("controlcore.hub.shortcut.confirm", "Ask before running"),
                        shortcut.confirm()),
                HubElement.Buttons.of(
                        "shortcut-buttons" + mark,
                        HubButton.of(remove, Text.key("controlcore.ui.remove", "Remove"))
                                .dangerous()));
    }

    /** Asks first until the admin switches that off, because the new button is on Home at once. */
    private HubReply add(PlayerId player, String command) {
        Result<Shortcut> typed = ShortcutService.typed(KeyAction.normalizeCommand(command), command, true);
        Result<Void> added =
                typed.isSuccess() ? shortcuts.add(typed.value(), Optional.of(player)) : Result.failure(typed.error());
        return HomePage.reply(
                texts,
                player,
                added,
                Text.key("controlcore.hub.shortcut.added", "Shortcut {name} was added to Home.")
                        .with("name", KeyAction.normalizeCommand(command)));
    }

    private HubReply edit(PlayerId player, Shortcut before, String name, String command, boolean confirm) {
        Result<Shortcut> typed = ShortcutService.typed(name, command, confirm);
        Result<Void> changed = typed.isSuccess()
                ? shortcuts.edit(before.name(), typed.value(), Optional.of(player))
                : Result.failure(typed.error());
        return HomePage.reply(
                texts,
                player,
                changed,
                Text.key("controlcore.hub.shortcut.changed", "Shortcut {name} was changed.")
                        .with("name", before.name()));
    }

    private static String typedIn(HubClick click) {
        return click.value().orElse("");
    }
}
