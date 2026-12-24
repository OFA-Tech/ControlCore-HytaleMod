package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import java.util.function.Consumer;
import net.ofatech.controlcore.domain.model.ControlPanelContent;
import net.ofatech.controlcore.domain.model.ControlPanelRequest;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.capability.ControlPanelView;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.infrastructure.platforms.hytale.pages.HytalePages;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.HytaleLooks;

public final class HytaleControlPanelView implements ControlPanelView {

    private final Log log;
    private final HytaleLooks looks;

    public HytaleControlPanelView(Log log, HytaleLooks looks) {
        this.log = log;
        this.looks = looks;
    }

    @Override
    public Result<Void> open(
            PlayerId player,
            ControlPanelRequest request,
            ControlPanelContent content,
            ControlPanelTab start,
            Listener listener) {
        boolean opening = HytalePages.inWorld(player.value())
                .map(playerRef -> HytalePages.open(
                        playerRef,
                        ref -> new ControlPanelPage(looks.of(player), ref, request, content, start, listener, log),
                        log,
                        "the control panel",
                        () -> {}))
                .orElse(false);
        if (!opening) {
            return Result.failure(Error.notFound(
                    "ControlPanel.PlayerNotFound",
                    Text.key("controlcore.errors.controlpanel.player_not_in_world", "That player is not in a world.")));
        }
        return Result.success();
    }

    @Override
    public void refresh(PlayerId player) {
        onPanel(player, ControlPanelPage::rebuild);
    }

    @Override
    public void showTimesLeft(PlayerId player) {
        onPanel(player, ControlPanelPage::showTimesLeft);
    }

    private static void onPanel(PlayerId player, Consumer<ControlPanelPage> work) {
        HytalePages.inWorld(player.value())
                .ifPresent(ref -> HytalePages.onWorldThread(
                        ref,
                        () -> HytalePages.current(ref)
                                .filter(ControlPanelPage.class::isInstance)
                                .map(ControlPanelPage.class::cast)
                                .ifPresent(work)));
    }

    @Override
    public void close(PlayerId player) {
        HytalePages.inWorld(player.value())
                .ifPresent(ref -> HytalePages.onWorldThread(
                        ref, () -> HytalePages.closeIf(ref, ControlPanelPage.class::isInstance)));
    }
}
