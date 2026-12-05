/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.junit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.frikit.rdg.generator.GeneratorConfig;
import io.github.frikit.rdg.generator.RandomDataGenerator;
import jakarta.inject.Inject;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.aggregator.AggregateWith;
import org.junit.jupiter.params.aggregator.ArgumentsAccessor;
import org.junit.jupiter.params.aggregator.ArgumentsAggregator;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.platform.testkit.engine.EngineExecutionResults;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.support.TestConstructorUtils;

/**
 * Verifies that the extension resolves only the parameters that are its own: a parameter of one of its three
 * types that Spring injects, because it or its constructor carries one of Spring's injection annotations, is
 * left to Spring, one that takes an argument of a parameterized test or class is left to JUnit, and the plain
 * parameters beside them still come from the extension. JUnit fails a parameter
 * that two resolvers claim, so every fixture below fails before its body runs when the extension claims too
 * much. This module has no Spring dependency, so its test sources hold stand-ins of Spring's names: the
 * annotations, a {@link SpringExtension} that claims what Spring's claims, and the {@link TestConstructorUtils}
 * that the extension asks about a constructor. The fixtures named {@code WithoutSpringTest} run the extension
 * as it is on a class path without Spring Test. The starter's tests run it beside Spring's own extension.
 */
class RdgExtensionParameterOwnershipEngineTest {

    @Test
    void aParameterWithASpringInjectionAnnotationIsLeftToSpring() {
        assertAllPass(AnnotatedParametersFixture.class, 1);
    }

    @Test
    void theParametersOfAConstructorThatSpringAutowiresAreLeftToSpring() {
        assertAllPass(AutowiredConstructorFixture.class, 1);
        assertAllPass(InjectConstructorFixture.class, 1);
    }

    @Test
    void theParametersOfAConstructorOfAClassThatAutowiresAllAreLeftToSpring() {
        assertAllPass(AutowireAllFixture.class, 2);
    }

    @Test
    void aConstructorThatSpringDoesNotAutowireKeepsTheParametersOfTheExtension() {
        assertAllPass(AutowireAnnotatedFixture.class, 1);
        assertAllPass(AutowiringOuter.StaticInsideFixture.class, 1);
    }

    @Test
    void springsExtensionIsFoundOnAComposedAnnotationAndAsASubclass() {
        assertAllPass(ComposedSpringTestFixture.class, 1);
    }

    @Test
    void aConstructorThatAsksForInjectionIsLeftToSpringWhereverSpringsExtensionIsRegistered() {
        assertAllPass(RegisteredSpringFixture.class, 1);
    }

    @Test
    void springsDefaultAutowireModeLeavesAConstructorToSpringOnlyInATestThatDeclaresSpringsExtension() {
        Map<String, String> autowireAll = Map.of(TestConstructorUtils.AUTOWIRE_MODE_PROPERTY, "all");

        assertAllPass(DefaultModeSpringFixture.class, 1, autowireAll);
        assertAllPass(DefaultModePlainFixture.class, 1, autowireAll);
    }

    @Test
    void withoutSpringTestTheAnnotationsAreReadByName() {
        assertAllPass(AutowiredConstructorWithoutSpringTestFixture.class, 1);
        assertAllPass(AutowireAllWithoutSpringTestFixture.class, 2);
        assertAllPass(AutowireAnnotatedWithoutSpringTestFixture.class, 1);
        assertAllPass(AutowiringOuter.StaticInsideWithoutSpringTestFixture.class, 1);
    }

    @Test
    void anArgumentOfAParameterizedTestIsLeftToJUnit() {
        assertAllPass(ParameterizedTestFixture.class, 4);
    }

    @Test
    void anArgumentOfAParameterizedClassIsLeftToJUnit() {
        assertAllPass(ParameterizedClassFixture.class, 3);
        assertAllPass(ParameterizedFieldsFixture.class, 1);
    }

    private static void assertAllPass(Class<?> fixture, int tests) {
        assertAllPass(fixture, tests, Map.of());
    }

    private static void assertAllPass(Class<?> fixture, int tests, Map<String, String> configurationParameters) {
        EngineExecutionResults results = EngineTestSupport.run(fixture, configurationParameters);

        results.containerEvents().assertStatistics(stats -> stats.failed(0));
        results.testEvents().assertStatistics(stats -> stats.succeeded(tests).failed(0));
    }

    /** A qualifier composed from Spring's, as applications write them. */
    @Target(ElementType.PARAMETER)
    @Retention(RetentionPolicy.RUNTIME)
    @Qualifier("replay") @interface ReplayConfig {}

    /** An extension of an application that builds on Spring's. */
    static class ApplicationSpringExtension extends SpringExtension {}

    /** A test annotation composed from Spring's extension, as {@code @SpringBootTest} is. */
    @Target(ElementType.TYPE)
    @Retention(RetentionPolicy.RUNTIME)
    @ExtendWith(ApplicationSpringExtension.class)
    @interface ApplicationTest {}

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ApplicationTest
    @ExtendWith(RdgExtension.class)
    @TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
    static class ComposedSpringTestFixture {

        private final GeneratorConfig bean;

        ComposedSpringTestFixture(GeneratorConfig bean) {
            this.bean = bean;
        }

        @Test
        @RdgSeed(7L)
        void theConstructorGetsTheBeanAndTheTestItsOwnConfiguration(GeneratorConfig config) {
            assertSame(SpringExtension.BEAN, bean);
            assertEquals(7L, config.getSeed().orElseThrow());
        }
    }

    /** Spring's extension registered where the extension does not look for it. */
    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    static class RegisteredSpringFixture {

        @RegisterExtension
        static final SpringExtension SPRING = new SpringExtension();

        private final GeneratorConfig bean;

        @Autowired
        RegisteredSpringFixture(GeneratorConfig bean) {
            this.bean = bean;
        }

        @Test
        @RdgSeed(7L)
        void theConstructorGetsTheBeanAndTheTestItsOwnConfiguration(GeneratorConfig config) {
            assertSame(SpringExtension.BEAN, bean);
            assertEquals(7L, config.getSeed().orElseThrow());
        }
    }

    /** Spring gives a static class nothing of the class around it. */
    @TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
    static class AutowiringOuter {

        @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
        @ExtendWith({SpringExtension.class, RdgExtension.class})
        static class StaticInsideFixture {

            private final GeneratorConfig fromConstructor;

            StaticInsideFixture(GeneratorConfig fromConstructor) {
                this.fromConstructor = fromConstructor;
            }

            @Test
            @RdgSeed(7L)
            void theConstructorSharesTheConfigurationOfItsTest(GeneratorConfig config) {
                assertSame(config, fromConstructor);
            }
        }

        @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
        @ExtendWith(SpringExtension.class)
        static class StaticInsideWithoutSpringTestFixture {

            @RegisterExtension
            static final RdgExtension EXTENSION = withoutSpringTest();

            private final GeneratorConfig fromConstructor;

            StaticInsideWithoutSpringTestFixture(GeneratorConfig fromConstructor) {
                this.fromConstructor = fromConstructor;
            }

            @Test
            @RdgSeed(7L)
            void theConstructorSharesTheConfigurationOfItsTest(GeneratorConfig config) {
                assertSame(config, fromConstructor);
            }
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith({SpringExtension.class, RdgExtension.class})
    static class DefaultModeSpringFixture {

        private final GeneratorConfig bean;

        DefaultModeSpringFixture(GeneratorConfig bean) {
            this.bean = bean;
        }

        @Test
        @RdgSeed(7L)
        void theConstructorGetsTheBeanAndTheTestItsOwnConfiguration(GeneratorConfig config) {
            assertSame(SpringExtension.BEAN, bean);
            assertEquals(7L, config.getSeed().orElseThrow());
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    static class DefaultModePlainFixture {

        private final GeneratorConfig fromConstructor;

        DefaultModePlainFixture(GeneratorConfig fromConstructor) {
            this.fromConstructor = fromConstructor;
        }

        @Test
        @RdgSeed(7L)
        void theConstructorSharesTheConfigurationOfItsTest(GeneratorConfig config) {
            assertSame(config, fromConstructor);
        }
    }

    /** The extension as it is on a class path without Spring Test, where it finds none of Spring's classes. */
    private static RdgExtension withoutSpringTest() {
        return new RdgExtension(System::getenv, name -> Optional.empty());
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(SpringExtension.class)
    static class AutowiredConstructorWithoutSpringTestFixture {

        @RegisterExtension
        static final RdgExtension EXTENSION = withoutSpringTest();

        private final GeneratorConfig bean;

        @Autowired
        AutowiredConstructorWithoutSpringTestFixture(GeneratorConfig bean) {
            this.bean = bean;
        }

        @Test
        @RdgSeed(7L)
        void theConstructorGetsTheBeanAndTheTestItsOwnConfiguration(GeneratorConfig config) {
            assertSame(SpringExtension.BEAN, bean);
            assertEquals(7L, config.getSeed().orElseThrow());
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(SpringExtension.class)
    @TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
    static class AutowireAllWithoutSpringTestFixture {

        @RegisterExtension
        static final RdgExtension EXTENSION = withoutSpringTest();

        private final GeneratorConfig bean;

        AutowireAllWithoutSpringTestFixture(GeneratorConfig bean) {
            this.bean = bean;
        }

        @Test
        @RdgSeed(7L)
        void theConstructorGetsTheBeanAndTheTestItsOwnConfiguration(GeneratorConfig config) {
            assertSame(SpringExtension.BEAN, bean);
            assertEquals(7L, config.getSeed().orElseThrow());
        }

        @Nested
        class Inner {

            private final GeneratorConfig innerBean;

            Inner(GeneratorConfig innerBean) {
                this.innerBean = innerBean;
            }

            @Test
            @RdgSeed(7L)
            void aNestedClassFollowsItsEnclosingClass(GeneratorConfig config) {
                assertSame(SpringExtension.BEAN, innerBean);
                assertEquals(7L, config.getSeed().orElseThrow());
            }
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(SpringExtension.class)
    @TestConstructor(autowireMode = TestConstructor.AutowireMode.ANNOTATED)
    static class AutowireAnnotatedWithoutSpringTestFixture {

        @RegisterExtension
        static final RdgExtension EXTENSION = withoutSpringTest();

        private final GeneratorConfig fromConstructor;

        AutowireAnnotatedWithoutSpringTestFixture(GeneratorConfig fromConstructor) {
            this.fromConstructor = fromConstructor;
        }

        @Test
        @RdgSeed(7L)
        void theConstructorSharesTheConfigurationOfItsTest(GeneratorConfig config) {
            assertSame(config, fromConstructor);
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith({SpringExtension.class, RdgExtension.class})
    static class AnnotatedParametersFixture {

        @Test
        @RdgSeed(7L)
        void springAndTheExtensionEachGiveTheirOwn(
                @Autowired GeneratorConfig autowired,
                @Qualifier("replay") GeneratorConfig qualified,
                @Value("#{replayConfig}") GeneratorConfig value,
                @ReplayConfig GeneratorConfig composed,
                GeneratorConfig config,
                RandomDataGenerator fake,
                GeneratorConfig.Builder builder) {
            assertSame(SpringExtension.BEAN, autowired);
            assertSame(SpringExtension.BEAN, qualified);
            assertSame(SpringExtension.BEAN, value);
            assertSame(SpringExtension.BEAN, composed);
            assertEquals(7L, config.getSeed().orElseThrow());
            assertSame(config, fake.getConfig());
            assertEquals(7L, builder.build().getSeed().orElseThrow());
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith({SpringExtension.class, RdgExtension.class})
    static class AutowiredConstructorFixture {

        private final GeneratorConfig bean;

        @Autowired
        AutowiredConstructorFixture(GeneratorConfig bean) {
            this.bean = bean;
        }

        @Test
        @RdgSeed(7L)
        void theConstructorGetsTheBeanAndTheTestItsOwnConfiguration(GeneratorConfig config) {
            assertSame(SpringExtension.BEAN, bean);
            assertEquals(7L, config.getSeed().orElseThrow());
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith({SpringExtension.class, RdgExtension.class})
    static class InjectConstructorFixture {

        private final GeneratorConfig bean;

        @Inject
        InjectConstructorFixture(GeneratorConfig bean) {
            this.bean = bean;
        }

        @Test
        @RdgSeed(7L)
        void theConstructorGetsTheBeanAndTheTestItsOwnConfiguration(GeneratorConfig config) {
            assertSame(SpringExtension.BEAN, bean);
            assertEquals(7L, config.getSeed().orElseThrow());
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith({SpringExtension.class, RdgExtension.class})
    @TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
    static class AutowireAllFixture {

        private final GeneratorConfig bean;

        AutowireAllFixture(GeneratorConfig bean) {
            this.bean = bean;
        }

        @Test
        @RdgSeed(7L)
        void theConstructorGetsTheBeanAndTheTestItsOwnConfiguration(GeneratorConfig config) {
            assertSame(SpringExtension.BEAN, bean);
            assertEquals(7L, config.getSeed().orElseThrow());
        }

        @Nested
        class Inner {

            private final GeneratorConfig innerBean;

            Inner(GeneratorConfig innerBean) {
                this.innerBean = innerBean;
            }

            @Test
            @RdgSeed(7L)
            void aNestedClassFollowsItsEnclosingClass(GeneratorConfig config) {
                assertSame(SpringExtension.BEAN, innerBean);
                assertEquals(7L, config.getSeed().orElseThrow());
            }
        }
    }

    /** The configuration that the factories below give as an argument. */
    static final GeneratorConfig SCENARIO = GeneratorConfig.builder().seed(99L).build();

    static Stream<GeneratorConfig> scenarios() {
        return Stream.of(SCENARIO);
    }

    /** Builds a configuration from the first argument of an invocation, a seed. */
    static class SeedAggregator implements ArgumentsAggregator {

        @Override
        public Object aggregateArguments(ArgumentsAccessor accessor, ParameterContext context) {
            return GeneratorConfig.builder().seed(accessor.getLong(0)).build();
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    static class ParameterizedTestFixture {

        @ParameterizedTest
        @MethodSource("io.github.frikit.rdg.junit.RdgExtensionParameterOwnershipEngineTest#scenarios")
        @RdgSeed(7L)
        void theArgumentComesFromItsSourceAndTheRestFromTheExtension(
                GeneratorConfig scenario, GeneratorConfig config, RandomDataGenerator fake) {
            assertSame(SCENARIO, scenario);
            assertEquals(7L, config.getSeed().orElseThrow());
            assertSame(config, fake.getConfig());
        }

        @ParameterizedTest
        @ValueSource(longs = {5L, 6L})
        @RdgSeed(7L)
        void anAggregatedParameterComesFromItsAggregator(
                @AggregateWith(SeedAggregator.class) GeneratorConfig aggregated, GeneratorConfig config) {
            assertTrue(List.of(5L, 6L).contains(aggregated.getSeed().orElseThrow()));
            assertEquals(7L, config.getSeed().orElseThrow());
        }

        @ParameterizedTest
        @ValueSource(ints = 1)
        @RdgSeed(7L)
        void aParameterAfterTheArgumentsStaysWithTheExtension(int argument, GeneratorConfig config) {
            assertEquals(7L, config.getSeed().orElseThrow());
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    @ParameterizedClass
    @MethodSource("io.github.frikit.rdg.junit.RdgExtensionParameterOwnershipEngineTest#scenarios")
    static class ParameterizedClassFixture {

        private final GeneratorConfig scenario;

        ParameterizedClassFixture(GeneratorConfig scenario) {
            this.scenario = scenario;
        }

        @Test
        @RdgSeed(7L)
        void theConstructorGetsTheArgumentAndTheTestItsOwnConfiguration(GeneratorConfig config) {
            assertSame(SCENARIO, scenario);
            assertEquals(7L, config.getSeed().orElseThrow());
        }

        @ParameterizedTest
        @ValueSource(ints = 1)
        @RdgSeed(7L)
        void aParameterizedTestOfTheClassKeepsBoth(int argument, GeneratorConfig config) {
            assertSame(SCENARIO, scenario);
            assertEquals(7L, config.getSeed().orElseThrow());
        }

        @ParameterizedTest
        @MethodSource("io.github.frikit.rdg.junit.RdgExtensionParameterOwnershipEngineTest#scenarios")
        @RdgSeed(7L)
        void anArgumentOfTheTestAndOneOfTheClassAreBothLeftToJUnit(GeneratorConfig argument, GeneratorConfig config) {
            assertSame(SCENARIO, scenario);
            assertSame(SCENARIO, argument);
            assertEquals(7L, config.getSeed().orElseThrow());
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    @ParameterizedClass
    @MethodSource("io.github.frikit.rdg.junit.RdgExtensionParameterOwnershipEngineTest#scenarios")
    static class ParameterizedFieldsFixture {

        @org.junit.jupiter.params.Parameter
        GeneratorConfig scenario;

        private final GeneratorConfig fromConstructor;

        ParameterizedFieldsFixture(GeneratorConfig fromConstructor) {
            this.fromConstructor = fromConstructor;
        }

        @Test
        @RdgSeed(7L)
        void theFieldGetsTheArgumentAndTheConstructorTheConfigurationOfItsTest(GeneratorConfig config) {
            assertSame(SCENARIO, scenario);
            assertSame(config, fromConstructor);
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith({SpringExtension.class, RdgExtension.class})
    @TestConstructor(autowireMode = TestConstructor.AutowireMode.ANNOTATED)
    static class AutowireAnnotatedFixture {

        private final GeneratorConfig fromConstructor;

        AutowireAnnotatedFixture(GeneratorConfig fromConstructor) {
            this.fromConstructor = fromConstructor;
        }

        @Test
        @RdgSeed(7L)
        void theConstructorSharesTheConfigurationOfItsTest(GeneratorConfig config) {
            assertNotSame(SpringExtension.BEAN, fromConstructor);
            assertSame(config, fromConstructor);
        }
    }
}
