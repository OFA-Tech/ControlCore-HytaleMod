package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.GuideApi;
import net.ofatech.controlcore.api.SnapshotsApi;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.health.LagSpike;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The {@code actingFor} refusals that no other test noticed when they were removed. */
class ActingGapsRuntimeTest extends RuntimeTestBase {

    private PlayerInfo admin;
    private PlayerInfo guest;

    @BeforeEach
    void startUp() {
        platform.commandPaths.command("warp");
        platform.lagSpikeStore.saved =
                List.of(new LagSpike("default", Instant.EPOCH, Instant.EPOCH, 5, 10, 100, 1, 1, ""));
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        guest = platform.players.join("Guest");
        platform.deniedNodesFor.put(
                guest.id(), FakePlatform.andActionNodes(List.of("settings", "admin", "players.notes")));
    }

    @Test
    void anotherPlayersBookmarksAndLastReadEntryStayHidden() {
        GuideApi guide = ControlCoreApi.get().guide();
        assertThat(guide.register("acme", GuideRuntimeTest.chapter("acme:moons", GuideRuntimeTest.entry("acme:moon")))
                        .isSuccess())
                .isTrue();
        assertThat(guide.bookmark(admin.id(), "acme:moon").isSuccess()).isTrue();
        assertThat(guide.open(admin.id(), "acme:moon").isSuccess()).isTrue();
        GuideApi asGuest = guide.actingFor(guest.id());

        assertThat(asGuest.bookmarks(admin.id())).isEmpty();
        assertThat(asGuest.lastRead(admin.id())).isEmpty();
        assertThat(code(asGuest.unbookmark(admin.id(), "acme:moon"))).isEqualTo("Guide.Forbidden");
        assertThat(guide.bookmarks(admin.id())).containsExactly("acme:moon");
    }

    @Test
    void anotherPlayersLayeredPreferenceIsRefused() {
        var hints = SettingDefinition.player("acme", "hints", SettingType.bool(), true);
        var settings = ControlCoreApi.get().settings();
        assertThat(settings.register(hints).isSuccess()).isTrue();

        assertThat(code(settings.actingFor(guest.id())
                        .layers()
                        .read(hints.id(), Optional.of(admin.id()), Optional.empty())))
                .isEqualTo("Settings.Forbidden");
    }

    @Test
    void aPlayerSeesNoLagSpikesAndAddsNoAlias() {
        var api = ControlCoreApi.get();
        assertThat(api.health().lagSpikes()).hasSize(1);

        assertThat(api.health().actingFor(guest.id()).lagSpikes()).isEmpty();
        assertThat(code(api.aliases().actingFor(guest.id()).add("w", "warp"))).isEqualTo("Aliases.Forbidden");
        assertThat(api.aliases().list()).isEmpty();
    }

    @Test
    void aPlayerNeitherExportsNorReadsNorImportsASnapshotFile() throws IOException {
        SnapshotsApi snapshots = ControlCoreApi.get().snapshots();
        assertThat(snapshots
                        .save("full", Set.of(SnapshotsApi.Part.CONFIG), Optional.empty())
                        .isSuccess())
                .isTrue();
        SnapshotsApi asGuest = snapshots.actingFor(guest.id());

        assertThat(code(asGuest.export("full", Set.of(SnapshotsApi.Part.CONFIG), Set.of())))
                .isEqualTo("Snapshots.TemplateForbidden");
        Path exported = platform.templates.resolve("exports").resolve("full.cc-template.json");
        assertThat(exported).doesNotExist();

        assertThat(snapshots
                        .export("full", Set.of(SnapshotsApi.Part.CONFIG), Set.of())
                        .isSuccess())
                .isTrue();
        Files.copy(
                exported,
                Files.createDirectories(platform.templates.resolve("imports")).resolve(exported.getFileName()));

        assertThat(code(asGuest.previewImport("full"))).isEqualTo("Snapshots.TemplateForbidden");
        assertThat(code(asGuest.importFile("full", "brought"))).isEqualTo("Snapshots.TemplateForbidden");
        assertThat(platform.snapshots.snapshots).doesNotContainKey("brought");
    }

    @Test
    void aPlayerWritesNoNoteAndFilesNoReportInAnotherName() {
        var asGuest = ControlCoreApi.get().moderation().actingFor(guest.id());

        assertThat(code(asGuest.note(admin.id(), "text"))).isEqualTo("Moderation.Forbidden");
        assertThat(code(asGuest.report(admin.id(), guest.id(), "abuse", ""))).isEqualTo("Moderation.Forbidden");
    }

    private static String code(Result<?> result) {
        assertThat(result.isFailure()).isTrue();
        return result.error().code();
    }
}
