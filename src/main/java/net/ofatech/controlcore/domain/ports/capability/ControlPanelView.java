package net.ofatech.controlcore.domain.ports.capability;

import net.ofatech.controlcore.domain.model.ControlPanelContent;
import net.ofatech.controlcore.domain.model.ControlPanelRequest;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

public interface ControlPanelView {

    /** Hears what happens to one opened panel. */
    interface Listener {

        /** Also called when another page opens inside the Mod Hub. */
        void shown(ControlPanelTab tab);

        void closed();
    }

    Result<Void> open(
            PlayerId player,
            ControlPanelRequest request,
            ControlPanelContent content,
            ControlPanelTab start,
            Listener listener);

    void refresh(PlayerId player);

    /** Brings the times on an open Home up to date and leaves the rest alone, so nothing typed there is lost. */
    void showTimesLeft(PlayerId player);

    void close(PlayerId player);
}
