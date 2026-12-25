package net.ofatech.controlcore.application.hub;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.ofatech.controlcore.api.HubFavouritesApi;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.saves.SavesService;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.event.FavouritesChanged;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingSnapshot;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class FavouriteService implements HubFavouritesApi {

    private static final SaveFormat FORMAT = SaveFormat.version(1);
    private static final int MAX = 30;
    // Setting ids hold no quotes or escapes, so this reads the saved JSON list.
    private static final Pattern SAVED_ID = Pattern.compile("\"([^\"]+)\"");

    private final SavesService saves;
    private final SettingsRegistry settings;
    private final SettingPermissionPolicy permissions;
    private final EventPublisher publisher;

    private final ActingPlayers acting;

    public FavouriteService(
            SavesService saves,
            SettingsRegistry settings,
            SettingPermissionPolicy permissions,
            EventPublisher publisher,
            ActingPlayers acting) {
        this.acting = acting;
        this.saves = saves;
        this.settings = settings;
        this.permissions = permissions;
        this.publisher = publisher;
    }

    @Override
    public HubFavouritesApi actingFor(PlayerId player) {
        return new ActingFavourites(this, acting.of(player));
    }

    @Override
    public List<String> of(PlayerId player) {
        Guard.notNull(player, "player");
        return visible(player, read(player));
    }

    @Override
    public Result<Void> add(PlayerId player, String settingId) {
        Guard.notNull(player, "player");
        return SettingId.parse(settingId)
                .flatMap(id -> seen(player, id))
                .flatMap(setting -> change(player, all -> {
                    String id = setting.id().toString();
                    if (all.contains(id)) {
                        return Result.success(all);
                    }
                    if (visible(player, all).size() >= MAX) {
                        return Result.failure(Error.validation(
                                "Hub.TooManyFavourites",
                                Text.key(
                                                "controlcore.errors.hub.too_many_favourites",
                                                "You already have {max} favourites. Remove one first.")
                                        .with("max", MAX)));
                    }
                    List<String> next = new ArrayList<>(all);
                    next.add(id);
                    return Result.success(next);
                }));
    }

    @Override
    public Result<Void> remove(PlayerId player, String settingId) {
        Guard.notNull(player, "player");
        return SettingId.parse(settingId)
                .flatMap(id -> change(player, all -> {
                    List<String> next = new ArrayList<>(all);
                    return next.remove(id.toString()) ? Result.success(next) : notFavourite(id);
                }));
    }

    @Override
    public Result<Void> move(PlayerId player, String settingId, int index) {
        Guard.notNull(player, "player");
        return SettingId.parse(settingId)
                .flatMap(id -> change(player, all -> {
                    List<String> others = new ArrayList<>(visible(player, all));
                    if (!others.remove(id.toString())) {
                        return notFavourite(id);
                    }
                    List<String> next = new ArrayList<>(all);
                    next.remove(id.toString());
                    int place = Math.max(0, index);
                    next.add(place < others.size() ? next.indexOf(others.get(place)) : next.size(), id.toString());
                    return Result.success(next);
                }));
    }

    /** Does not check the player's rights: it is for a setting the player is looking at. */
    boolean has(PlayerId player, SettingId id) {
        return read(player).contains(id.toString());
    }

    private Result<SettingSnapshot> seen(PlayerId player, SettingId id) {
        return permissions.editor(settings, Optional.of(player)).read(id, Optional.of(player));
    }

    /** The event is sent outside the lock, because a listener may change the list again. */
    private Result<Void> change(PlayerId player, Function<List<String>, Result<List<String>>> change) {
        Result<Void> saved;
        synchronized (this) {
            List<String> before = read(player);
            Result<List<String>> after = change.apply(before);
            if (after.isSuccess() && after.value().equals(before)) {
                return Result.success();
            }
            saved = after.flatMap(next -> save(player)
                    .write(next.stream().map(id -> "\"" + id + "\"").collect(Collectors.joining(",", "[", "]"))));
        }
        return saved.onSuccess(nothing -> publisher.publish(new FavouritesChanged(player)));
    }

    private List<String> visible(PlayerId player, List<String> all) {
        return all.stream()
                .filter(id -> SettingId.parse(id)
                        .flatMap(parsed -> seen(player, parsed))
                        .isSuccess())
                .toList();
    }

    private List<String> read(PlayerId player) {
        return save(player).read().stream()
                .flatMap(json -> SAVED_ID.matcher(json).results())
                .map(found -> found.group(1))
                .toList();
    }

    private Save save(PlayerId player) {
        return saves.player(player, "controlcore", "favourites", FORMAT);
    }

    private static <T> Result<T> notFavourite(SettingId id) {
        return Result.failure(Error.notFound(
                "Hub.NotFavourite",
                Text.key("controlcore.errors.hub.not_favourite", "{id} is not one of your favourites.")
                        .with("id", id)));
    }
}
