package net.ofatech.controlcore.application.settings;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.ofatech.controlcore.application.serverconfig.BackupDirectory;
import net.ofatech.controlcore.application.serverconfig.ServerConfigEditor;
import net.ofatech.controlcore.domain.event.SettingChanged;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.LayeredRead;
import net.ofatech.controlcore.domain.model.settings.SettingAccess;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingRights;
import net.ofatech.controlcore.domain.model.settings.SettingScope;
import net.ofatech.controlcore.domain.model.settings.SettingSnapshot;
import net.ofatech.controlcore.domain.model.settings.SettingsEditor;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class PermittedSettingsEditor implements GatedSettingsEditor {

    private final SettingsEditor settings;
    private final SettingPermissionPolicy policy;
    private final Optional<PlayerId> viewer;

    public PermittedSettingsEditor(SettingsEditor settings, SettingPermissionPolicy policy, Optional<PlayerId> viewer) {
        this.settings = settings;
        this.policy = policy;
        this.viewer = viewer;
    }

    @Override
    public Optional<Text> closed() {
        return policy.locked(viewer) ? Optional.of(SettingPermissionPolicy.unreadableText()) : Optional.empty();
    }

    @Override
    public List<SettingSnapshot> snapshot(SettingScope scope, Optional<PlayerId> player) {
        return settings.snapshot(scope, player).stream()
                .filter(snapshot -> rights(snapshot).canView())
                .map(this::limited)
                .toList();
    }

    @Override
    public Result<SettingSnapshot> read(SettingId id, Optional<PlayerId> player) {
        if (policy.locked(viewer)) {
            return Result.failure(SettingPermissionPolicy.unreadableError());
        }
        return settings.read(id, player)
                .flatMap(snapshot -> rights(snapshot).canView() ? Result.success(limited(snapshot)) : unknown(id));
    }

    @Override
    public Result<SettingSnapshot> write(SettingId id, Optional<PlayerId> player, String text) {
        return allowedToChange(id, player)
                .flatMap(ok -> settings.write(id, player, text))
                .map(this::limited);
    }

    @Override
    public Result<SettingSnapshot> reset(SettingId id, Optional<PlayerId> player) {
        return allowedToChange(id, player)
                .flatMap(ok -> settings.reset(id, player))
                .map(this::limited);
    }

    @Override
    public Optional<Layers> layers() {
        return settings instanceof LayeredEditor layered
                        && policy.mayChangeLayer(viewer).isSuccess()
                ? layered.layers()
                : Optional.empty();
    }

    @Override
    public Optional<LayeredRead> source(SettingId id, Optional<PlayerId> player) {
        return settings instanceof LayeredEditor layered && read(id, player).isSuccess()
                ? layered.source(id, player)
                : Optional.empty();
    }

    @Override
    public Subscription onAnyChange(Consumer<? super SettingChanged> listener) {
        return settings.onAnyChange(listener);
    }

    public boolean seesAny(SettingScope scope) {
        return !snapshot(scope, viewer).isEmpty();
    }

    private Result<Boolean> allowedToChange(SettingId id, Optional<PlayerId> player) {
        if (policy.locked(viewer)) {
            return Result.failure(SettingPermissionPolicy.unreadableError());
        }
        return settings.read(id, player).flatMap(snapshot -> {
            SettingRights rights = rights(snapshot);
            if (!rights.canView()) {
                return unknown(id);
            }
            if (!rights.canEdit() && BackupDirectory.ID.equals(id)) {
                return Result.failure(BackupDirectory.forbidden());
            }
            if (!rights.canEdit()) {
                return Result.failure(Error.forbidden(
                        "Settings.Forbidden",
                        Text.key("controlcore.errors.settings.forbidden", "You may not change {name}.")
                                .with("name", snapshot.definition().displayName())));
            }
            return Result.success(true);
        });
    }

    private SettingRights rights(SettingSnapshot snapshot) {
        return policy.rights(viewer, snapshot.definition());
    }

    private SettingSnapshot limited(SettingSnapshot row) {
        // Notes on the server config say what ControlCore is doing to it, which is for admins.
        SettingSnapshot snapshot = settings instanceof ServerConfigEditor config
                        && viewer.filter(id -> !policy.isAdmin(id)).isPresent()
                ? config.withoutNote(row)
                : row;
        if (rights(snapshot).canEdit() || snapshot.access() == SettingAccess.READ_ONLY) {
            return snapshot;
        }
        return new SettingSnapshot(
                snapshot.definition(),
                snapshot.value(),
                snapshot.overridden(),
                SettingAccess.READ_ONLY,
                snapshot.disabledBy());
    }

    private static <T> Result<T> unknown(SettingId id) {
        return Result.failure(Error.notFound(
                "Settings.UnknownSetting",
                Text.key("controlcore.errors.settings.unknown_setting", "There is no setting {id}.")
                        .with("id", id)));
    }
}
