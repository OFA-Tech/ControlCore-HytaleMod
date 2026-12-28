package net.ofatech.controlcore.application.hub;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.ofatech.controlcore.api.TeleportRequestsApi;
import net.ofatech.controlcore.application.players.MessageService;
import net.ofatech.controlcore.application.players.ModerationService;
import net.ofatech.controlcore.application.players.TeleportRequestService;
import net.ofatech.controlcore.application.text.ReportTexts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.moderation.PlayerReport;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.result.Result;

/** The other players, for one open panel. */
final class PeoplePage {

    private static final int SEARCH_LENGTH = 40;
    private static final int TEXT_LENGTH = 256;
    private static final int MOST = 30;
    private static final String IGNORING = "controlcore.messages.ignoring";
    private static final String HEARD_AGAIN = "controlcore.messages.heard_again";

    private final PlayerId player;
    private final MessageService messages;
    private final ModerationService moderation;
    private final Players players;
    private final TeleportRequestService teleports;
    private final Translator tr;
    private String search = "";
    /** The report reason chosen for each player the viewer is reporting, keyed by the target's id. */
    private final Map<PlayerId, String> reportReason = new HashMap<>();

    PeoplePage(
            PlayerId player,
            MessageService messages,
            ModerationService moderation,
            TeleportRequestService teleports,
            Players players,
            Translator tr) {
        this.player = player;
        this.messages = messages;
        this.moderation = moderation;
        this.players = players;
        this.teleports = teleports;
        this.tr = tr;
    }

    HomePage.Shown read() {
        Map<String, Function<HubClick, HubReply>> actions = new HashMap<>();
        List<HubElement> elements = new ArrayList<>();
        List<PlayerId> ignored = messages.ignored(player);
        elements.add(HubElement.Paragraph.of(
                "admins", Text.key("controlcore.people.admins", "Messages and chat from admins always arrive.")));
        warnings(player, elements, actions);
        requests(elements, actions);
        messages.lastWriter(player).ifPresent(writer -> {
            elements.add(HubElement.Field.of(
                    "reply",
                    Text.key("controlcore.people.reply", "Reply to {player}").with("player", messages.name(writer)),
                    "",
                    TEXT_LENGTH));
            actions.put("reply", click -> {
                String text = click.value().orElse("");
                return text.isBlank() ? HubReply.none() : echo(messages.reply(player, text), text);
            });
        });
        elements.add(new HubElement.Field(
                "search",
                Text.key("controlcore.people.search", "Search by name"),
                search,
                SEARCH_LENGTH,
                Optional.of(Text.key("controlcore.hub.search_button", "Search"))));
        actions.put("search", click -> {
            search = click.value().orElse("").strip();
            return HubReply.none();
        });
        elements.add(HubElement.Field.of(
                "ignore-name",
                Text.key("controlcore.people.ignore_name", "Ignore a player by name"),
                "",
                SEARCH_LENGTH));
        actions.put("ignore-name", click -> {
            String name = click.value().orElse("").strip();
            return name.isEmpty()
                    ? HubReply.none()
                    : reply(
                            messages.known(name)
                                    .map(other -> messages.ignore(player, other))
                                    .orElseGet(() -> MessageService.failure("Unknown")),
                            IGNORING);
        });

        String wanted = search.toLowerCase(Locale.ROOT);
        List<PlayerInfo> others = players.online().stream()
                .filter(other -> !other.id().equals(player) && !players.hidden(player, other.id()))
                .filter(other -> other.name().toLowerCase(Locale.ROOT).contains(wanted))
                .sorted(Comparator.comparing(PlayerInfo::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        if (others.isEmpty()) {
            elements.add(HubElement.Empty.of("none", Text.key("controlcore.people.none", "Nobody else is online.")));
        } else {
            if (others.size() > MOST) {
                elements.add(HubElement.Paragraph.of(
                        "more",
                        Text.key("controlcore.people.more", "Showing {shown} of {all}. Search to find the others.")
                                .with("shown", MOST)
                                .with("all", others.size())));
            }
            elements.add(grid(others.subList(0, Math.min(MOST, others.size())), ignored, actions));
        }

        if (!ignored.isEmpty()) {
            elements.add(HubElement.Heading.of("ignored", Text.key("controlcore.people.ignored", "You ignore")));
            for (PlayerId other : ignored) {
                String button = "forget:" + other;
                elements.add(HubElement.Buttons.of(
                        "forget-row:" + other,
                        HubButton.of(
                                button,
                                Text.key("controlcore.people.unignore", "Stop ignoring {player}")
                                        .with("player", messages.name(other)))));
                actions.put(button, click -> reply(messages.unignore(player, other), HEARD_AGAIN));
            }
        }
        return new HomePage.Shown(
                List.copyOf(elements),
                click -> Optional.ofNullable(actions.get(click.elementId()))
                        .map(action -> action.apply(click))
                        .orElseGet(HubReply::none));
    }

    private CardGrid grid(
            List<PlayerInfo> others, List<PlayerId> ignored, Map<String, Function<HubClick, HubReply>> actions) {
        List<Card> cards = new ArrayList<>();
        Map<String, List<HubElement>> details = new LinkedHashMap<>();
        for (PlayerInfo other : others) {
            String id = other.id().toString();
            boolean ignoring = ignored.contains(other.id());
            cards.add(Card.of(
                    id,
                    Text.of(other.name()),
                    ignoring ? Text.key("controlcore.people.ignoring", "You ignore them") : Text.of("")));
            List<HubElement> about = new ArrayList<>();
            about.add(HubElement.Heading.of("name:" + id, Text.of(other.name())));
            if (moderation.mayWarn()) {
                warnings(other.id(), about, actions);
            }
            if (moderation.mayReportPlayer(other.id())) {
                report(other.id(), about, actions);
            }
            about.add(HubElement.Field.of(
                    "message:" + id, Text.key("controlcore.people.message", "Message"), "", TEXT_LENGTH));
            actions.put("message:" + id, click -> send(other, click.value().orElse("")));
            about.add(HubElement.Buttons.of(
                    "tp-row:" + id,
                    HubButton.of("goto:" + id, Text.key("controlcore.people.goto", "Go to")),
                    HubButton.of("bring:" + id, Text.key("controlcore.people.bring", "Bring here"))));
            actions.put("goto:" + id, click -> ask(other, false));
            actions.put("bring:" + id, click -> ask(other, true));
            String toggle = (ignoring ? "unignore:" : "ignore:") + id;
            about.add(HubElement.Buttons.of(
                    "ignore-row:" + id,
                    HubButton.of(
                            toggle,
                            ignoring
                                    ? Text.key("controlcore.people.unignore", "Stop ignoring {player}")
                                            .with("player", other.name())
                                    : Text.key("controlcore.people.ignore", "Ignore"))));
            actions.put(
                    toggle,
                    click -> ignoring
                            ? reply(messages.unignore(player, other.id()), HEARD_AGAIN)
                            : reply(messages.ignore(player, other.id()), IGNORING));
            details.put(id, about);
        }
        return CardGrid.of("people", cards).withDetails(details);
    }

    private void warnings(
            PlayerId target, List<HubElement> elements, Map<String, Function<HubClick, HubReply>> actions) {
        boolean own = target.equals(player);
        var warnings = moderation.warnings(target);
        if (warnings.isFailure() && !warnings.error().code().equals("Moderation.NotRead")) {
            return;
        }
        String prefix = "warnings:" + target;
        elements.add(HubElement.Heading.of(
                prefix,
                Text.key(own ? "controlcore.moderation.own_warnings" : "controlcore.moderation.warnings", "Warnings")));
        if (!own) {
            String warn = prefix + ":add";
            elements.add(HubElement.Field.of(
                    warn,
                    Text.key("controlcore.moderation.warning_hint", "Warning reason, up to 200 characters"),
                    "",
                    200));
            actions.put(
                    warn,
                    click -> moderation
                            .warnShown(target, click.value().orElse(""), tr)
                            .fold(
                                    text -> HubReply.of(Text.of(text)),
                                    error -> HubReply.refused(Text.of(tr.error(error)))));
            var notes = moderation.notes(target);
            if (notes.isSuccess()) {
                elements.add(HubElement.Paragraph.of(
                        prefix + ":notes",
                        Text.key("controlcore.moderation.notes_count", "Staff notes: {count}")
                                .with("count", notes.value().size())));
            }
        }
        if (warnings.isFailure()) {
            elements.add(HubElement.Paragraph.of(
                    prefix + ":unreadable",
                    Text.key("controlcore.moderation.warnings_unreadable", "The warnings could not be read.")));
            return;
        }
        if (warnings.value().isEmpty()) {
            elements.add(HubElement.Paragraph.of(
                    prefix + ":empty", Text.key("controlcore.moderation.no_warnings", "No warnings.")));
        }
        for (var warning : warnings.value()) {
            String id = prefix + ":" + warning.id();
            elements.add(HubElement.Paragraph.of(id, Text.of(moderation.warningLine(warning, tr))));
            if (!own) {
                String delete = id + ":delete";
                elements.add(HubElement.Buttons.of(
                        id + ":actions",
                        HubButton.of(delete, Text.key("controlcore.moderation.delete_warning", "Delete warning"))));
                actions.put(
                        delete,
                        click -> moderation
                                .deleteWarning(target, warning.id())
                                .fold(
                                        done -> HubReply.of(Text.of(tr.t("controlcore.moderation.warning_deleted"))),
                                        error -> HubReply.refused(Text.of(tr.error(error)))));
            }
        }
    }

    private void report(PlayerId target, List<HubElement> elements, Map<String, Function<HubClick, HubReply>> actions) {
        String id = target.toString();
        Map<String, Text> reasons = new LinkedHashMap<>();
        for (String reason : PlayerReport.REASONS) {
            reasons.put(reason, ReportTexts.reason(reason));
        }
        String chosen = reportReason.getOrDefault(target, PlayerReport.REASONS.get(0));
        elements.add(HubElement.Dropdown.of(
                "report-reason:" + id, Text.key("controlcore.people.report_reason", "Reason"), chosen, reasons));
        actions.put("report-reason:" + id, click -> {
            reportReason.put(target, click.value().orElse(PlayerReport.REASONS.get(0)));
            return HubReply.none();
        });
        elements.add(new HubElement.Field(
                "report-text:" + id,
                Text.key("controlcore.people.report_text", "Optional text, up to 200 characters"),
                "",
                200,
                Optional.of(Text.key("controlcore.people.report", "Report"))));
        actions.put("report-text:" + id, click -> {
            String reason = reportReason.getOrDefault(target, PlayerReport.REASONS.get(0));
            Result<PlayerReport> filed =
                    moderation.report(player, target, reason, click.value().orElse(""));
            return filed.fold(
                    done -> HubReply.of(
                            Text.of(tr.t("controlcore.moderation.report_filed", "player", messages.name(target)))),
                    error -> HubReply.refused(Text.of(tr.error(error))));
        });
    }

    private void requests(List<HubElement> elements, Map<String, Function<HubClick, HubReply>> actions) {
        List<TeleportRequestsApi.Request> open = teleports.open(player);
        if (open.isEmpty()) {
            return;
        }
        elements.add(HubElement.Heading.of("requests", Text.key("controlcore.people.requests", "Teleport requests")));
        for (TeleportRequestsApi.Request request : open) {
            if (request.from().equals(player)) {
                elements.add(HubElement.Buttons.of(
                        "cancel-row",
                        HubButton.of(
                                "tp-cancel",
                                Text.key("controlcore.people.cancel", "Take back the request to {player}")
                                        .with("player", teleports.name(request.to())))));
                actions.put(
                        "tp-cancel",
                        click -> teleports
                                .cancel(player)
                                .fold(
                                        done -> HubReply.of(Text.of(tr.t("controlcore.teleport.cancelled"))),
                                        error -> HubReply.refused(Text.of(tr.error(error)))));
            } else if (!request.accepted()) {
                PlayerId from = request.from();
                String name = teleports.name(from);
                elements.add(HubElement.Buttons.of(
                        "answer-row:" + from,
                        HubButton.of(
                                "accept:" + from,
                                (request.here()
                                                ? Text.key(
                                                        "controlcore.people.accept_bring",
                                                        "{player} wants you to come: Accept")
                                                : Text.key(
                                                        "controlcore.people.accept_go",
                                                        "{player} wants to come to you: Accept"))
                                        .with("player", name)),
                        HubButton.of(
                                "deny:" + from,
                                Text.key("controlcore.people.deny", "Deny {player}")
                                        .with("player", name))));
                actions.put(
                        "accept:" + from,
                        click -> reply(teleports.accept(player, from), "controlcore.teleport.accepting"));
                actions.put(
                        "deny:" + from, click -> reply(teleports.deny(player, from), "controlcore.teleport.denied"));
            }
        }
    }

    private HubReply ask(PlayerInfo other, boolean here) {
        return teleports
                .ask(player, other.id(), here)
                .fold(
                        done -> HubReply.of(Text.of(tr.t("controlcore.teleport.asked", "player", other.name()))),
                        error -> HubReply.refused(Text.of(tr.error(error))));
    }

    private HubReply send(PlayerInfo other, String text) {
        return text.isBlank() ? HubReply.none() : echo(messages.send(player, other.id(), text), text);
    }

    private HubReply echo(Result<PlayerId> result, String text) {
        return result.fold(
                done -> HubReply.of(
                        Text.of(tr.t("controlcore.messages.to", "player", messages.name(done), "text", text))),
                error -> HubReply.refused(Text.of(tr.error(error))));
    }

    private HubReply reply(Result<PlayerId> result, String key) {
        return result.fold(
                done -> HubReply.of(Text.of(tr.t(key, "player", messages.name(done)))),
                error -> HubReply.refused(Text.of(tr.error(error))));
    }
}
