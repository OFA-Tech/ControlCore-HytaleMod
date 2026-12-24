package net.ofatech.controlcore.domain.event;

import net.ofatech.controlcore.domain.model.history.ChangeRecord;

/**
 * A change was added to the change history: a setting, key, permission rule, mod, ban, player (mute, freeze, groups,
 * whitelist, game mode, death rule, ...), maintenance, announcement or backup, no matter whether the panel, a command,
 * a mod or a rollback made it. Players' own preferences are not in the history; {@link SettingChanged} reports those.
 *
 * <p>A land claim's values hold its owner and its places. ControlCore shows them to admins only, so never show them to
 * players. A frequency's values hold its name and owner, private ones too, so the same goes for them.
 *
 * <p>{@code change.id()} is the number {@code ControlCoreApi.get().history()} lists and rolls back.
 *
 * @param change what changed, who changed it and from where; its target and values are the stored text, not the text
 *     the History tab shows
 * @since API 2.6.0
 */
public record ChangeRecorded(ChangeRecord change) implements DomainEvent {}
