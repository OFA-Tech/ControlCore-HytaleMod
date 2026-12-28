package net.ofatech.controlcore.application.hub;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import net.ofatech.controlcore.api.ClaimsApi.Problem;
import net.ofatech.controlcore.application.claims.ClaimDesk;
import net.ofatech.controlcore.application.claims.ClaimService;
import net.ofatech.controlcore.application.frequencies.FrequencyService;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.claim.Claim;
import net.ofatech.controlcore.domain.model.claim.Trust;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.result.Result;

/**
 * The land for one open panel, which remembers what its player searched for, the claim name they typed, and for an
 * admin whom they want to give a claim to or set a limit for.
 */
final class LandPage {

    private static final int NAME_LENGTH = 40;
    private static final int PLAYER_LENGTH = 40;
    private static final int MOST = 30;

    private final PlayerId player;
    private final ClaimDesk desk;
    private final Translator tr;
    private final FrequencyPart frequencies;
    private final Map<String, String> giving = new HashMap<>();
    private String search = "";
    private String claimName = "";
    private String limitFor = "";
    private ClaimDesk.Held givingUp;

    LandPage(PlayerId player, ClaimDesk desk, FrequencyService frequencies, Translator tr) {
        this.player = player;
        this.desk = desk;
        this.tr = tr;
        this.frequencies = new FrequencyPart(player, frequencies, tr);
    }

    private ClaimService claims() {
        return desk.claims();
    }

    HomePage.Shown read() {
        Map<String, Function<HubClick, HubReply>> actions = new HashMap<>();
        List<HubElement> elements = new ArrayList<>();
        Optional<PlayerId> who = Optional.of(player);
        boolean admin = claims().mayManage(who);

        claims().problem().ifPresent(problem -> {
            elements.add(HubElement.Paragraph.of(
                    "problem",
                    problem == Problem.USING_COPY
                            ? Text.key(
                                    "controlcore.land.using_copy",
                                    "claims.json could not be read. The last good copy protects the land, and nobody"
                                            + " can change claims.")
                            : Text.key(
                                    "controlcore.land.nothing_readable",
                                    "claims.json could not be read, so nobody knows whose land is whose.")));
            if (admin) {
                elements.add(HubElement.Buttons.of(
                        "problem-row",
                        button("accept", "controlcore.land.accept", "Go on with what is left")
                                .dangerous()));
                actions.put("accept", click -> reply(claims().acceptWhatIsLeft(who)));
            }
        });
        elements.add(HubElement.Paragraph.of(
                "not-covered",
                Text.key(
                        "controlcore.land.not_covered",
                        "A claim does not protect against fighting, creatures, items on the ground, fire, flowing liquids"
                                + " or falling blocks.")));
        elements.add(HubElement.Fact.of(
                "used",
                Text.key("controlcore.land.used", "Chunks used"),
                Text.of(desk.used(player, who) + " / " + claims().limit(player, who))));
        elements.add(HubElement.Field.of(
                "claim-name",
                Text.key(
                        "controlcore.land.claim_name",
                        "Claim to add this chunk to, or name of a new claim (empty: automatic)"),
                claimName,
                NAME_LENGTH));
        actions.put("claim-name", click -> {
            claimName = click.value().orElse("").strip();
            return HubReply.none();
        });
        elements.add(HubElement.Buttons.of(
                "here",
                button("claim-here", "controlcore.land.claim_here", "Claim this chunk"),
                button("unclaim-here", "controlcore.land.unclaim_here", "Give up this chunk"),
                button("whose-here", "controlcore.land.whose_here", "Whose land is this?")));
        actions.put("claim-here", click -> later(desk.claimHere(player, chosenName(), false, tr)));
        actions.put(
                "unclaim-here",
                click -> later(desk.standingOn(player, tr)
                        .thenApply(found -> found.map(held -> {
                            givingUp = held;
                            return tr.t("controlcore.land.unclaim_ask", "blocks", held.blocks(), "name", held.name());
                        }))));
        actions.put("whose-here", click -> later(desk.whoseHere(player, tr)));
        ClaimDesk.Held held = givingUp;
        if (held != null) {
            // The claim and the chunk are in the button, so it means what was asked about wherever the player walks.
            String button = "unclaim-now:" + held.claimId() + "/" + held.chunk().x() + "/"
                    + held.chunk().z();
            elements.add(HubElement.Buttons.of(
                    "unclaim-row",
                    HubButton.of(
                            button,
                            Text.key("controlcore.land.unclaim_now", "Give up {blocks} of {name}")
                                    .with("blocks", held.blocks())
                                    .with("name", held.name()))));
            actions.put(button, click -> {
                givingUp = null;
                return later(CompletableFuture.completedFuture(desk.giveUp(player, held, tr)));
            });
        }

        elements.add(new HubElement.Field(
                "search",
                Text.key("controlcore.land.search", "Search by claim or owner"),
                search,
                NAME_LENGTH,
                Optional.of(Text.key("controlcore.hub.search_button", "Search"))));
        actions.put("search", click -> {
            search = click.value().orElse("").strip();
            return HubReply.none();
        });
        List<Claim> mine = claims().of(player, who);
        if (mine.isEmpty()) {
            elements.add(HubElement.Empty.of("none", Text.key("controlcore.land.none", "You have no claim yet.")));
        } else {
            elements.add(grid(
                    "claims",
                    mine.stream()
                            .filter(claim -> desk.matches(claim, search, tr))
                            .toList(),
                    admin,
                    actions));
        }
        frequencies.addOwn(elements, actions);
        if (admin) {
            adminPart(elements, mine, actions);
        }
        frequencies.addOthers(admin, search, elements, actions);
        return new HomePage.Shown(
                List.copyOf(elements),
                click -> Optional.ofNullable(actions.get(click.elementId()))
                        .map(action -> action.apply(click))
                        .orElseGet(HubReply::none));
    }

    private void adminPart(
            List<HubElement> elements, List<Claim> mine, Map<String, Function<HubClick, HubReply>> actions) {
        Optional<PlayerId> who = Optional.of(player);
        elements.add(HubElement.Heading.of("admin", Text.key("controlcore.land.admin", "All claims")));
        elements.add(HubElement.Toggle.of(
                "admin-mode",
                Text.key("controlcore.land.admin_mode", "Work in others' claims"),
                claims().adminMode(player)));
        actions.put(
                "admin-mode",
                click -> reply(
                        claims().setAdminMode(player, click.value().orElse("").equals("true"), who)));
        elements.add(HubElement.Buttons.of(
                "server-row",
                button("server-claim", "controlcore.land.server_claim", "Claim this chunk for the server")));
        actions.put("server-claim", click -> later(desk.claimHere(player, chosenName(), true, tr)));
        elements.add(HubElement.Field.of(
                "limit-player",
                Text.key("controlcore.land.limit_player", "Player to set a claim limit for (name)"),
                limitFor,
                PLAYER_LENGTH));
        actions.put("limit-player", click -> {
            limitFor = click.value().orElse("").strip();
            return HubReply.none();
        });
        elements.add(HubElement.Field.of(
                "limit-chunks",
                Text.key("controlcore.land.limit_chunks", "Chunks that player may claim (empty: normal)"),
                "",
                6));
        actions.put(
                "limit-chunks",
                click -> limit(limitFor, click.value().orElse("").strip()));
        List<Claim> others = claims().all(who).stream()
                .filter(claim -> !mine.contains(claim))
                .filter(claim -> desk.matches(claim, search, tr))
                .toList();
        if (others.size() > MOST) {
            elements.add(HubElement.Paragraph.of(
                    "more",
                    Text.key("controlcore.land.more", "Showing {shown} of {all}. Search to find the others.")
                            .with("shown", MOST)
                            .with("all", others.size())));
        }
        elements.add(grid("all", others.subList(0, Math.min(MOST, others.size())), true, actions));
    }

    private CardGrid grid(
            String id, List<Claim> shown, boolean admin, Map<String, Function<HubClick, HubReply>> actions) {
        Map<String, List<HubElement>> details = new LinkedHashMap<>();
        shown.forEach(claim -> details.put(claim.id(), details(claim, admin, actions)));
        return CardGrid.of(
                        id,
                        shown.stream()
                                .map(claim -> Card.of(claim.id(), Text.of(claim.name()), Text.of(desk.line(claim, tr))))
                                .toList())
                .withDetails(details);
    }

    /** Every id has the claim in it, because the details of all cards are on one page. */
    private List<HubElement> details(Claim claim, boolean admin, Map<String, Function<HubClick, HubReply>> actions) {
        Optional<PlayerId> who = Optional.of(player);
        String id = claim.id();
        List<HubElement> elements = new ArrayList<>();
        elements.add(HubElement.Heading.of("name:" + id, Text.of(claim.name())));
        elements.add(HubElement.Fact.of(
                "owner:" + id,
                Text.key("controlcore.land.owner", "Owner"),
                Text.of(desk.ownerName(claim.owner(), tr))));
        elements.add(HubElement.Fact.of(
                "corners:" + id,
                Text.key("controlcore.land.corners", "Blocks in {world}").with("world", claim.world()),
                Text.of(String.join("; ", ClaimDesk.corners(claim)))));
        if (admin) {
            List<String> marks = desk.marks(claim, who, tr);
            if (!marks.isEmpty()) {
                elements.add(HubElement.Paragraph.of("marks:" + id, Text.of(String.join(", ", marks))));
            }
        }
        elements.add(HubElement.Field.of(
                "rename:" + id, Text.key("controlcore.land.name", "Name"), claim.name(), NAME_LENGTH));
        actions.put(
                "rename:" + id,
                click -> reply(claims().rename(id, click.value().orElse("").strip(), who)));
        elements.add(HubElement.Toggle.of(
                "open:" + id, Text.key("controlcore.land.open", "Everybody may use blocks here"), claim.openToUse()));
        actions.put(
                "open:" + id,
                click ->
                        reply(claims().setOpenToUse(id, click.value().orElse("").equals("true"), who)));
        for (Trust level : Trust.values()) {
            String element = (level == Trust.BUILD ? "build:" : "use:") + id;
            elements.add(HubElement.Field.of(
                    element,
                    level == Trust.BUILD
                            ? Text.key("controlcore.land.let_build", "Let a player use and build (name)")
                            : Text.key("controlcore.land.let_use", "Let a player use blocks (name)"),
                    "",
                    PLAYER_LENGTH));
            actions.put(
                    element, click -> later(desk.trust(player, id, click.value().orElse(""), Optional.of(level), tr)));
        }
        claim.trusted().forEach((trusted, level) -> {
            String suffix = id + "/" + trusted;
            String name = desk.name(trusted);
            elements.add(HubElement.Fact.of(
                    "trusted:" + suffix,
                    Text.of(name),
                    level == Trust.BUILD
                            ? Text.key("controlcore.land.level_build", "use and build")
                            : Text.key("controlcore.land.level_use", "use")));
            elements.add(HubElement.Buttons.of(
                    "untrust-row:" + suffix,
                    HubButton.of(
                            "untrust:" + suffix,
                            Text.key("controlcore.land.untrust", "Remove {player}")
                                    .with("player", name))));
            actions.put(
                    "untrust:" + suffix,
                    click -> later(CompletableFuture.completedFuture(desk.untrust(player, id, trusted, tr))));
        });
        if (admin) {
            giveAndLimit(claim, elements, actions);
        }
        elements.add(HubElement.Buttons.of(
                "delete-row:" + id,
                button("delete:" + id, "controlcore.land.delete", "Delete this claim")
                        .dangerous()));
        actions.put("delete:" + id, click -> reply(claims().delete(id, who)));
        return elements;
    }

    private void giveAndLimit(
            Claim claim, List<HubElement> elements, Map<String, Function<HubClick, HubReply>> actions) {
        String id = claim.id();
        String typed = giving.getOrDefault(id, "");
        elements.add(HubElement.Field.of(
                "give:" + id,
                Text.key("controlcore.land.give", "Give to another player (name)"),
                typed,
                PLAYER_LENGTH));
        actions.put("give:" + id, click -> {
            giving.put(id, click.value().orElse("").strip());
            return HubReply.none();
        });
        if (!typed.isEmpty()) {
            // The name is in the button, so the second press means the same player as the first.
            String button = "give-now:" + id + "/" + typed;
            elements.add(HubElement.Buttons.of(
                    "give-row:" + id,
                    HubButton.of(
                                    button,
                                    Text.key("controlcore.land.give_now", "Give to {player}")
                                            .with("player", typed))
                            .dangerous()));
            actions.put(button, click -> {
                giving.remove(id);
                return later(desk.give(player, id, typed, tr));
            });
        }
        claim.owner().ifPresent(owner -> {
            elements.add(HubElement.Field.of(
                    "limit:" + id,
                    Text.key("controlcore.land.limit", "Chunks this owner may claim (empty: normal)"),
                    String.valueOf(claims().limit(owner, Optional.of(player))),
                    6));
            actions.put(
                    "limit:" + id,
                    click -> limit(owner.toString(), click.value().orElse("").strip()));
        });
    }

    private Optional<String> chosenName() {
        return Optional.of(claimName).filter(name -> !name.isEmpty());
    }

    private HubReply limit(String who, String typed) {
        Optional<Integer> chunks;
        try {
            chunks = typed.isEmpty() ? Optional.empty() : Optional.of(Integer.parseInt(typed));
        } catch (NumberFormatException e) {
            chunks = Optional.of(-1); // refused by the service with its own message
        }
        return later(desk.limit(player, who, chunks, tr));
    }

    private static HubButton button(String id, String key, String english) {
        return HubButton.of(id, Text.key(key, english));
    }

    private HubReply later(CompletableFuture<Result<String>> work) {
        Text line = Text.of(desk.now(work, Optional.of(player), tr));
        boolean failed = work.isDone() && !work.join().isSuccess();
        return failed ? HubReply.refused(line) : HubReply.of(line);
    }

    private HubReply reply(Result<?> result) {
        return result.fold(done -> HubReply.none(), error -> HubReply.refused(Text.of(tr.error(error))));
    }
}
