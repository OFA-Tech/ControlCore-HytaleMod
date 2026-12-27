package net.ofatech.controlcore.infrastructure.platforms.hytale.input;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.protocol.InteractionState;
import com.hypixel.hytale.protocol.InteractionSyncData;
import com.hypixel.hytale.protocol.packets.interaction.SyncInteractionChain;
import java.util.function.IntSupplier;
import org.junit.jupiter.api.Test;

class ChainChargeTest {

    private static final int OUR_ROOT_ID = 42;

    private ChainCharge chainCharge(IntSupplier ourRootId) {
        return new ChainCharge(ourRootId);
    }

    private SyncInteractionChain chainWithRoot(int rootInteraction, float chargeValue) {
        SyncInteractionChain chain = new SyncInteractionChain();
        InteractionSyncData data = new InteractionSyncData();
        data.rootInteraction = rootInteraction;
        data.chargeValue = chargeValue;
        data.state = InteractionState.Finished;
        chain.interactionData = new InteractionSyncData[] {data};
        return chain;
    }

    private SyncInteractionChain chainWithNoData() {
        SyncInteractionChain chain = new SyncInteractionChain();
        chain.interactionData = null;
        return chain;
    }

    private SyncInteractionChain chainWithOtherRootOnly(float chargeValue) {
        SyncInteractionChain chain = new SyncInteractionChain();
        InteractionSyncData data = new InteractionSyncData();
        data.rootInteraction = 999;
        data.chargeValue = chargeValue;
        data.state = InteractionState.Finished;
        chain.interactionData = new InteractionSyncData[] {data};
        return chain;
    }

    @Test
    void onlyAnEndOfOurOwnChainEndsTheHold() {
        ChainCharge cc = chainCharge(() -> OUR_ROOT_ID);
        SyncInteractionChain held = chainWithRoot(OUR_ROOT_ID, -1f);
        held.state = InteractionState.NotFinished;
        assertThat(cc.endOfHold(held)).isNull();
        assertThat(cc.endOfHold(chainWithRoot(OUR_ROOT_ID, 0f))).isFalse();
        assertThat(cc.endOfHold(chainWithRoot(OUR_ROOT_ID, -2f))).isTrue();

        SyncInteractionChain over = chainWithNoData();
        over.state = InteractionState.Failed;
        assertThat(cc.endOfHold(over)).isTrue();
        SyncInteractionChain quiet = chainWithNoData();
        quiet.state = InteractionState.NotFinished;
        assertThat(cc.endOfHold(quiet)).isNull();

        SyncInteractionChain fork = chainWithRoot(OUR_ROOT_ID, 0f);
        fork.forkedId = new com.hypixel.hytale.protocol.ForkedChainId();
        assertThat(cc.endOfHold(fork)).isNull();
    }

    @Test
    void chargeMinusTwoIsCancelled() {
        ChainCharge cc = chainCharge(() -> OUR_ROOT_ID);
        assertThat(ChainCharge.isCancelled(-2f)).isTrue();
        assertThat(ChainCharge.isCancelled(-1f)).isFalse();
        assertThat(ChainCharge.isCancelled(0f)).isFalse();
    }

    @Test
    void chargeMinusOneIsStillHeld() {
        ChainCharge cc = chainCharge(() -> OUR_ROOT_ID);
        assertThat(ChainCharge.isStillHeld(-1f)).isTrue();
        assertThat(ChainCharge.isStillHeld(-2f)).isFalse();
        assertThat(ChainCharge.isStillHeld(0f)).isFalse();
    }

    @Test
    void ourChainIsRecognised() {
        ChainCharge cc = chainCharge(() -> OUR_ROOT_ID);
        assertThat(cc.isOurChain(chainWithRoot(OUR_ROOT_ID, 1.5f))).isTrue();
        assertThat(cc.isOurChain(chainWithOtherRootOnly(1.5f))).isFalse();
        assertThat(cc.isOurChain(chainWithNoData())).isFalse();
    }

    @Test
    void chargeValueReadFromOurEntryNotFirst() {
        // Our entry is second, not first: the reader must scan all entries for our root id.
        SyncInteractionChain chain = new SyncInteractionChain();
        InteractionSyncData other = new InteractionSyncData();
        other.rootInteraction = 7;
        other.chargeValue = -2f;
        other.state = InteractionState.Finished;
        InteractionSyncData ours = new InteractionSyncData();
        ours.rootInteraction = OUR_ROOT_ID;
        ours.chargeValue = 2.5f;
        ours.state = InteractionState.Finished;
        chain.interactionData = new InteractionSyncData[] {other, ours};

        ChainCharge cc = chainCharge(() -> OUR_ROOT_ID);
        assertThat(cc.chargeValueForOurChain(chain)).isEqualTo(2.5f);
    }

    @Test
    void noEntryForOurRootReturnsNull() {
        ChainCharge cc = chainCharge(() -> OUR_ROOT_ID);
        assertThat(cc.chargeValueForOurChain(chainWithOtherRootOnly(1.5f))).isNull();
        assertThat(cc.chargeValueForOurChain(chainWithNoData())).isNull();
    }

    @Test
    void cancelMinusTwoIsDetected() {
        ChainCharge cc = chainCharge(() -> OUR_ROOT_ID);
        Float charge = cc.chargeValueForOurChain(chainWithRoot(OUR_ROOT_ID, -2f));
        assertThat(charge).isNotNull();
        assertThat(ChainCharge.isCancelled(charge)).isTrue();
    }

    @Test
    void normalReleaseValueIsNotCancelled() {
        ChainCharge cc = chainCharge(() -> OUR_ROOT_ID);
        Float charge = cc.chargeValueForOurChain(chainWithRoot(OUR_ROOT_ID, 3.0f));
        assertThat(charge).isNotNull();
        assertThat(ChainCharge.isCancelled(charge)).isFalse();
        assertThat(ChainCharge.isStillHeld(charge)).isFalse();
    }

    @Test
    void stillHeldMinusOneMeansNotAnEnd() {
        ChainCharge cc = chainCharge(() -> OUR_ROOT_ID);
        Float charge = cc.chargeValueForOurChain(chainWithRoot(OUR_ROOT_ID, -1f));
        assertThat(charge).isNotNull();
        assertThat(ChainCharge.isStillHeld(charge)).isTrue();
        assertThat(ChainCharge.isCancelled(charge)).isFalse();
    }
}
