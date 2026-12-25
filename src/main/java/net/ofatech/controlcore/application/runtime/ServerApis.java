package net.ofatech.controlcore.application.runtime;

import net.ofatech.controlcore.api.AnnouncementsApi;
import net.ofatech.controlcore.api.BackupsApi;
import net.ofatech.controlcore.api.BlockChangesApi;
import net.ofatech.controlcore.api.ClaimsApi;
import net.ofatech.controlcore.api.ClashesApi;
import net.ofatech.controlcore.api.DefaultsApi;
import net.ofatech.controlcore.api.FrequenciesApi;
import net.ofatech.controlcore.api.HealthApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.api.HubApi;
import net.ofatech.controlcore.api.LinksApi;
import net.ofatech.controlcore.api.MaterialsApi;
import net.ofatech.controlcore.api.MessagesApi;
import net.ofatech.controlcore.api.ModsApi;
import net.ofatech.controlcore.api.PermissionsApi;
import net.ofatech.controlcore.api.PlayersApi;
import net.ofatech.controlcore.api.ProfilesApi;
import net.ofatech.controlcore.api.RulesApi;
import net.ofatech.controlcore.api.SavesApi;
import net.ofatech.controlcore.api.ServerApi;
import net.ofatech.controlcore.api.SnapshotsApi;
import net.ofatech.controlcore.api.ThemesApi;

public record ServerApis(
        PermissionsApi permissions,
        ModsApi mods,
        HistoryApi history,
        SnapshotsApi snapshots,
        ProfilesApi profiles,
        HealthApi health,
        RulesApi rules,
        PlayersApi players,
        DefaultsApi defaults,
        ServerApi server,
        AnnouncementsApi announcements,
        BackupsApi backups,
        SavesApi saves,
        ClashesApi clashes,
        LinksApi links,
        HubApi hub,
        ThemesApi themes,
        MaterialsApi materials,
        ClaimsApi claims,
        BlockChangesApi blockChanges,
        FrequenciesApi frequencies,
        MessagesApi messages) {}
