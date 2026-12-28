package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.api.AvatarApi;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.avatar.Avatar;
import net.ofatech.controlcore.domain.model.avatar.AvatarRequest;
import net.ofatech.controlcore.fakes.FakeAvatarPictures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AvatarRuntimeTest extends RuntimeTestBase {

    private PlayerInfo ana;
    private AvatarApi avatars;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        ana = platform.players.join("Ana");
        avatars = ControlCoreApi.get().avatars();
    }

    private Optional<Avatar> head(PlayerInfo of) {
        return show(AvatarRequest.of(of.id(), AvatarRequest.Shot.HEAD));
    }

    private Optional<Avatar> show(AvatarRequest request) {
        return avatars.show(ana.id(), request).toCompletableFuture().join();
    }

    @Test
    void aPictureIsAskedForOnceAndSentOncePerViewer() {
        String first = head(ana).orElseThrow().texturePath();
        String second = head(ana).orElseThrow().texturePath();

        assertThat(first).isEqualTo("Pages/ControlCore/Heads/Head1.png").isEqualTo(second);
        assertThat(platform.avatarPictures.asked).containsExactly("ana HEAD 0 64");
        assertThat(platform.avatarPictures.sent).hasSize(1);
    }

    @Test
    void angleAndSizeReachTheWebsite() {
        show(AvatarRequest.of(ana.id(), AvatarRequest.Shot.FULL)
                .withAngle(AvatarRequest.Angle.BACK)
                .withSize(AvatarRequest.Size.LARGE));

        assertThat(platform.avatarPictures.asked).containsExactly("ana FULL 180 256");
    }

    @Test
    void aPlayerNobodyKnowsSendsNoRequest() {
        assertThat(show(AvatarRequest.of(PlayerId.of(UUID.randomUUID()), AvatarRequest.Shot.HEAD)))
                .isEmpty();
        assertThat(platform.avatarPictures.asked).isEmpty();
    }

    @Test
    void anOfflineViewerSendsNoRequest() {
        platform.players.leave(ana);

        assertThat(head(ana)).isEmpty();
        assertThat(platform.avatarPictures.asked).isEmpty();
    }

    @Test
    void aPictureLargerThanAskedForIsRefusedAndNotAskedAgainAtOnce() {
        platform.avatarPictures.answer = FakeAvatarPictures.png(65, 64);

        assertThat(head(ana)).isEmpty();
        assertThat(head(ana)).isEmpty();
        assertThat(platform.avatarPictures.asked).hasSize(1);
        assertThat(platform.avatarPictures.sent).isEmpty();

        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(11));
        platform.avatarPictures.answer = null;
        assertThat(head(ana)).isPresent();
    }

    @Test
    void sameRequestsShareOneDownloadAndOnlyFourRunAtOnce() {
        platform.scheduler.holdApart = true;
        List<PlayerInfo> others = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            others.add(platform.players.join("P" + i));
        }

        others.forEach(other -> avatars.show(ana.id(), AvatarRequest.of(other.id(), AvatarRequest.Shot.HEAD)));
        avatars.show(ana.id(), AvatarRequest.of(others.get(0).id(), AvatarRequest.Shot.HEAD));

        assertThat(platform.scheduler.held).hasSize(4);
        platform.scheduler.holdApart = false;
        List.copyOf(platform.scheduler.held).forEach(Runnable::run);
        assertThat(platform.avatarPictures.asked).hasSize(6);
    }

    @Test
    void aViewerHoldsAtMostEightPicturesUntilOneIsClosed() {
        List<Avatar> held = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            held.add(head(platform.players.join("P" + i)).orElseThrow());
        }
        PlayerInfo ninth = platform.players.join("Ninth");

        assertThat(head(ninth)).isEmpty();

        held.get(0).close();
        assertThat(head(ninth)).isPresent();
    }

    @Test
    void anotherPlayersViewerIsRefusedToAnActingHandle() {
        PlayerInfo ben = platform.players.join("Ben");
        platform.deniedNodes.add("admin");
        platform.deniedNodes.add(net.ofatech.controlcore.application.settings.SettingsPermissions.ADMIN);

        var sent = avatars.actingFor(ben.id())
                .show(ana.id(), AvatarRequest.of(ben.id(), AvatarRequest.Shot.HEAD))
                .toCompletableFuture()
                .join();

        assertThat(sent).isEmpty();
        assertThat(platform.avatarPictures.sent).isEmpty();
    }
}
