package net.ofatech.controlcore.application.players;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.ofatech.controlcore.api.PlayerAct;
import net.ofatech.controlcore.api.PlayerGuard;
import net.ofatech.controlcore.application.hub.ModCode;
import net.ofatech.controlcore.application.settings.ModNames;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.application.text.PlainText;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.system.Log;

/**
 * Mods' answers to "may this player act?". No lock is held while a guard runs, and no answer is kept: a cached one
 * would keep a revived player stopped.
 */
public final class PlayerActService {

    /** Which mod stopped the player, the one line it gave as the reason, and the commands it leaves open. */
    public record Stop(String modId, Optional<String> reason, Set<String> wayOut) {}

    private record Asked(String modId, PlayerGuard guard, Set<String> wayOut, ModCode code) {}

    private final SettingPermissionPolicy policy;
    private final PlayerActSettings settings;
    private final ModNames modNames;
    private final Log log;
    private final List<Asked> guards = new CopyOnWriteArrayList<>();

    public PlayerActService(SettingPermissionPolicy policy, PlayerActSettings settings, ModNames modNames, Log log) {
        this.policy = policy;
        this.settings = settings;
        this.modNames = modNames;
        this.log = log;
    }

    public Subscription guard(String modId, PlayerGuard guard, Set<String> wayOut) {
        Guard.notBlank(modId, "modId");
        Guard.notNull(guard, "guard");
        Guard.notNull(wayOut, "wayOut");
        Asked asked = new Asked(
                modId,
                guard,
                wayOut.stream().map(PlayerActService::normal).collect(Collectors.toUnmodifiableSet()),
                new ModCode("The player guard", modId, modNames, log));
        guards.add(asked);
        return () -> guards.removeIf(other -> other == asked);
    }

    /**
     * The first guard that stops this player from doing this, or empty. Admins are never stopped from anything but
     * {@link PlayerAct#CLAIM_TRUST}, which the claims decide themselves, as admin mode is theirs.
     */
    public Optional<Stop> stopping(PlayerId player, PlayerAct act) {
        return stops(player, act).findFirst();
    }

    /** Every guard that stops this player from doing this, in the order they were registered. */
    public List<Stop> allStopping(PlayerId player, PlayerAct act) {
        return stops(player, act).toList();
    }

    /** The mods whose guard failed the last time it ran; a guard that is switched off is not asked, so it is not named. */
    public List<String> failingMods() {
        return guards.stream()
                .filter(asked -> asked.code().isFailing() && !settings.ignored(asked.modId()))
                .map(Asked::modId)
                .distinct()
                .toList();
    }

    private Stream<Stop> stops(PlayerId player, PlayerAct act) {
        Guard.notNull(player, "player");
        Guard.notNull(act, "act");
        if (act != PlayerAct.CLAIM_TRUST && policy.isAdmin(player)) {
            return Stream.empty();
        }
        return guards.stream()
                .filter(asked -> stops(asked, player, act))
                .map(asked -> new Stop(asked.modId(), reason(asked, player, act), asked.wayOut()));
    }

    private boolean stops(Asked asked, PlayerId player, PlayerAct act) {
        if (settings.ignored(asked.modId())) {
            return false;
        }
        // A broken guard protects land and never locks anybody out of anything else.
        return !asked.code()
                .ask("mayAct", () -> asked.guard().mayAct(player, act))
                .orElse(act != PlayerAct.CLAIM_TRUST);
    }

    private static Optional<String> reason(Asked asked, PlayerId player, PlayerAct act) {
        return asked.code()
                .ask("reason", () -> asked.guard().reason(player, act))
                .flatMap(reason -> reason)
                .map(text -> PlainText.oneLine(text, PlainText.MAX_REASON))
                .filter(text -> !text.isEmpty());
    }

    /** One command or path as written in a way out or in the settings: lower case, one space between words. */
    static String normal(String command) {
        String text = command.strip().toLowerCase(Locale.ROOT);
        return (text.startsWith("/") ? text.substring(1) : text).strip().replaceAll("\\s+", " ");
    }
}
