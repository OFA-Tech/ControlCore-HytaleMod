package net.ofatech.controlcore.application.hub;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.api.AddonTable;
import net.ofatech.controlcore.api.HubProfileApi;
import net.ofatech.controlcore.application.clashes.ClashesService;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.application.players.PlayerRights;
import net.ofatech.controlcore.application.settings.ModNames;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.hub.ProfileFacts;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Result;

/** What mods show about a player. Each player's profile is a page of its own, so a late click cannot reach another. */
public final class ProfileFactsService implements HubProfileApi {

    private record Owner(String modId, String factsId) {}

    private record Added(String modId, ProfileFacts facts, ModCode code) {}

    private final AddonTable<Added> table;
    private final ModNames modNames;
    private final Log log;
    private final PlayerRights guard;
    private final PlayerDirectory directory;
    private final Map<Owner, Subscription> registered = new ConcurrentHashMap<>();

    private final ActingPlayers acting;

    public ProfileFactsService(
            ClashesService clashes,
            ModNames modNames,
            Log log,
            PlayerRights guard,
            PlayerDirectory directory,
            ActingPlayers acting) {
        this.acting = acting;
        this.table = clashes.table(
                "controlcore:hub-profile", Text.key("controlcore.hub.profile.facts", "Facts on a player's Details"));
        this.modNames = modNames;
        this.log = log;
        this.guard = guard;
        this.directory = directory;
    }

    @Override
    public HubProfileApi actingFor(PlayerId player) {
        return new ActingProfile(this, acting.of(player));
    }

    @Override
    public Subscription register(String modId, int priority, ProfileFacts facts) {
        String mod = folded(Guard.notBlank(modId, "modId"));
        String id = Guard.notNull(facts, "facts").id();
        Owner owner = new Owner(mod, id);
        ModCode code = new ModCode("Profile facts " + id, mod, modNames, log);
        Subscription put = table.put(modId, id, priority, new Added(mod, facts, code));
        Subscription entry = () -> {
            code.stop();
            put.close();
        };
        registered.put(owner, entry);
        return () -> {
            registered.remove(owner, entry);
            entry.close();
        };
    }

    @Override
    public void unregister(String modId, String factsId) {
        Subscription entry = registered.remove(new Owner(folded(modId), folded(factsId)));
        if (entry != null) {
            entry.close();
        }
    }

    @Override
    public Result<List<HubElement>> content(PlayerId viewer, PlayerId shown) {
        Guard.notNull(shown, "shown");
        return guard.mayInspect(Optional.of(Guard.notNull(viewer, "viewer")))
                ? Result.success(read(viewer, shown).elements())
                : HubMenu.unknownPage(HubMenu.profile(shown.toString()));
    }

    Text title(PlayerId shown) {
        return Text.key("controlcore.hub.profile.title", "{player}: from other mods")
                .with("player", directory.nameOf(shown));
    }

    /** Empty if the viewer may not see it, or if no mod has anything to show. */
    Optional<HomePage.Shown> find(PlayerId viewer, PlayerId shown) {
        return guard.mayInspect(Optional.of(viewer))
                ? Optional.of(read(viewer, shown))
                        .filter(page -> !page.elements().isEmpty())
                : Optional.empty();
    }

    private HomePage.Shown read(PlayerId viewer, PlayerId shown) {
        List<Added> inOrder = table.all().values().stream()
                .sorted(Comparator.comparingInt((Added added) -> added.facts().order())
                        .thenComparing(added -> added.facts().id()))
                .toList();
        List<HubElement> elements = new ArrayList<>();
        Map<String, Added> from = new HashMap<>();
        Set<String> used = new HashSet<>();
        for (Added added : inOrder) {
            Set<String> after = new HashSet<>(used);
            Optional<List<HubElement>> more = added.code().ask("content", () -> {
                List<HubElement> own = List.copyOf(added.facts().content().apply(viewer, shown));
                HubContent.usedTwice(own, after).ifPresent(id -> {
                    throw new DomainException("The element id " + id + " is already used on this page.");
                });
                return own;
            });
            if (more.isEmpty()) {
                elements.add(HubElement.Empty.of(
                        "error:" + added.facts().id(), added.code().problem()));
                continue;
            }
            elements.addAll(more.get());
            HubContent.ids(more.get()).forEach(id -> from.put(id, added));
            used = after;
        }
        return new HomePage.Shown(
                List.copyOf(elements),
                click -> Optional.ofNullable(from.get(click.elementId()))
                        .map(added -> press(added, click, shown))
                        .orElseGet(HubReply::none));
    }

    private static HubReply press(Added added, HubClick click, PlayerId shown) {
        return added.code()
                .ask("onClick", () -> added.facts().onClick().apply(click, shown))
                .orElseGet(() -> HubReply.refused(added.code().problem()));
    }

    private static String folded(String id) {
        return id.strip().toLowerCase(Locale.ROOT);
    }
}
