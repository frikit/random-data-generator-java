/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.junit;

import static io.github.frikit.rdg.junit.EngineTestSupport.draw;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.DynamicContainer.dynamicContainer;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import io.github.frikit.rdg.generator.RandomDataGenerator;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.DynamicNode;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.DynamicTestInvocationContext;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.InvocationInterceptor;
import org.junit.jupiter.api.extension.LifecycleMethodExecutionExceptionHandler;
import org.junit.jupiter.api.extension.ReflectiveInvocationContext;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.platform.engine.reporting.ReportEntry;
import org.junit.platform.testkit.engine.EngineExecutionResults;

/**
 * Verifies that a failure which JUnit reports for a container or for a dynamic test, and so never passes to
 * {@code TestWatcher}, still reports the seed that produced its data, once, with replay commands that give the
 * failing code the same values again: a {@code @BeforeAll} or {@code @AfterAll} method, a {@code PER_CLASS}
 * constructor, a {@code @TestFactory} method with its lifecycle methods, and a dynamic test. Nothing is reported
 * for what did not fail in the end: an aborted method, an exception that another handler consumed, and code
 * that took no generated data. Nothing is reported either for a {@code @MethodSource} factory that started no
 * invocation, because JUnit shows no extension whether it failed, was aborted or gave no arguments. A dynamic
 * test is the exception to "did not fail in the end": JUnit shows an extension only that it threw, so its report
 * says that and no more.
 */
class RdgExtensionContainerFailureEngineTest {

    private static final Pattern GRADLE_CLASS_REPLAY = Pattern.compile(
            "Replay with Gradle: RDG_JUNIT_CLASS_RECIPE='([^']+)' \\./gradlew test --tests '([^']+)' --rerun\\R");
    private static final Pattern MAVEN_CLASS_REPLAY =
            Pattern.compile("Replay with Maven: mvn test -Dtest='([^']+)' -Drdg\\.junit\\.class-recipe='([^']+)'\\R");
    private static final Pattern GRADLE_REPLAY = Pattern.compile(
            "Replay with Gradle: RDG_JUNIT_RECIPE=(base64:[A-Za-z0-9_-]+) \\./gradlew test --tests '([^']+)' --rerun");

    /** What each fixture drew, in the order of the runs of one test. */
    static final List<Integer> VALUES = new CopyOnWriteArrayList<>();

    @Test
    void aFailingBeforeAllMethodReportsTheClassScopedSeedAndItsCommandReplaysIt() {
        EngineTestSupport.Captured first = runClassFailure(BeforeAllFailingFixture.class);

        String seed = singleEntry(first.results(), RdgExtension.REPORT_ENTRY_KEY);
        assertTrue(singleEntry(first.results(), RdgExtension.RECIPE_REPORT_ENTRY_KEY)
                .contains("seed=" + seed));
        assertTrue(
                first.stderr()
                        .contains("random-data-generator: a @BeforeAll method of 'BeforeAllFailingFixture' failed with"
                                + " class-scoped seed " + seed + ". Annotate 'BeforeAllFailingFixture' with @RdgSeed("
                                + seed + "L) to reproduce this run."),
                first.stderr());
        assertEquals(List.of(draw(EngineTestSupport.newSession(Long.parseLong(seed)))), VALUES);
        assertClassReplayRepeatsTheValues(BeforeAllFailingFixture.class, first.stderr());
    }

    @Test
    void aFailingBeforeAllMethodOfAPinnedClassNamesThePinnedSeed() {
        EngineTestSupport.Captured run = runClassFailure(PinnedBeforeAllFailingFixture.class);

        assertEquals("42", singleEntry(run.results(), RdgExtension.REPORT_ENTRY_KEY));
        assertTrue(
                run.stderr()
                        .contains("random-data-generator: a @BeforeAll method of 'PinnedBeforeAllFailingFixture' failed"
                                + " with pinned class-scoped seed 42." + System.lineSeparator()),
                run.stderr());
    }

    @Test
    void aFailingAfterAllMethodReportsTheClassScopedSeed() {
        EngineTestSupport.Captured first = runClassFailure(AfterAllFailingFixture.class);

        String seed = singleEntry(first.results(), RdgExtension.REPORT_ENTRY_KEY);
        assertTrue(
                first.stderr()
                        .contains("random-data-generator: an @AfterAll method of 'AfterAllFailingFixture' failed with"
                                + " class-scoped seed " + seed + "."),
                first.stderr());
        assertClassReplayRepeatsTheValues(AfterAllFailingFixture.class, first.stderr());
    }

    @Test
    void aFailingPerClassConstructorReportsTheClassScopedSeed() {
        EngineTestSupport.Captured first = runClassFailure(PerClassConstructorFailingFixture.class);

        String seed = singleEntry(first.results(), RdgExtension.REPORT_ENTRY_KEY);
        assertTrue(
                first.stderr()
                        .contains("random-data-generator: the constructor of 'PerClassConstructorFailingFixture' failed"
                                + " with class-scoped seed " + seed + "."),
                first.stderr());
        assertClassReplayRepeatsTheValues(PerClassConstructorFailingFixture.class, first.stderr());
    }

    @Test
    void aFailingConstructorOfAParameterizedClassInvocationReportsTheSeedOfItsClass() {
        EngineTestSupport.Captured first = runClassFailure(ParameterizedClassConstructorFailingFixture.class);

        String seed = singleEntry(first.results(), RdgExtension.REPORT_ENTRY_KEY);
        assertTrue(
                first.stderr()
                        .contains("random-data-generator: the constructor of"
                                + " 'ParameterizedClassConstructorFailingFixture' failed with class-scoped seed " + seed
                                + "."),
                first.stderr());
        assertClassReplayRepeatsTheValues(ParameterizedClassConstructorFailingFixture.class, first.stderr());
    }

    @Test
    void aFailingNestedBeforeAllMethodAlsoRestoresTheEnclosingClass() {
        EngineTestSupport.Captured first = runClassFailure(NestedBeforeAllFailingFixture.class);

        singleEntry(first.results(), RdgExtension.REPORT_ENTRY_KEY);
        assertTrue(
                first.stderr().contains("random-data-generator: a @BeforeAll method of 'Inner' failed with"),
                first.stderr());
        assertTrue(
                first.stderr()
                        .contains(
                                "random-data-generator: class-scoped configuration of 'NestedBeforeAllFailingFixture'"),
                first.stderr());
        assertTrue(first.stderr().contains("L) and keep the failing class's @RdgSeed."), first.stderr());
        Matcher gradle = GRADLE_CLASS_REPLAY.matcher(first.stderr());
        assertTrue(gradle.find(), first.stderr());
        assertEquals(
                List.of(
                        NestedBeforeAllFailingFixture.class.getCanonicalName(),
                        NestedBeforeAllFailingFixture.Inner.class.getCanonicalName()),
                Stream.of(gradle.group(1).split(","))
                        .map(entry -> entry.substring(0, entry.indexOf('=')))
                        .toList(),
                "the enclosing class comes first, then the class that failed");
        assertEquals(NestedBeforeAllFailingFixture.class.getName(), gradle.group(2));

        EngineTestSupport.run(NestedBeforeAllFailingFixture.class, Map.of("rdg.junit.class-recipe", gradle.group(1)));

        assertEquals(4, VALUES.size());
        assertEquals(VALUES.subList(0, 2), VALUES.subList(2, 4), "the outer and the nested @BeforeAll data");
    }

    @Test
    void aClassLevelFailureThatTookNoGeneratedDataReportsNothing() {
        EngineTestSupport.Captured run = EngineTestSupport.runCapturingStderr(PlainBeforeAllFailingFixture.class);

        run.results().containerEvents().assertStatistics(stats -> stats.failed(1));
        assertNothingReported(run);
    }

    @Test
    void anAbortedBeforeAllMethodReportsNothing() {
        EngineTestSupport.Captured run = EngineTestSupport.runCapturingStderr(AbortedBeforeAllFixture.class);

        run.results()
                .containerEvents()
                .assertStatistics(stats -> stats.aborted(1).failed(0));
        assertNothingReported(run);
    }

    @Test
    void aFailingPerMethodConstructorIsReportedOnceAsItsTest() {
        EngineTestSupport.Captured run = EngineTestSupport.runCapturingStderr(PerMethodConstructorFailingFixture.class);

        run.results().testEvents().assertStatistics(stats -> stats.failed(1));
        String seed = singleEntry(run.results(), RdgExtension.REPORT_ENTRY_KEY);
        assertTrue(
                run.stderr().contains("random-data-generator: test 'never()' failed with seed " + seed), run.stderr());
        assertFalse(run.stderr().contains("the constructor of"), run.stderr());
    }

    @Test
    void aFailingBeforeEachMethodIsReportedOnceAsItsTest() {
        EngineTestSupport.Captured run = EngineTestSupport.runCapturingStderr(BeforeEachFailingFixture.class);

        run.results().testEvents().assertStatistics(stats -> stats.failed(1));
        singleEntry(run.results(), RdgExtension.REPORT_ENTRY_KEY);
        singleEntry(run.results(), RdgExtension.RECIPE_REPORT_ENTRY_KEY);
    }

    @Test
    void aMethodSourceFactoryThatStartsNoInvocationReportsNothingWhateverItsOutcome() {
        // JUnit shows no extension how the factory of a parameterized test ended: a factory that failed, one
        // that was aborted and one that gave no arguments all leave a test without an invocation. The first
        // three fixtures below fail, the fourth is aborted and the fifth passes. The extension reports only
        // what JUnit confirms as failed, so it reports none of them.
        for (Class<?> failing :
                List.of(FactoryFailingFixture.class, PinnedFactoryFailingFixture.class, EmptyFactoryFixture.class)) {
            EngineTestSupport.Captured run = runClassFailure(failing);
            assertNothingReported(run);
        }

        EngineTestSupport.Captured aborted = EngineTestSupport.runCapturingStderr(AbortedFactoryFixture.class);
        aborted.results()
                .containerEvents()
                .assertStatistics(stats -> stats.aborted(1).failed(0));
        assertNothingReported(aborted);

        EngineTestSupport.Captured allowedEmpty =
                EngineTestSupport.runCapturingStderr(AllowedEmptyFactoryFixture.class);
        allowedEmpty
                .results()
                .containerEvents()
                .assertStatistics(stats -> stats.aborted(0).failed(0));
        assertNothingReported(allowedEmpty);
    }

    @Test
    void aFactoryWhoseInvocationsRunReportsNothing() {
        EngineTestSupport.Captured run = EngineTestSupport.runCapturingStderr(PassingFactoryFixture.class);

        run.results().testEvents().assertStatistics(stats -> stats.succeeded(1).failed(0));
        assertNothingReported(run);
    }

    @Test
    void aLifecycleFailureThatAnotherHandlerConsumesReportsNothing() {
        // JUnit calls the handler that was registered last first, so the extension sees the exception before
        // the consuming handler in the first fixture of each pair and not at all in the second.
        for (Class<?> consumed : List.of(
                ConsumedAfterBeforeAllFixture.class,
                ConsumedBeforeBeforeAllFixture.class,
                ConsumedAfterAllFixture.class,
                ConsumedTestFactoryBeforeEachFixture.class)) {
            VALUES.clear();
            EngineTestSupport.Captured run = EngineTestSupport.runCapturingStderr(consumed);

            run.results().containerEvents().assertStatistics(stats -> stats.failed(0));
            run.results()
                    .testEvents()
                    .assertStatistics(stats -> stats.succeeded(1).failed(0));
            assertEquals(1, VALUES.size(), "the lifecycle method of " + consumed.getSimpleName() + " drew and threw");
            assertNothingReported(run);
        }
    }

    @Test
    void aLifecycleFailureThatAnotherHandlerTurnsIntoAnAbortReportsNothing() {
        EngineTestSupport.Captured run = EngineTestSupport.runCapturingStderr(AbortedByHandlerFixture.class);

        run.results()
                .containerEvents()
                .assertStatistics(stats -> stats.aborted(1).failed(0));
        assertNothingReported(run);
    }

    @Test
    void anAbortThatAnotherHandlerTurnsIntoAFailureIsReportedOnce() {
        // JUnit calls the handler or interceptor that was registered first last, so the extension sees the abort
        // before the other extension turns it into a failure of the class or of the @TestFactory method.
        for (Class<?> fixture : List.of(PromotedAbortBeforeAllFixture.class, PromotedAbortAfterAllFixture.class)) {
            VALUES.clear();
            EngineTestSupport.Captured run = runClassFailure(fixture);

            String seed = singleEntry(run.results(), RdgExtension.REPORT_ENTRY_KEY);
            assertTrue(
                    run.stderr()
                            .contains("method of '" + fixture.getSimpleName() + "' failed with class-scoped seed "
                                    + seed + "."),
                    run.stderr());
            assertClassReplayRepeatsTheValues(fixture, run.stderr());
        }

        VALUES.clear();
        EngineTestSupport.Captured constructor = runClassFailure(PromotedAbortPerClassConstructorFixture.class);
        String constructorSeed = singleEntry(constructor.results(), RdgExtension.REPORT_ENTRY_KEY);
        assertTrue(
                constructor
                        .stderr()
                        .contains("the constructor of 'PromotedAbortPerClassConstructorFixture' failed with"
                                + " class-scoped seed " + constructorSeed + "."),
                constructor.stderr());

        for (Class<?> fixture : List.of(
                PromotedAbortTestFactoryBeforeEachFixture.class,
                PromotedAbortTestFactoryAfterEachFixture.class,
                PromotedAbortTestFactoryMethodFixture.class)) {
            VALUES.clear();
            EngineTestSupport.Captured run = runClassFailure(fixture);

            String seed = singleEntry(run.results(), RdgExtension.REPORT_ENTRY_KEY);
            assertTrue(run.stderr().contains("random-data-generator: test 'generated"), run.stderr());
            assertTrue(run.stderr().contains("' failed with seed " + seed + "."), run.stderr());
            assertTestReplayRepeatsTheValues(fixture, run.stderr());
        }
    }

    @Test
    void anAbortThatStaysAnAbortReportsNothing() {
        EngineTestSupport.Captured run =
                EngineTestSupport.runCapturingStderr(AbortedTestFactoryBeforeEachFixture.class);

        run.results()
                .containerEvents()
                .assertStatistics(stats -> stats.aborted(1).failed(0));
        assertNothingReported(run);
    }

    @Test
    void aClassThatFailsForAnotherReasonAfterAnAbortIsReportedWithoutNamingTheMethod() {
        EngineTestSupport.Captured run = runClassFailure(AbortedBeforeAllThenFailingCallbackFixture.class);

        String seed = singleEntry(run.results(), RdgExtension.REPORT_ENTRY_KEY);
        assertTrue(
                run.stderr()
                        .contains("random-data-generator: 'AbortedBeforeAllThenFailingCallbackFixture' failed with"
                                + " class-scoped seed " + seed + "."),
                run.stderr());
        assertFalse(run.stderr().contains("method"), run.stderr());
    }

    @Test
    void aLifecycleFailureThatAnotherHandlerRethrowsIsReportedOnce() {
        EngineTestSupport.Captured first = runClassFailure(RethrownBeforeAllFixture.class);

        String seed = singleEntry(first.results(), RdgExtension.REPORT_ENTRY_KEY);
        assertTrue(
                first.stderr()
                        .contains("random-data-generator: a @BeforeAll method of 'RethrownBeforeAllFixture' failed with"
                                + " class-scoped seed " + seed + "."),
                first.stderr());
        assertClassReplayRepeatsTheValues(RethrownBeforeAllFixture.class, first.stderr());
    }

    @Test
    void aClassWithTwoLifecycleExceptionsReportsTheOneItFailedWith() {
        // The first fixture fails with the exception of its @BeforeAll method, and JUnit adds the one of its
        // @AfterAll method as suppressed. In the second a handler consumes the first, so the class fails with
        // the second.
        EngineTestSupport.Captured both = runClassFailure(BeforeAllAndAfterAllFailingFixture.class);
        singleEntry(both.results(), RdgExtension.REPORT_ENTRY_KEY);
        assertTrue(
                both.stderr().contains("a @BeforeAll method of 'BeforeAllAndAfterAllFailingFixture' failed with"),
                both.stderr());
        assertFalse(both.stderr().contains("an @AfterAll method"), both.stderr());

        EngineTestSupport.Captured second = runClassFailure(ConsumedBeforeAllThenAfterAllFailingFixture.class);
        singleEntry(second.results(), RdgExtension.REPORT_ENTRY_KEY);
        assertTrue(
                second.stderr()
                        .contains("an @AfterAll method of 'ConsumedBeforeAllThenAfterAllFailingFixture' failed with"),
                second.stderr());
        assertFalse(second.stderr().contains("a @BeforeAll method"), second.stderr());
    }

    @Test
    void aClassFailureThatNoObservedMethodExplainsIsReportedForTheClassWithoutNamingAMethod() {
        // In the first fixture a handler recovers from the @BeforeAll method and another extension's callback
        // then fails the class; in the second a handler throws an exception of its own for the method's. The
        // class failed and took generated data, and nothing ties its failure to the method that threw.
        for (Class<?> fixture :
                List.of(RecoveredBeforeAllThenFailingCallbackFixture.class, ReplacedBeforeAllFixture.class)) {
            EngineTestSupport.Captured first = runClassFailure(fixture);

            String name = fixture.getSimpleName();
            String seed = singleEntry(first.results(), RdgExtension.REPORT_ENTRY_KEY);
            assertTrue(
                    first.stderr()
                            .contains("random-data-generator: '" + name + "' failed with class-scoped seed " + seed
                                    + ". Annotate '" + name + "' with @RdgSeed(" + seed + "L) to reproduce this run."),
                    first.stderr());
            assertFalse(first.stderr().contains("method"), first.stderr());
            assertClassReplayRepeatsTheValues(fixture, first.stderr());
        }
    }

    @Test
    void aClassFailureThatHoldsAnObservedExceptionAnywhereIsReportedForItsMethod() {
        EngineTestSupport.Captured run = runClassFailure(SuppressedBeforeAllFixture.class);

        singleEntry(run.results(), RdgExtension.REPORT_ENTRY_KEY);
        assertTrue(
                run.stderr().contains("a @BeforeAll method of 'SuppressedBeforeAllFixture' failed with"), run.stderr());
    }

    @Test
    void aFailureIsReportedOnceWhetherOrNotJUnitClosesAutoCloseableStoreValues() {
        for (String enabled : List.of("true", "false")) {
            Map<String, String> setting = Map.of("junit.jupiter.extensions.store.close.autocloseable.enabled", enabled);

            EngineTestSupport.Captured classLevel = runClassFailure(BeforeAllFailingFixture.class, setting);
            singleEntry(classLevel.results(), RdgExtension.REPORT_ENTRY_KEY);
            assertTrue(
                    classLevel.stderr().contains("a @BeforeAll method of 'BeforeAllFailingFixture' failed with"),
                    "with the setting " + enabled + ": " + classLevel.stderr());

            EngineTestSupport.Captured factory = runClassFailure(TestFactoryMethodFailingFixture.class, setting);
            singleEntry(factory.results(), RdgExtension.REPORT_ENTRY_KEY);
            assertTrue(
                    factory.stderr().contains("test 'generated(RandomDataGenerator)' failed with seed "),
                    "with the setting " + enabled + ": " + factory.stderr());

            VALUES.clear();
            assertNothingReported(EngineTestSupport.runCapturingStderr(ConsumedAfterBeforeAllFixture.class, setting));
        }
    }

    @Test
    void anInvocationThatFailsInItsConstructorAfterItsFactoryRanReportsNothing() {
        EngineTestSupport.Captured run =
                EngineTestSupport.runCapturingStderr(FactoryThenConstructorFailingFixture.class);

        run.results().testEvents().assertStatistics(stats -> stats.failed(1));
        assertNothingReported(run);
    }

    @Test
    void aFailingTestFactoryMethodReportsItsSeedAndItsCommandReplaysIt() {
        EngineTestSupport.Captured first = runClassFailure(TestFactoryMethodFailingFixture.class);

        String seed = singleEntry(first.results(), RdgExtension.REPORT_ENTRY_KEY);
        assertTrue(
                first.stderr()
                        .contains("random-data-generator: test 'generated(RandomDataGenerator)' failed with seed "
                                + seed + ". Annotate it with @RdgSeed(" + seed + "L) to reproduce this run."),
                first.stderr());
        assertTestReplayRepeatsTheValues(TestFactoryMethodFailingFixture.class, first.stderr());
    }

    @Test
    void aFailingLifecycleMethodOfATestFactoryMethodReportsItsSeed() {
        for (Class<?> fixture : List.of(
                TestFactoryBeforeEachFailingFixture.class,
                TestFactoryAfterEachFailingFixture.class,
                TestFactoryConstructorFailingFixture.class)) {
            EngineTestSupport.Captured first = runClassFailure(fixture);

            String seed = singleEntry(first.results(), RdgExtension.REPORT_ENTRY_KEY);
            assertTrue(
                    first.stderr().contains("random-data-generator: test 'generated()' failed with seed " + seed + "."),
                    first.stderr());
            assertTestReplayRepeatsTheValues(fixture, first.stderr());
        }
    }

    @Test
    void aFailingDynamicTestReportsTheSeedOfItsFactoryMethodAndItsCommandReplaysIt() {
        VALUES.clear();
        EngineTestSupport.Captured first = EngineTestSupport.runCapturingStderr(DynamicFailingFixture.class);

        first.results()
                .testEvents()
                .assertStatistics(stats -> stats.succeeded(1).failed(1));
        String seed = singleEntry(first.results(), RdgExtension.REPORT_ENTRY_KEY);
        assertTrue(singleEntry(first.results(), RdgExtension.RECIPE_REPORT_ENTRY_KEY)
                .contains("seed=" + seed));
        assertTrue(
                first.stderr()
                        .contains("random-data-generator: dynamic test 'generated(RandomDataGenerator) [2]' threw an"
                                + " exception with seed " + seed + ". Annotate its @TestFactory method with @RdgSeed("
                                + seed
                                + "L) to reproduce this run."),
                first.stderr());
        assertFalse(first.stderr().contains("rejects "), "the display name may hold generated data");
        assertFalse(first.stderr().contains("class-scoped configuration"), first.stderr());
        assertTestReplayRepeatsTheValues(DynamicFailingFixture.class, first.stderr());
    }

    @Test
    void aFailingDynamicTestIsNamedByItsDisplayNameWhenNamesAreNotRedacted() {
        EngineTestSupport.Captured run = EngineTestSupport.runCapturingStderr(
                DynamicFailingFixture.class, Map.of("rdg.junit.redact-invocation-names", "false"));

        String seed = singleEntry(run.results(), RdgExtension.REPORT_ENTRY_KEY);
        assertTrue(
                Pattern.compile("random-data-generator: dynamic test 'rejects -?[0-9]+' threw an exception with seed "
                                + seed + "\\.")
                        .matcher(run.stderr())
                        .find(),
                run.stderr());
    }

    @Test
    void aFailingDynamicTestInsideAContainerIsNamedByItsPath() {
        EngineTestSupport.Captured run = EngineTestSupport.runCapturingStderr(NestedDynamicFailingFixture.class);

        run.results().testEvents().assertStatistics(stats -> stats.succeeded(2).failed(1));
        assertEquals("42", singleEntry(run.results(), RdgExtension.REPORT_ENTRY_KEY));
        assertTrue(
                run.stderr()
                        .contains("random-data-generator: dynamic test 'generated(RandomDataGenerator) [2.2]' threw an"
                                + " exception with pinned seed 42." + System.lineSeparator()),
                run.stderr());
    }

    @Test
    void aDynamicTestWhoseExceptionAnotherInterceptorConsumesIsNotCalledFailed() {
        // JUnit shows an extension that a dynamic test threw, and never how it ended. The interceptor of
        // another extension around this one consumes the exception here, so the test passes.
        EngineTestSupport.Captured run = EngineTestSupport.runCapturingStderr(ConsumedDynamicFixture.class);

        run.results().testEvents().assertStatistics(stats -> stats.succeeded(1).failed(0));
        assertEquals("42", singleEntry(run.results(), RdgExtension.REPORT_ENTRY_KEY));
        assertTrue(
                run.stderr()
                        .contains("random-data-generator: dynamic test 'generated(RandomDataGenerator) [1]' threw an"
                                + " exception with pinned seed 42." + System.lineSeparator()),
                run.stderr());
        assertFalse(run.stderr().contains("failed"), run.stderr());
    }

    @Test
    void anAbortedDynamicTestReportsNothing() {
        EngineTestSupport.Captured run = EngineTestSupport.runCapturingStderr(AbortedDynamicFixture.class);

        run.results().testEvents().assertStatistics(stats -> stats.aborted(1).failed(0));
        assertNothingReported(run);
    }

    private static EngineTestSupport.Captured runClassFailure(Class<?> fixture) {
        return runClassFailure(fixture, Map.of());
    }

    private static EngineTestSupport.Captured runClassFailure(
            Class<?> fixture, Map<String, String> configurationParameters) {
        VALUES.clear();
        EngineTestSupport.Captured run = EngineTestSupport.runCapturingStderr(fixture, configurationParameters);
        run.results().containerEvents().assertStatistics(stats -> stats.failed(1));
        run.results().testEvents().assertStatistics(stats -> stats.failed(0));
        return run;
    }

    /** Feeds the class recipes of the printed commands back and expects the fixture to draw what it drew. */
    private static void assertClassReplayRepeatsTheValues(Class<?> fixture, String stderr) {
        Matcher gradle = GRADLE_CLASS_REPLAY.matcher(stderr);
        Matcher maven = MAVEN_CLASS_REPLAY.matcher(stderr);
        assertTrue(gradle.find(), "stderr should print a Gradle command with the class recipe only, was: " + stderr);
        assertTrue(maven.find(), "stderr should print a Maven command with the class recipe only, was: " + stderr);
        assertEquals(
                fixture.getCanonicalName(),
                gradle.group(1).substring(0, gradle.group(1).indexOf('=')));
        assertEquals(fixture.getName(), gradle.group(2));
        assertEquals(fixture.getName(), maven.group(1));
        assertEquals(gradle.group(1), maven.group(2), "both commands must carry the same class recipe");
        List<Integer> failing = List.copyOf(VALUES);
        assertFalse(failing.isEmpty(), "the fixture draws before it fails");

        VALUES.clear();
        EngineTestSupport.run(fixture, Map.of("rdg.junit.class-recipe", gradle.group(1)));

        assertEquals(failing, List.copyOf(VALUES));
    }

    /** Feeds the test recipe of the printed command back and expects the fixture to draw what it drew. */
    private static void assertTestReplayRepeatsTheValues(Class<?> fixture, String stderr) {
        Matcher gradle = GRADLE_REPLAY.matcher(stderr);
        assertTrue(gradle.find(), stderr);
        assertEquals(fixture.getName(), gradle.group(2));
        List<Integer> failing = List.copyOf(VALUES);
        assertFalse(failing.isEmpty(), "the fixture draws before it fails");

        VALUES.clear();
        EngineTestSupport.run(fixture, Map.of("rdg.junit.recipe", gradle.group(1)));

        assertEquals(failing, List.copyOf(VALUES));
    }

    private static String singleEntry(EngineExecutionResults results, String key) {
        return EngineTestSupport.singleReportEntry(results, key);
    }

    private static void assertNothingReported(EngineTestSupport.Captured run) {
        assertEquals(
                List.of(),
                run.results().allEvents().reportingEntryPublished().stream()
                        .map(event -> event.getRequiredPayload(ReportEntry.class))
                        .toList());
        assertEquals("", run.stderr());
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class BeforeAllFailingFixture {

        @BeforeAll
        static void setUp(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            throw new IllegalStateException("intentional fixture failure");
        }

        @Test
        void never() {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @RdgSeed(42L)
    static class PinnedBeforeAllFailingFixture {

        @BeforeAll
        static void setUp(RandomDataGenerator fake) {
            throw new IllegalStateException("intentional fixture failure");
        }

        @Test
        void never() {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class PlainBeforeAllFailingFixture {

        @BeforeAll
        static void setUp() {
            throw new IllegalStateException("intentional fixture failure");
        }

        @Test
        void never() {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class AbortedBeforeAllFixture {

        @BeforeAll
        static void setUp(RandomDataGenerator fake) {
            Assumptions.abort("intentional fixture abort");
        }

        @Test
        void never() {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class AfterAllFailingFixture {

        @Test
        void passes() {}

        @AfterAll
        static void tearDown(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            throw new IllegalStateException("intentional fixture failure");
        }
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    static class PerClassConstructorFailingFixture {

        PerClassConstructorFailingFixture(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            throw new IllegalStateException("intentional fixture failure");
        }

        @Test
        void never() {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    @ParameterizedClass
    @MethodSource("values")
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    static class ParameterizedClassConstructorFailingFixture {

        @Parameter
        int value;

        static Stream<Integer> values() {
            return Stream.of(1);
        }

        ParameterizedClassConstructorFailingFixture(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            throw new IllegalStateException("intentional fixture failure");
        }

        @Test
        void never() {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class NestedBeforeAllFailingFixture {

        @BeforeAll
        static void setUp(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
        }

        @Nested
        class Inner {

            @BeforeAll
            static void setUpInner(RandomDataGenerator fake) {
                VALUES.add(draw(fake));
                throw new IllegalStateException("intentional fixture failure");
            }

            @Test
            void never() {}
        }
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class PerMethodConstructorFailingFixture {

        PerMethodConstructorFailingFixture(RandomDataGenerator fake) {
            throw new IllegalStateException("intentional fixture failure");
        }

        @Test
        void never() {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class BeforeEachFailingFixture {

        @BeforeEach
        void setUp(RandomDataGenerator fake) {
            throw new IllegalStateException("intentional fixture failure");
        }

        @Test
        void never() {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class FactoryFailingFixture {

        static Stream<Integer> values(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            throw new IllegalStateException("intentional fixture failure");
        }

        @ParameterizedTest
        @MethodSource("values")
        void never(int value) {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @RdgSeed(42L)
    static class PinnedFactoryFailingFixture {

        static Stream<Integer> values(RandomDataGenerator fake) {
            throw new IllegalStateException("intentional fixture failure");
        }

        @ParameterizedTest
        @MethodSource("values")
        void never(int value) {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class EmptyFactoryFixture {

        static Stream<Integer> values(RandomDataGenerator fake) {
            return Stream.empty();
        }

        @ParameterizedTest
        @MethodSource("values")
        void never(int value) {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class AbortedFactoryFixture {

        static Stream<Integer> values(RandomDataGenerator fake) {
            return Assumptions.abort("intentional fixture abort");
        }

        @ParameterizedTest
        @MethodSource("values")
        void never(int value) {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class AllowedEmptyFactoryFixture {

        static Stream<Integer> values(RandomDataGenerator fake) {
            return Stream.empty();
        }

        @ParameterizedTest(allowZeroInvocations = true)
        @MethodSource("values")
        void never(int value) {}
    }

    /** Consumes every exception of a lifecycle method, as a handler that recovers from one does. */
    static class Consuming implements LifecycleMethodExecutionExceptionHandler {

        @Override
        public void handleBeforeAllMethodExecutionException(ExtensionContext context, Throwable throwable) {}

        @Override
        public void handleAfterAllMethodExecutionException(ExtensionContext context, Throwable throwable) {}

        @Override
        public void handleBeforeEachMethodExecutionException(ExtensionContext context, Throwable throwable) {}
    }

    /** Turns the exception of a {@code @BeforeAll} method into an abort. */
    static class Aborting implements LifecycleMethodExecutionExceptionHandler {

        @Override
        public void handleBeforeAllMethodExecutionException(ExtensionContext context, Throwable throwable) {
            Assumptions.abort("intentional fixture abort");
        }
    }

    /** Throws another exception for the one of a {@code @BeforeAll} method. */
    static class Rethrowing implements LifecycleMethodExecutionExceptionHandler {

        @Override
        public void handleBeforeAllMethodExecutionException(ExtensionContext context, Throwable throwable) {
            throw new IllegalStateException("translated", throwable);
        }
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith({Consuming.class, RdgExtension.class})
    static class ConsumedAfterBeforeAllFixture {

        @BeforeAll
        static void setUp(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            throw new IllegalStateException("intentional fixture failure");
        }

        @Test
        void passes() {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith({RdgExtension.class, Consuming.class})
    static class ConsumedBeforeBeforeAllFixture {

        @BeforeAll
        static void setUp(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            throw new IllegalStateException("intentional fixture failure");
        }

        @Test
        void passes() {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith({Consuming.class, RdgExtension.class})
    static class ConsumedAfterAllFixture {

        @Test
        void passes() {}

        @AfterAll
        static void tearDown(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            throw new IllegalStateException("intentional fixture failure");
        }
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith({Consuming.class, RdgExtension.class})
    static class ConsumedTestFactoryBeforeEachFixture {

        @BeforeEach
        void setUp(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            throw new IllegalStateException("intentional fixture failure");
        }

        @TestFactory
        Stream<DynamicNode> generated() {
            return Stream.of(dynamicTest("passes", () -> {}));
        }
    }

    /** Consumes the exception of a {@code @BeforeAll} method and no other. */
    static class ConsumingBeforeAll implements LifecycleMethodExecutionExceptionHandler {

        @Override
        public void handleBeforeAllMethodExecutionException(ExtensionContext context, Throwable throwable) {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class BeforeAllAndAfterAllFailingFixture {

        @BeforeAll
        static void setUp(RandomDataGenerator fake) {
            throw new IllegalStateException("intentional fixture failure");
        }

        @Test
        void never() {}

        @AfterAll
        static void tearDown() {
            throw new IllegalStateException("second intentional fixture failure");
        }
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith({ConsumingBeforeAll.class, RdgExtension.class})
    static class ConsumedBeforeAllThenAfterAllFailingFixture {

        @BeforeAll
        static void setUp(RandomDataGenerator fake) {
            throw new IllegalStateException("intentional fixture failure");
        }

        @Test
        void passes() {}

        @AfterAll
        static void tearDown() {
            throw new IllegalStateException("second intentional fixture failure");
        }
    }

    /** Fails the class after its tests, as the cleanup of another extension can. */
    static class FailingAfterAll implements AfterAllCallback {

        @Override
        public void afterAll(ExtensionContext context) {
            throw new IllegalStateException("unrelated cleanup failure");
        }
    }

    /** Throws an exception of its own, which does not hold the one of the {@code @BeforeAll} method. */
    static class Replacing implements LifecycleMethodExecutionExceptionHandler {

        @Override
        public void handleBeforeAllMethodExecutionException(ExtensionContext context, Throwable throwable) {
            throw new IllegalStateException("replaced");
        }
    }

    /** Throws an exception that holds the one of the {@code @BeforeAll} method under a suppressed exception. */
    static class Suppressing implements LifecycleMethodExecutionExceptionHandler {

        @Override
        public void handleBeforeAllMethodExecutionException(ExtensionContext context, Throwable throwable) {
            IllegalStateException translated = new IllegalStateException("translated");
            // A cause that leads back to its exception must not keep the search for the method going.
            IllegalStateException circular = new IllegalStateException("circular");
            circular.initCause(new IllegalStateException("back", circular));
            translated.addSuppressed(circular);
            translated.addSuppressed(
                    new IllegalStateException("wrapped", new IllegalStateException("wrapped again", throwable)));
            throw translated;
        }
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith({ConsumingBeforeAll.class, FailingAfterAll.class, RdgExtension.class})
    static class RecoveredBeforeAllThenFailingCallbackFixture {

        @BeforeAll
        static void setUp(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            throw new IllegalStateException("intentional fixture failure");
        }

        @Test
        void passes() {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith({Replacing.class, RdgExtension.class})
    static class ReplacedBeforeAllFixture {

        @BeforeAll
        static void setUp(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            throw new IllegalStateException("intentional fixture failure");
        }

        @Test
        void never() {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith({Suppressing.class, RdgExtension.class})
    static class SuppressedBeforeAllFixture {

        @BeforeAll
        static void setUp(RandomDataGenerator fake) {
            throw new IllegalStateException("intentional fixture failure");
        }

        @Test
        void never() {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith({Aborting.class, RdgExtension.class})
    static class AbortedByHandlerFixture {

        @BeforeAll
        static void setUp(RandomDataGenerator fake) {
            throw new IllegalStateException("intentional fixture failure");
        }

        @Test
        void never() {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith({Rethrowing.class, RdgExtension.class})
    static class RethrownBeforeAllFixture {

        @BeforeAll
        static void setUp(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            throw new IllegalStateException("intentional fixture failure");
        }

        @Test
        void never() {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class PassingFactoryFixture {

        static Stream<Integer> values(RandomDataGenerator fake) {
            return Stream.of(draw(fake));
        }

        @ParameterizedTest
        @MethodSource("values")
        void passes(int value) {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    static class FactoryThenConstructorFailingFixture {

        FactoryThenConstructorFailingFixture() {
            throw new IllegalStateException("intentional fixture failure");
        }

        static Stream<Integer> values(RandomDataGenerator fake) {
            return Stream.of(draw(fake));
        }

        @ExtendWith(RdgExtension.class)
        @ParameterizedTest
        @MethodSource("values")
        void never(int value) {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class TestFactoryMethodFailingFixture {

        @TestFactory
        Stream<DynamicNode> generated(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            throw new IllegalStateException("intentional fixture failure");
        }
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class TestFactoryBeforeEachFailingFixture {

        @BeforeEach
        void setUp(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            throw new IllegalStateException("intentional fixture failure");
        }

        @TestFactory
        Stream<DynamicNode> generated() {
            return Stream.of(dynamicTest("never", () -> {}));
        }
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class TestFactoryAfterEachFailingFixture {

        @TestFactory
        Stream<DynamicNode> generated() {
            return Stream.empty();
        }

        @AfterEach
        void tearDown(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            throw new IllegalStateException("intentional fixture failure");
        }
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class TestFactoryConstructorFailingFixture {

        TestFactoryConstructorFailingFixture(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            throw new IllegalStateException("intentional fixture failure");
        }

        @TestFactory
        Stream<DynamicNode> generated() {
            return Stream.empty();
        }
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class DynamicFailingFixture {

        @TestFactory
        Stream<DynamicNode> generated(RandomDataGenerator fake) {
            int value = draw(fake);
            VALUES.add(value);
            return Stream.of(
                    dynamicTest("accepts", () -> {}),
                    dynamicTest("rejects " + value, () -> fail("intentional fixture failure")));
        }
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    static class NestedDynamicFailingFixture {

        @RdgSeed(42L)
        @TestFactory
        Stream<DynamicNode> generated(RandomDataGenerator fake) {
            return Stream.of(
                    dynamicTest("accepts", () -> {}),
                    dynamicContainer(
                            "group",
                            Stream.of(
                                    dynamicTest("accepts", () -> {}),
                                    dynamicTest("rejects", () -> fail("intentional fixture failure")))));
        }
    }

    /** Consumes the exception of a dynamic test, as an extension that retries or expects a failure does. */
    static class ConsumingDynamic implements InvocationInterceptor {

        @Override
        public void interceptDynamicTest(
                Invocation<Void> invocation,
                DynamicTestInvocationContext invocationContext,
                ExtensionContext extensionContext) {
            try {
                invocation.proceed();
            } catch (Throwable expected) {
                // The fixture's dynamic test always throws.
            }
        }
    }

    /** The interceptor that is registered first is the outer one, so it sees the exception after the extension. */
    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith({ConsumingDynamic.class, RdgExtension.class})
    static class ConsumedDynamicFixture {

        @RdgSeed(42L)
        @TestFactory
        Stream<DynamicNode> generated(RandomDataGenerator fake) {
            return Stream.of(dynamicTest("rejects", () -> fail("intentional fixture failure")));
        }
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class AbortedDynamicFixture {

        @TestFactory
        Stream<DynamicNode> generated(RandomDataGenerator fake) {
            return Stream.of(dynamicTest("aborts", () -> Assumptions.abort("intentional fixture abort")));
        }
    }

    /** Turns an abort of a lifecycle method into a failure, as a handler that requires its setup does. */
    static class Promoting implements LifecycleMethodExecutionExceptionHandler {

        @Override
        public void handleBeforeAllMethodExecutionException(ExtensionContext context, Throwable throwable) {
            throw new AssertionError("required setup unavailable", throwable);
        }

        @Override
        public void handleAfterAllMethodExecutionException(ExtensionContext context, Throwable throwable) {
            throw new AssertionError("required setup unavailable", throwable);
        }

        @Override
        public void handleBeforeEachMethodExecutionException(ExtensionContext context, Throwable throwable) {
            throw new AssertionError("required setup unavailable", throwable);
        }

        @Override
        public void handleAfterEachMethodExecutionException(ExtensionContext context, Throwable throwable) {
            throw new AssertionError("required setup unavailable", throwable);
        }
    }

    /** Turns an abort of a constructor or of a {@code @TestFactory} method into a failure. */
    static class PromotingInterceptor implements InvocationInterceptor {

        @Override
        public <T> T interceptTestClassConstructor(
                Invocation<T> invocation,
                ReflectiveInvocationContext<Constructor<T>> invocationContext,
                ExtensionContext extensionContext) {
            try {
                return invocation.proceed();
            } catch (Throwable thrown) {
                throw new AssertionError("required setup unavailable", thrown);
            }
        }

        @Override
        public <T> T interceptTestFactoryMethod(
                Invocation<T> invocation,
                ReflectiveInvocationContext<Method> invocationContext,
                ExtensionContext extensionContext) {
            try {
                return invocation.proceed();
            } catch (Throwable thrown) {
                throw new AssertionError("required setup unavailable", thrown);
            }
        }
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith({Promoting.class, RdgExtension.class})
    static class PromotedAbortBeforeAllFixture {

        @BeforeAll
        static void setUp(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            Assumptions.abort("setup unavailable");
        }

        @Test
        void never() {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith({Promoting.class, RdgExtension.class})
    static class PromotedAbortAfterAllFixture {

        @Test
        void passes() {}

        @AfterAll
        static void tearDown(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            Assumptions.abort("teardown unavailable");
        }
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith({PromotingInterceptor.class, RdgExtension.class})
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    static class PromotedAbortPerClassConstructorFixture {

        PromotedAbortPerClassConstructorFixture(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            Assumptions.abort("setup unavailable");
        }

        @Test
        void never() {}
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith({Promoting.class, RdgExtension.class})
    static class PromotedAbortTestFactoryBeforeEachFixture {

        @BeforeEach
        void setUp(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            Assumptions.abort("setup unavailable");
        }

        @TestFactory
        Stream<DynamicNode> generated() {
            return Stream.of(dynamicTest("never", () -> {}));
        }
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith({Promoting.class, RdgExtension.class})
    static class PromotedAbortTestFactoryAfterEachFixture {

        @TestFactory
        Stream<DynamicNode> generated() {
            return Stream.of(dynamicTest("passes", () -> {}));
        }

        @AfterEach
        void tearDown(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            Assumptions.abort("teardown unavailable");
        }
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith({PromotingInterceptor.class, RdgExtension.class})
    static class PromotedAbortTestFactoryMethodFixture {

        @TestFactory
        Stream<DynamicNode> generated(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            return Assumptions.abort("factory unavailable");
        }
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith(RdgExtension.class)
    static class AbortedTestFactoryBeforeEachFixture {

        @BeforeEach
        void setUp(RandomDataGenerator fake) {
            Assumptions.abort("setup unavailable");
        }

        @TestFactory
        Stream<DynamicNode> generated() {
            return Stream.of(dynamicTest("never", () -> {}));
        }
    }

    @Disabled("fixture for RdgExtensionContainerFailureEngineTest")
    @ExtendWith({FailingAfterAll.class, RdgExtension.class})
    static class AbortedBeforeAllThenFailingCallbackFixture {

        @BeforeAll
        static void setUp(RandomDataGenerator fake) {
            Assumptions.abort("setup unavailable");
        }

        @Test
        void never() {}
    }
}
