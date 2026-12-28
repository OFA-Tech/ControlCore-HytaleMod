package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import javax.imageio.ImageIO;
import net.ofatech.controlcore.api.AvatarApi;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.application.avatar.AvatarService;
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
    void controlCoresOwnPagesStillGetPicturesWhenModsHoldAllTheyCan() {
        for (int i = 0; i < 12; i++) {
            PlayerInfo other = platform.players.join("Full" + i);
            show(AvatarRequest.of(other.id(), AvatarRequest.Shot.FULL));
        }
        for (int i = 0; i < 12; i++) {
            head(platform.players.join("Head" + i));
        }
        AvatarService own = (AvatarService) avatars;
        PlayerInfo ben = platform.players.join("Ben");

        for (AvatarRequest.Shot shot : List.of(AvatarRequest.Shot.FULL, AvatarRequest.Shot.HEAD)) {
            assertThat(own.forScreen(ana.id(), ben.id(), shot)
                            .toCompletableFuture()
                            .join())
                    .as(shot.name())
                    .isPresent();
        }
    }

    @Test
    void aBustIsTheUpperPartOfTheFullPictureAndCostsNothingMore() {
        AvatarRequest full = AvatarRequest.of(ana.id(), AvatarRequest.Shot.FULL).withSize(AvatarRequest.Size.LARGE);
        Avatar whole = show(full).orElseThrow();
        Avatar bust = show(new AvatarRequest(ana.id(), AvatarRequest.Shot.BUST, full.angle(), full.size(), full.look()))
                .orElseThrow();

        assertThat(bust.texturePath()).isEqualTo(whole.texturePath());
        assertThat(List.of(whole.x(), whole.y(), whole.width(), whole.height())).containsExactly(0, 0, 256, 256);
        assertThat(List.of(bust.x(), bust.y(), bust.width(), bust.height())).containsExactly(64, 16, 128, 128);
        assertThat(platform.avatarPictures.asked).containsExactly("ana FULL 0 256");
        assertThat(platform.avatarPictures.sent).hasSize(1);
    }

    @Test
    void greyAndSilhouetteAreOtherPicturesWithTheSameOutline() throws IOException {
        BufferedImage real = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
        real.setRGB(0, 0, 0xFFFF0000);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(real, "png", bytes);
        platform.avatarPictures.answer = bytes.toByteArray();
        AvatarRequest head = AvatarRequest.of(ana.id(), AvatarRequest.Shot.HEAD);

        String coloured = show(head).orElseThrow().texturePath();
        String grey = show(head.withLook(AvatarRequest.Look.GREY)).orElseThrow().texturePath();
        assertThat(grey).isNotEqualTo(coloured);
        assertThat(sentPixels()).containsExactly(0xFF4C4C4C, 0);

        show(head.withLook(AvatarRequest.Look.SILHOUETTE)).orElseThrow();
        assertThat(sentPixels()).containsExactly(0xFF1A1A1A, 0);
        assertThat(platform.avatarPictures.asked).hasSize(1);
    }

    @Test
    void aPictureThatCannotBeRecolouredShowsNothingRatherThanTheRealFace() {
        AvatarRequest head = AvatarRequest.of(ana.id(), AvatarRequest.Shot.HEAD);

        assertThat(show(head.withLook(AvatarRequest.Look.SILHOUETTE))).isEmpty();
        assertThat(platform.avatarPictures.sent).isEmpty();
        assertThat(show(head)).isPresent();
    }

    private int[] sentPixels() throws IOException {
        BufferedImage sent = ImageIO.read(new ByteArrayInputStream(platform.avatarPictures.lastSent));
        return new int[] {sent.getRGB(0, 0), sent.getRGB(1, 0)};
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
