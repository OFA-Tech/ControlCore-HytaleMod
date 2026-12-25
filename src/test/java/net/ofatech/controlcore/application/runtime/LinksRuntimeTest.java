package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import net.ofatech.controlcore.api.Answers;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HealthApi;
import net.ofatech.controlcore.api.Link;
import net.ofatech.controlcore.api.LinkContext;
import net.ofatech.controlcore.api.LinkStatus;
import net.ofatech.controlcore.api.LinkStatus.State;
import net.ofatech.controlcore.api.LinksApi;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.controlcore.domain.event.ServerConfigChanged;
import net.ofatech.controlcore.domain.event.ServerStarted;
import net.ofatech.controlcore.domain.event.SettingChanged;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingScope;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class LinksRuntimeTest extends RuntimeTestBase {

    private static final String SUIT = "technicalcore:suit-traits";
    private static final String HELIX = "OFATech:HelixCore";

    private final List<String> calls = new ArrayList<>();
    private LinksApi links;

    interface Radiation {
        Integer at(String place);
    }

    record Eclipse(String world) implements DomainEvent {}

    @BeforeEach
    void startUp() {
        runtime.setup();
        runtime.start();
        links = ControlCoreApi.get().links();
    }

    @Test
    void linksWaitForTheServerAndThenStartInIdOrder() {
        links.register(link("b:two", context -> calls.add("two")));
        links.register(link("a:one", context -> calls.add("one")));
        assertThat(calls).isEmpty();
        assertThat(state("a:one")).isEqualTo(State.WAITING);

        serverStarted();
        serverStarted();

        assertThat(calls).containsExactly("one", "two");
        assertThat(links.list()).extracting(status -> status.link().id()).containsExactly("a:one", "b:two");
        assertThat(state("a:one")).isEqualTo(State.ON);
    }

    @Test
    void aLinkRegisteredAfterTheServerStartedStartsAtOnce() {
        serverStarted();

        links.register(link(SUIT, context -> calls.add("start")));

        assertThat(calls).containsExactly("start");
    }

    @Test
    void aMissingOrStoppedModKeepsTheLinkOffWithoutTouchingItsCode() {
        platform.modCatalog.add("OFATech:Other", false);
        links.register(link(SUIT, context -> calls.add("start"), new Link.Needs(HELIX, "")));

        serverStarted();

        assertThat(calls).isEmpty();
        assertThat(state(SUIT)).isEqualTo(State.MISSING_MOD);
        assertThat(logged())
                .containsExactly("INFO Link technicalcore:suit-traits (Suits raise traits): off, OFATech:HelixCore is"
                        + " not installed or not running");
    }

    @Test
    void theNeededVersionIsChecked() {
        platform.modCatalog.add(HELIX, false);
        links.register(link("a:old", context -> calls.add("old"), new Link.Needs(HELIX, ">=2.0.0")));
        links.register(link("a:fits", context -> calls.add("fits"), new Link.Needs("ofatech:helixcore", ">=0.2.0")));
        links.register(link("a:any", context -> calls.add("any"), new Link.Needs(HELIX, "*")));
        links.register(link("a:typo", context -> calls.add("typo"), new Link.Needs(HELIX, ">=two")));

        serverStarted();

        assertThat(calls).containsExactly("any", "fits");
        assertThat(state("a:old")).isEqualTo(State.WRONG_VERSION);
        assertThat(reason("a:old")).isEqualTo("needs OFATech:HelixCore >=2.0.0, found 1.0.0");
        assertThat(state("a:typo")).isEqualTo(State.FAILED);
    }

    @Test
    void aStartThatFailsIsUndoneAndTheOtherLinksStillRun() {
        links.register(link("a:broken", context -> {
            context.offer(Radiation.class, 0, place -> 1);
            context.subscribe(Eclipse.class, event -> calls.add("heard"));
            context.onStop(() -> calls.add("first"));
            context.onStop(() -> calls.add("second"));
            throw new NoClassDefFoundError("helix/Traits");
        }));
        links.register(link("b:fine", context -> calls.add("fine")));

        serverStarted();
        ControlCoreApi.get().events().publish(new Eclipse("default"));

        assertThat(calls).containsExactly("second", "first", "fine");
        assertThat(state("a:broken")).isEqualTo(State.FAILED);
        assertThat(reason("a:broken")).contains("helix/Traits");
        assertThat(links.askFirst(Radiation.class, radiation -> radiation.at("here")))
                .isEmpty();
        assertThat(links.askAll(Radiation.class, radiation -> radiation.at("here")))
                .as("a safety question must be able to see it")
                .isEqualTo(new Answers<>(List.of(), List.of("a:broken")));
    }

    @Test
    void fourFailuresAndASuccessKeepALinkOnFiveInARowSwitchItOff() {
        AtomicReference<LinkContext> context = new AtomicReference<>();
        links.register(link(SUIT, context::set));
        serverStarted();

        fail(context.get(), 4);
        context.get().run(() -> calls.add("worked"));
        fail(context.get(), 4);
        assertThat(state(SUIT)).isEqualTo(State.ON);
        assertThat(errors()).as("only the first failure is logged").hasSize(1);

        fail(context.get(), 1);
        assertThat(state(SUIT)).isEqualTo(State.FAILED);
        assertThat(errors()).hasSize(2);

        context.get().run(() -> calls.add("after"));
        assertThat(calls).containsExactly("worked");
        assertThatThrownBy(() -> context.get().offer(Radiation.class, 0, place -> 1))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void aFailingListenerCountsAgainstItsLink() {
        links.register(link(
                SUIT,
                context -> context.subscribe(Eclipse.class, event -> {
                    calls.add(event.world());
                    throw new IllegalStateException("no");
                })));
        serverStarted();

        for (int i = 0; i < 7; i++) {
            ControlCoreApi.get().events().publish(new Eclipse("w" + i));
        }

        assertThat(calls).containsExactly("w0", "w1", "w2", "w3", "w4");
        assertThat(state(SUIT)).isEqualTo(State.FAILED);
    }

    @Test
    void oneListenerThatAlwaysFailsSwitchesTheLinkOffWhileTheRestWorks() {
        AtomicReference<LinkContext> context = new AtomicReference<>();
        links.register(link(SUIT, started -> {
            context.set(started);
            started.offer(Radiation.class, 0, place -> 1);
            started.subscribe(Eclipse.class, event -> {
                throw new IllegalStateException("no");
            });
            started.subscribe(Eclipse.class, event -> calls.add(event.world()));
        }));
        serverStarted();

        for (int i = 0; i < 5; i++) {
            assertThat(state(SUIT)).isEqualTo(State.ON);
            ControlCoreApi.get().events().publish(new Eclipse("w" + i));
            links.askFirst(Radiation.class, radiation -> radiation.at("here"));
            context.get().run(() -> {});
        }

        assertThat(state(SUIT)).isEqualTo(State.FAILED);
        assertThat(errors()).as("the first failure and the switch-off").hasSize(2);
    }

    @Test
    void oneServiceThatAlwaysFailsSwitchesTheLinkOffWhileTheRestWorks() {
        links.register(link(SUIT, context -> {
            context.offer(Radiation.class, 0, place -> {
                throw new IllegalStateException("no");
            });
            context.offer(Comparable.class, 0, other -> 1);
            context.subscribe(Eclipse.class, event -> calls.add(event.world()));
        }));
        serverStarted();

        for (int i = 0; i < 5; i++) {
            assertThat(state(SUIT)).isEqualTo(State.ON);
            links.askFirst(Radiation.class, radiation -> radiation.at("here"));
            links.askFirst(Comparable.class, one -> 1);
            ControlCoreApi.get().events().publish(new Eclipse("w" + i));
        }

        assertThat(state(SUIT)).isEqualTo(State.FAILED);
    }

    @Test
    void runFailingEveryTimeSwitchesTheLinkOffWhileAListenerWorks() {
        AtomicReference<LinkContext> context = new AtomicReference<>();
        links.register(link(SUIT, started -> {
            context.set(started);
            started.subscribe(Eclipse.class, event -> calls.add(event.world()));
        }));
        serverStarted();

        for (int i = 0; i < 5; i++) {
            fail(context.get(), 1);
            ControlCoreApi.get().events().publish(new Eclipse("w" + i));
        }

        assertThat(state(SUIT)).isEqualTo(State.FAILED);
    }

    @Test
    void aLinkStopsWhenItsModIsUnloadedAndStartsWhenItIsBack() {
        platform.modCatalog.add(HELIX, false);
        links.register(startStopLink());
        serverStarted();
        platform.scheduler.runAll();
        assertThat(calls).containsExactly("start");

        platform.modCatalog.mods.clear();
        platform.scheduler.runAll();
        platform.scheduler.runAll();
        assertThat(calls).containsExactly("start", "stop");
        assertThat(state(SUIT)).isEqualTo(State.MISSING_MOD);

        platform.modCatalog.add(HELIX, false);
        platform.scheduler.runAll();
        platform.scheduler.runAll();
        assertThat(calls).containsExactly("start", "stop", "start");
        assertThat(state(SUIT)).isEqualTo(State.ON);
        assertThat(logged()).as("one line per change").hasSize(3);
    }

    @Test
    void aModReloadedBetweenTwoChecksRestartsTheLinkEvenAfterItFailed() {
        platform.modCatalog.add(HELIX, false);
        AtomicReference<LinkContext> context = new AtomicReference<>();
        links.register(new Link(SUIT, Text.of("a"), Text.of("b"), List.of(new Link.Needs(HELIX, "")), started -> {
            context.set(started);
            calls.add("start");
        }));
        serverStarted();

        reloadHelix();
        platform.scheduler.runAll();
        assertThat(calls).as("the old classes are of no use").containsExactly("start", "start");

        fail(context.get(), 5);
        platform.scheduler.runAll();
        assertThat(state(SUIT)).as("the same mod gives no new try").isEqualTo(State.FAILED);

        reloadHelix();
        platform.scheduler.runAll();
        assertThat(state(SUIT)).isEqualTo(State.ON);
    }

    @Test
    void aModThatComesBackDoesNotTurnOnALinkAnAdminSwitchedOff() {
        platform.modCatalog.add(HELIX, false);
        links.register(startStopLink());
        serverStarted();
        set("false");

        reloadHelix();
        platform.scheduler.runAll();
        assertThat(state(SUIT)).isEqualTo(State.OFF_BY_ADMIN);

        set("true");
        assertThat(calls).containsExactly("start", "stop", "start");
    }

    @Test
    void theAdminSwitchWorksAtOnceAndGivesAFailedLinkAnotherTry() {
        AtomicReference<LinkContext> context = new AtomicReference<>();
        links.register(link(SUIT, started -> {
            calls.add("start");
            context.set(started);
            started.offer(Radiation.class, 0, place -> 1);
            started.onStop(() -> calls.add("stop"));
        }));
        serverStarted();

        set("false");
        assertThat(state(SUIT)).isEqualTo(State.OFF_BY_ADMIN);
        assertThat(links.askAll(Radiation.class, radiation -> radiation.at("here")))
                .as("off by choice is not a failure")
                .isEqualTo(new Answers<>(List.of(), List.of()));

        set("true");
        assertThat(state(SUIT)).isEqualTo(State.ON);
        assertThat(calls).containsExactly("start", "stop", "start");

        fail(context.get(), 5);
        assertThat(state(SUIT)).isEqualTo(State.FAILED);
        set("false");
        set("true");
        assertThat(state(SUIT)).isEqualTo(State.ON);
    }

    @Test
    void aLinkSwitchedOffBeforeTheStartNeverRuns() {
        links.register(link(SUIT, context -> calls.add("start")));
        set("false");
        assertThat(state(SUIT)).isEqualTo(State.OFF_BY_ADMIN);

        serverStarted();

        assertThat(calls).isEmpty();
        assertThat(state(SUIT)).isEqualTo(State.OFF_BY_ADMIN);
    }

    @Test
    void closingStopsAndRemovesALinkAndRegisteringAgainReplacesIt() {
        serverStarted();
        Subscription old = links.register(link(SUIT, context -> context.onStop(() -> calls.add("old stopped"))));
        Subscription current = links.register(link(SUIT, context -> context.onStop(() -> calls.add("new stopped"))));
        assertThat(calls).containsExactly("old stopped");

        old.close();
        assertThat(state(SUIT)).isEqualTo(State.ON);

        current.close();
        current.close();
        assertThat(calls).containsExactly("old stopped", "new stopped");
        assertThat(links.list()).isEmpty();
    }

    @Test
    void shuttingDownStopsTheLinksEvenIfACleanupFails() {
        links.register(link(SUIT, context -> {
            context.onStop(() -> calls.add("last"));
            context.onStop(() -> {
                throw new NoSuchMethodError("gone");
            });
        }));
        serverStarted();

        runtime.shutdown();

        assertThat(calls).containsExactly("last");
    }

    @Test
    void aCleanupThatFailsIsLoggedWithoutItsMessage() {
        links.register(link(
                SUIT,
                context -> context.onStop(() -> {
                    throw new IllegalStateException("the code is hunter2");
                })));
        serverStarted();

        runtime.shutdown();

        assertThat(errors()).anyMatch(line -> line.contains("did not clean up everything"));
        assertThat(platform.log.lines).noneMatch(line -> line.contains("hunter2"));
    }

    @Test
    void askFirstTakesTheHigherPriorityThenTheModIdThenTheNextIfOneFails() {
        links.register(link("night:r", context -> context.offer(Radiation.class, 0, place -> 1)));
        links.register(link("blood:r", context -> context.offer(Radiation.class, 0, place -> 2)));
        links.register(link("silent:r", context -> context.offer(Radiation.class, 5, place -> null)));
        links.register(link(
                "broken:r",
                context -> context.offer(Radiation.class, 9, place -> {
                    throw new AbstractMethodError("old build");
                })));
        assertThat(links.askFirst(Radiation.class, radiation -> radiation.at("here")))
                .as("nobody has started")
                .isEmpty();

        serverStarted();

        assertThat(links.askFirst(Radiation.class, radiation -> radiation.at("here")))
                .contains(2);
    }

    @Test
    void askAllGivesEveryAnswerAndNamesTheLinksThatFailed() {
        links.register(link("a:r", context -> context.offer(Radiation.class, 0, place -> 1)));
        links.register(link(
                "b:r",
                context -> context.offer(Radiation.class, 0, place -> {
                    throw new IllegalStateException("no");
                })));
        links.register(link("c:r", context -> context.offer(Radiation.class, 3, place -> 3)));
        serverStarted();

        for (int i = 0; i < 7; i++) {
            assertThat(links.askAll(Radiation.class, radiation -> radiation.at("here")))
                    .as("before and after it is switched off")
                    .isEqualTo(new Answers<>(List.of(3, 1), List.of("b:r")));
        }
        assertThat(state("b:r")).isEqualTo(State.FAILED);
    }

    @Test
    void badInputIsRefused() {
        assertThatThrownBy(() -> link("no-mod", context -> {})).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> new Link.Needs(" ", "")).isInstanceOf(DomainException.class);
        assertThat(link("TechnicalCore:Suit-Traits", context -> {}).id()).isEqualTo(SUIT);
    }

    @Test
    void adminsSeeLinksOnTheHealthPageAndWithTheCommand() {
        assertThat(reply()).isEqualTo("No mod has registered a link.");
        links.register(link(SUIT, context -> {}));
        links.register(link("a:broken", context -> {
            throw new IllegalStateException("no");
        }));
        serverStarted();

        assertThat(reply()).contains("technicalcore:suit-traits (Suits raise traits): on");
        assertThat(reply()).contains("a:broken (Suits raise traits): off, failed to start");
        assertThat(section().lines()).hasSize(2);
        assertThat(section().lines().getFirst().warning()).isTrue();
        assertThat(section().lines().getLast().warning()).isFalse();
    }

    @Test
    void onlyAdminsSeeLinksAndTheirSwitches() {
        links.register(link(SUIT, context -> {}));
        PlayerInfo player = platform.players.join("Player");
        assertThat(links.actingFor(player.id()).list()).hasSize(1);

        platform.deniedNodes.add("settings");
        platform.deniedNodes.add("admin");

        assertThat(links.actingFor(player.id()).list()).isEmpty();
        assertThat(platform.commands.run("cc-links", player, Map.of()).isFailure())
                .isTrue();
        assertThat(ControlCoreApi.get()
                        .settings()
                        .actingFor(player.id())
                        .write(SettingId.of("technicalcore:link-suit-traits"), Optional.empty(), "false")
                        .isFailure())
                .isTrue();
    }

    private static Link link(String id, Consumer<LinkContext> start, Link.Needs... needs) {
        return new Link(id, Text.of("Suits raise traits"), Text.of("Suits strengthen traits."), List.of(needs), start);
    }

    private Link startStopLink() {
        return link(
                SUIT,
                context -> {
                    calls.add("start");
                    context.onStop(() -> calls.add("stop"));
                },
                new Link.Needs(HELIX, ""));
    }

    private void reloadHelix() {
        platform.modCatalog.mods.clear();
        platform.modCatalog.add(HELIX, false);
    }

    private static void fail(LinkContext context, int times) {
        for (int i = 0; i < times; i++) {
            context.run(() -> {
                throw new IllegalStateException("no");
            });
        }
    }

    private void serverStarted() {
        platform.connectedPublisher.publish(new ServerStarted());
    }

    private void set(String value) {
        assertThat(ControlCoreApi.get()
                        .settings()
                        .write(SettingId.of("technicalcore:link-suit-traits"), Optional.empty(), value)
                        .isSuccess())
                .isTrue();
    }

    private State state(String id) {
        return status(id).state();
    }

    private String reason(String id) {
        return status(id).reason().fallbackText();
    }

    private LinkStatus status(String id) {
        return links.list().stream()
                .filter(status -> status.link().id().equals(id))
                .findFirst()
                .orElseThrow();
    }

    private List<String> logged() {
        return platform.log.lines.stream()
                .filter(line -> line.startsWith("INFO Link "))
                .toList();
    }

    private List<String> errors() {
        return platform.log.lines.stream()
                .filter(line -> line.startsWith("ERROR "))
                .toList();
    }

    private String reply() {
        return platform.commands
                .runAsConsole("cc-links", Map.of())
                .value()
                .text()
                .orElse("");
    }

    private HealthApi.Section section() {
        return ControlCoreApi.get().health().sections().stream()
                .filter(one -> one.title().equals("Links between mods"))
                .findFirst()
                .orElseThrow();
    }

    @Test
    void aLinkThatRecursesForeverIsContainedLikeAnyOtherFailure() {
        AtomicReference<LinkContext> context = new AtomicReference<>();
        links.register(link("a:broken", ignored -> {
            throw new StackOverflowError();
        }));
        links.register(link("b:asked", run -> {
            run.offer(Radiation.class, 0, place -> {
                throw new StackOverflowError();
            });
            run.onStop(() -> {
                throw new StackOverflowError();
            });
            context.set(run);
        }));

        serverStarted();

        assertThat(state("a:broken")).isEqualTo(State.FAILED);
        assertThat(links.askAll(Radiation.class, radiation -> radiation.at("here"))
                        .failedLinks())
                .contains("b:asked");
        context.get().run(() -> {
            throw new StackOverflowError();
        });
        fail(context.get(), 4);
        assertThat(state("b:asked")).isEqualTo(State.FAILED);
    }

    @Test
    void aFailingSettingListenerIsLoggedWithoutTheValueItQuotes() {
        links.register(link(SUIT, context -> {
            context.subscribe(SettingChanged.class, event -> {
                throw new IllegalStateException("s3cret");
            });
            context.subscribe(ServerConfigChanged.class, event -> {
                throw new IllegalStateException("s3cret");
            });
        }));
        serverStarted();

        for (int i = 0; i < 5; i++) {
            platform.connectedPublisher.publish(
                    new SettingChanged(SettingId.of("a:b"), SettingScope.SERVER, Optional.empty(), "old", "new"));
            platform.connectedPublisher.publish(new ServerConfigChanged(SettingId.of("a:c"), "old", "new"));
        }

        assertThat(state(SUIT)).isEqualTo(State.FAILED);
        assertThat(platform.log.lines).noneMatch(line -> line.contains("s3cret"));
        assertThat(reason(SUIT)).doesNotContain("s3cret");
        assertThat(status(SUIT).reason().toString()).doesNotContain("s3cret");
    }

    @Test
    void aFailingServiceOrListenerIsNotQuoted() {
        links.register(link(SUIT, context -> {
            context.offer(Radiation.class, 0, place -> {
                throw new IllegalStateException("typed s3cr3t");
            });
            context.subscribe(Eclipse.class, event -> {
                throw new IllegalStateException("typed s3cr3t");
            });
        }));
        serverStarted();

        links.askAll(Radiation.class, radiation -> radiation.at("here"));
        ControlCoreApi.get().events().publish(new Eclipse("default"));

        assertThat(platform.log.lines)
                .filteredOn(line -> line.contains("Link " + SUIT + " failed"))
                .hasSize(2);
        assertThat(platform.log.contains("s3cr3t")).isFalse();
    }

    @Test
    void aListenerThatBreaksInANewWayAfterAGoodRunIsSaidAgain() {
        links.register(link(
                SUIT,
                context -> context.subscribe(Eclipse.class, event -> {
                    if (event.world().equals("a")) {
                        throw new IllegalStateException();
                    }
                    if (event.world().equals("b")) {
                        throw new IllegalArgumentException();
                    }
                })));
        serverStarted();

        for (String world : new String[] {"a", "ok", "b"}) {
            ControlCoreApi.get().events().publish(new Eclipse(world));
        }

        assertThat(platform.log.lines)
                .filteredOn(line -> line.contains("Link " + SUIT + " failed"))
                .hasSize(2);
    }
}
