package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.GuideApi;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.guide.GuideChapter;
import net.ofatech.controlcore.domain.model.guide.GuideEntry;
import net.ofatech.controlcore.domain.model.guide.GuidePart;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the Guide keeps in memory for a player, and what it counts as a bookmark. */
class GuideMemoryRuntimeTest extends RuntimeTestBase {

    GuideApi guide;
    PlayerInfo ana;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        guide = ControlCoreApi.get().guide();
        ana = platform.players.join("Ana");
    }

    static GuideEntry entry(String id) {
        return GuideEntry.of(id, Text.of(id), List.of(GuidePart.paragraph(Text.of("About " + id))));
    }

    static GuideChapter chapter(String id, String entryPrefix, int entries) {
        return GuideChapter.of(
                id,
                Text.of(id),
                java.util.stream.IntStream.range(0, entries)
                        .mapToObj(n -> entry(entryPrefix + n))
                        .toList());
    }

    void leaves(PlayerInfo player) {
        platform.players.leave(player);
        platform.connectedPublisher.publish(new PlayerLeft(player));
    }

    void joins(PlayerInfo player) {
        platform.players.join(player.name());
    }

    @Test
    void aPlayerWhoLeavesIsNotKeptInMemoryAndIsReadAgainFromTheSavedValue() {
        guide.unlock(ana.id(), "acme:seen");
        guide.unlocked(ana.id());
        int cached = platform.saveText.reads.get();
        guide.unlocked(ana.id());
        assertThat(platform.saveText.reads.get()).as("online: kept in memory").isEqualTo(cached);

        leaves(ana);
        joins(ana);

        assertThat(guide.unlocked(ana.id())).containsExactly("acme:seen");
        assertThat(platform.saveText.reads.get())
                .as("after the leave the saved value is read again")
                .isGreaterThan(cached);
    }

    @Test
    void aModWithoutAChapterKeepsItsSavedKeysWhenThePlayerLeavesAndComesBack() {
        guide.unlock(ana.id(), "acme:seen");
        guide.unlock(ana.id(), "beta:other");
        assertThat(guide.unlocked(ana.id())).containsExactlyInAnyOrder("acme:seen", "beta:other");

        leaves(ana);
        joins(ana);

        assertThat(guide.unlocked(ana.id())).containsExactlyInAnyOrder("acme:seen", "beta:other");
    }

    @Test
    void aPlayerWhoIsNotOnlineIsNotKeptInMemoryAfterAnUnlock() {
        platform.players.leave(ana);
        guide.unlock(ana.id(), "acme:seen");
        int before = platform.saveText.reads.get();

        assertThat(guide.unlocked(ana.id())).containsExactly("acme:seen");
        assertThat(guide.unlocked(ana.id())).containsExactly("acme:seen");

        assertThat(platform.saveText.reads.get())
                .as("each read of an offline player opens the saved value, nothing is cached")
                .isGreaterThanOrEqualTo(before + 2);
    }

    @Test
    void aModWithoutAChapterStillKeepsItsKeysThroughALeaveAndAnErasedControlCoreId() {
        guide.unlock(ana.id(), "beta:other");
        leaves(ana);
        joins(ana);

        ControlCoreApi.get().playerData().removeAll("controlcore", ana.id());

        assertThat(guide.unlocked(ana.id())).containsExactly("beta:other");
    }

    @Test
    void aValueRemovedFromOutsideAfterALeaveLeavesNoKeysOfAModWithoutAChapter() {
        guide.unlock(ana.id(), "beta:other");
        leaves(ana);
        joins(ana);

        platform.playerData.remove(ana.id(), "mod:controlcore:guide-unlocks:beta");

        assertThat(guide.unlocked(ana.id())).isEmpty();
    }

    @Test
    void bookmarksOfEntriesThatAreGoneDoNotCountTowardsTheLimitOf32AndStaySaved() {
        guide.register("acme", chapter("acme:old", "acme:old-", 32));
        for (int n = 0; n < 32; n++) {
            assertThat(guide.bookmark(ana.id(), "acme:old-" + n).isSuccess()).isTrue();
        }
        guide.unregister("acme", "acme:old");
        guide.register("acme", chapter("acme:new", "acme:new-", 40));

        assertThat(guide.bookmarks(ana.id())).isEmpty();
        for (int n = 0; n < 32; n++) {
            assertThat(guide.bookmark(ana.id(), "acme:new-" + n).isSuccess())
                    .as("bookmark %d of the listed ones", n)
                    .isTrue();
        }
        assertThat(guide.bookmark(ana.id(), "acme:new-33").isFailure()).isTrue();
        assertThat(guide.bookmark(ana.id(), "acme:new-33").error().code()).isEqualTo("Guide.TooManyBookmarks");

        guide.unregister("acme", "acme:new");
        guide.register("acme", chapter("acme:old", "acme:old-", 32));
        assertThat(guide.bookmarks(ana.id()))
                .as("the hidden ones were kept and come back with their entries")
                .hasSize(32)
                .allMatch(id -> id.startsWith("acme:old-"));
    }

    @Test
    void theCapOnSavedBookmarksDropsHiddenOnesAndNeverAListedOne() {
        guide.register("acme", chapter("acme:z", "acme:z-", 1));
        assertThat(guide.bookmark(ana.id(), "acme:z-0").isSuccess())
                .as("the oldest, and listed")
                .isTrue();
        for (String name : List.of("a", "b", "c")) {
            guide.register("acme", chapter("acme:" + name, "acme:" + name + "-", 40));
            for (int n = 0; n < 31; n++) {
                assertThat(guide.bookmark(ana.id(), "acme:" + name + "-" + n).isSuccess())
                        .isTrue();
            }
            guide.unregister("acme", "acme:" + name);
        }
        guide.register("acme", chapter("acme:e", "acme:e-", 40));
        for (int n = 0; n < 5; n++) {
            assertThat(guide.bookmark(ana.id(), "acme:e-" + n).isSuccess()).isTrue();
        }

        assertThat(guide.bookmarks(ana.id()))
                .as("99 were asked for, 96 kept: three hidden went, the listed oldest stayed")
                .contains("acme:z-0", "acme:e-0", "acme:e-4")
                .hasSize(6);
        guide.register("acme", chapter("acme:a", "acme:a-", 40));
        assertThat(guide.bookmarks(ana.id()))
                .doesNotContain("acme:a-0", "acme:a-1", "acme:a-2")
                .contains("acme:a-3", "acme:a-30");
    }

    @Test
    void hiddenBookmarksAreKeptUpToACapAndTheOldestOnesGoFirst() {
        for (String name : List.of("a", "b", "c")) {
            guide.register("acme", chapter("acme:" + name, "acme:" + name + "-", 40));
            for (int n = 0; n < 32; n++) {
                assertThat(guide.bookmark(ana.id(), "acme:" + name + "-" + n).isSuccess())
                        .isTrue();
            }
            guide.unregister("acme", "acme:" + name);
        }
        guide.register("acme", chapter("acme:d", "acme:d-", 40));
        assertThat(guide.bookmark(ana.id(), "acme:d-0").isSuccess()).isTrue();
        guide.unregister("acme", "acme:d");

        guide.register("acme", chapter("acme:a", "acme:a-", 40));
        guide.register("acme", chapter("acme:b", "acme:b-", 40));
        guide.register("acme", chapter("acme:c", "acme:c-", 40));
        guide.register("acme", chapter("acme:d", "acme:d-", 40));

        assertThat(guide.bookmarks(ana.id()))
                .as("96 can be kept; the 97th pushes out the oldest hidden one, a-0")
                .doesNotContain("acme:a-0")
                .contains("acme:a-1", "acme:b-0", "acme:c-31", "acme:d-0")
                .hasSize(96);
    }
}
