package net.ofatech.controlcore.infrastructure.platforms.hytale.input;

import com.hypixel.hytale.protocol.InteractionState;
import com.hypixel.hytale.protocol.InteractionSyncData;
import com.hypixel.hytale.protocol.packets.interaction.SyncInteractionChain;
import java.util.function.IntSupplier;

/**
 * The chain/charge decision for ControlCore's hold-to-charge: whether a sync chain runs our
 * {@code ControlCore_ChargeKey} root interaction, and what charge value that entry reports.
 * Extracted from {@link HytalePlayerInput} so it can be unit tested without Hytale's asset map.
 *
 * <p>The client's charge number on the sync data of an interaction chain: {@code -1} while still holding,
 * {@code -2} when the client cancelled the hold (let go or interrupted), anything else when the hold ended
 * normally. ControlCore only ever uses it to detect a cancel; it never trusts the client's held time.
 *
 * <p>The default {@code rootInteraction} value is {@code 0}, so we look our root id up and never treat an
 * unread id as ours.
 */
final class ChainCharge {

    private static final float CHARGING_HELD = -1f;
    private static final float CHARGING_CANCELED = -2f;

    private final IntSupplier ourRootId;

    ChainCharge(IntSupplier ourRootId) {
        this.ourRootId = ourRootId;
    }

    /** Tells whether a chain runs our ControlCore_ChargeKey root interaction. */
    boolean isOurChain(SyncInteractionChain chain) {
        return chargeValueForOurChain(chain) != null;
    }

    /**
     * The client's charge number on the sync data of a chain that runs our charging root interaction,
     * or {@code null} if the chain has no entry for our root id.
     */
    Float chargeValueForOurChain(SyncInteractionChain chain) {
        if (chain.interactionData == null) {
            return null;
        }
        int ourId = ourRootId.getAsInt();
        for (InteractionSyncData data : chain.interactionData) {
            if (data != null && data.rootInteraction == ourId) {
                return data.chargeValue;
            }
        }
        return null;
    }

    /**
     * How a chain update ends the hold: {@code null} while it is still held, otherwise whether it was cancelled.
     * A chain that is over without telling its charge counts as cancelled. Forks share the chain id and never end it.
     */
    Boolean endOfHold(SyncInteractionChain chain) {
        if (chain.forkedId != null) {
            return null;
        }
        Float charge = chargeValueForOurChain(chain);
        if (charge != null && !isStillHeld(charge)) {
            return isCancelled(charge);
        }
        return chain.state == InteractionState.NotFinished ? null : true;
    }

    /** {@code true} when the charge value means the client cancelled the hold. */
    static boolean isCancelled(float chargeValue) {
        return chargeValue == CHARGING_CANCELED;
    }

    /** {@code true} when the charge value means the client is still holding. */
    static boolean isStillHeld(float chargeValue) {
        return chargeValue == CHARGING_HELD;
    }
}
