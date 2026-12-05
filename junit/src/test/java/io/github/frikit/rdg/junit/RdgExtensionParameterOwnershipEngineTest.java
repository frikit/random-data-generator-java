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
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.Extension;
import org.junit.jupiter.api.extension.ExtensionContext;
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

/**
 * Verifies that the extension resolves only the parameters that are its own: a parameter of one of its three
 * types that Spring's extension resolves in a test that runs with it is left to Spring, one that takes an
 * argument of a parameterized test or class is left to JUnit, and every other parameter comes from the
 * extension, also one that carries an annotation of Spring's in a test without Spring. JUnit fails a parameter
 * that two resolvers claim and one that none claims, so every fixture below fails before its body runs when the
 * extension claims too much or too little. This module has no Spring dependency, so its test sources hold
 * stand-ins of Spring's names: the annotations and a {@link SpringExtension} that claims what Spring's claims.
 * The starter's tests run the extension beside Spring's own.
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
    void springsExtensionInAStaticFieldTakesPartInTheWholeTest() {
        assertAllPass(RegisteredSpringFixture.class, 1);
    }

    @Test
    void springsExtensionInAnInstanceFieldTakesPartOnceItsInstanceExists() {
        assertAllPass(InstanceFieldSpringFixture.class, 3);
    }

    @Test
    void springsExtensionOnATestMethodTakesPartInThatTestOnly() {
        assertAllPass(MethodLevelSpringFixture.class, 2);
    }

    @Test
    void springsExtensionInsideANestedClassTakesNoPartInTheConstructorAroundIt() {
        assertAllPass(SpringInsideANestedClassFixture.class, 3);
    }

    @Test
    void springsExtensionInAnInstanceFieldTakesPartInStaticMethodsUnderThePerClassLifecycle() {
        assertAllPass(PerClassInstanceFieldFixture.class, 1);
        assertAllPass(PerClassInstanceFieldFactoryFixture.class, 1);
        assertAllPass(PerClassAroundANestedClassFixture.class, 2);
        assertAllPass(PerClassNestedInsideADefaultClassFixture.class, 2);
    }

    @Test
    void aSubclassOfSpringsExtensionIsAskedItself() {
        assertAllPass(DecliningDeclaredFixture.class, 1);
        assertAllPass(DecliningInFieldsFixture.class, 1);
    }

    @Test
    void springsExtensionInAStaticFieldOfAnotherDeclaredTypeTakesPart() {
        assertAllPass(SupertypeFieldFixture.class, 1);
    }

    @Test
    void aDeclaredTypeThatCannotBeCreatedIsAskedThroughSpringsOwnClass() {
        assertAllPass(AbstractDeclaredFieldFixture.class, 1);
        assertAllPass(ConfiguredDeclaredFieldFixture.class, 1);
    }

    @Test
    void springsDefaultAutowireModeLeavesAConstructorToSpringOnlyInATestThatRunsWithSpring() {
        Map<String, String> autowireAll = Map.of(SpringExtension.AUTOWIRE_MODE_PROPERTY, "all");

        assertAllPass(DefaultModeSpringFixture.class, 1, autowireAll);
        assertAllPass(DefaultModePlainFixture.class, 1, autowireAll);
    }

    @Test
    void aTestWithoutSpringKeepsTheParametersThatCarryAnAnnotationOfSprings() {
        assertAllPass(PlainAnnotatedParametersFixture.class, 1);
        assertAllPass(PlainAutowiredConstructorFixture.class, 1);
        assertAllPass(PlainInjectConstructorFixture.class, 1);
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

    /** Spring's extension registered in a static field, which takes part in the whole test. */
    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    @TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
    static class RegisteredSpringFixture {

        @RegisterExtension
        static final SpringExtension SPRING = new SpringExtension();

        private final GeneratorConfig bean;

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

    /** A test without Spring: nobody but the extension resolves a parameter, whatever annotations it carries. */
    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    static class PlainAnnotatedParametersFixture {

        @Test
        @RdgSeed(7L)
        void theExtensionGivesEveryParameter(
                @Autowired GeneratorConfig autowired,
                @Qualifier("replay") GeneratorConfig qualified,
                @Value("#{replayConfig}") GeneratorConfig value,
                @ReplayConfig GeneratorConfig composed,
                GeneratorConfig config) {
            assertSame(config, autowired);
            assertSame(config, qualified);
            assertSame(config, value);
            assertSame(config, composed);
            assertEquals(7L, config.getSeed().orElseThrow());
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    @TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
    static class PlainAutowiredConstructorFixture {

        private final GeneratorConfig fromConstructor;

        @Autowired
        PlainAutowiredConstructorFixture(GeneratorConfig fromConstructor) {
            this.fromConstructor = fromConstructor;
        }

        @Test
        @RdgSeed(7L)
        void theConstructorSharesTheConfigurationOfItsTest(GeneratorConfig config) {
            assertSame(config, fromConstructor);
            assertEquals(7L, config.getSeed().orElseThrow());
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    static class PlainInjectConstructorFixture {

        private final GeneratorConfig fromConstructor;

        @Inject
        PlainInjectConstructorFixture(GeneratorConfig fromConstructor) {
            this.fromConstructor = fromConstructor;
        }

        @Test
        @RdgSeed(7L)
        void theConstructorSharesTheConfigurationOfItsTest(GeneratorConfig config) {
            assertSame(config, fromConstructor);
            assertEquals(7L, config.getSeed().orElseThrow());
        }
    }

    /**
     * Spring's extension in an instance field: JUnit registers it once the instance exists, so it takes part in
     * the methods of the test and not in its constructor.
     */
    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    static class InstanceFieldSpringFixture {

        @RegisterExtension
        final SpringExtension spring = new SpringExtension();

        private final GeneratorConfig fromConstructor;

        @Autowired
        InstanceFieldSpringFixture(GeneratorConfig fromConstructor) {
            this.fromConstructor = fromConstructor;
        }

        /** No instance exists yet, so Spring's extension is not registered and the parameter is the extension's. */
        @BeforeAll
        static void beforeAnyInstance(@Autowired GeneratorConfig classScoped) {
            assertNotSame(SpringExtension.BEAN, classScoped);
        }

        @Test
        @RdgSeed(7L)
        void theConstructorIsTheExtensionsAndTheAnnotatedParameterIsSprings(
                @Autowired GeneratorConfig autowired, GeneratorConfig config) {
            assertSame(config, fromConstructor);
            assertSame(SpringExtension.BEAN, autowired);
            assertEquals(7L, config.getSeed().orElseThrow());
        }

        /** The instance around a nested class exists, with the extensions of its fields, before the nested one. */
        @Nested
        class Inner {

            private final GeneratorConfig bean;

            @Autowired
            Inner(GeneratorConfig bean) {
                this.bean = bean;
            }

            @Test
            @RdgSeed(7L)
            void theConstructorOfANestedClassIsSprings(GeneratorConfig config) {
                assertSame(SpringExtension.BEAN, bean);
                assertEquals(7L, config.getSeed().orElseThrow());
            }

            /**
             * JUnit registers the field of the outermost instance for the test that it created the instances for:
             * the constructor of the test's own class has it, and the constructor of the instance in between,
             * which JUnit calls with the extensions of its own class, does not.
             */
            @Nested
            class Deeper {

                private final GeneratorConfig deeperBean;

                @Autowired
                Deeper(GeneratorConfig deeperBean) {
                    this.deeperBean = deeperBean;
                }

                @Test
                void theConstructorTwoLevelsDownIsSpringsAndTheOneInBetweenTheExtensions() {
                    assertSame(SpringExtension.BEAN, deeperBean);
                    assertNotSame(SpringExtension.BEAN, bean);
                }
            }
        }
    }

    /** Spring's extension on one test method: it takes part in that test, its constructor included. */
    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    static class MethodLevelSpringFixture {

        private final GeneratorConfig fromConstructor;

        @Autowired
        MethodLevelSpringFixture(GeneratorConfig fromConstructor) {
            this.fromConstructor = fromConstructor;
        }

        @Test
        @ExtendWith(SpringExtension.class)
        @RdgSeed(7L)
        void withSpringTheConstructorAndTheAnnotatedParameterAreSprings(
                @Autowired GeneratorConfig autowired, GeneratorConfig config) {
            assertSame(SpringExtension.BEAN, fromConstructor);
            assertSame(SpringExtension.BEAN, autowired);
            assertEquals(7L, config.getSeed().orElseThrow());
        }

        @Test
        @RdgSeed(7L)
        void withoutSpringBothAreTheExtensions(@Autowired GeneratorConfig autowired, GeneratorConfig config) {
            assertSame(config, fromConstructor);
            assertSame(config, autowired);
            assertEquals(7L, config.getSeed().orElseThrow());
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

    /**
     * Spring's extension in an instance field of a nested class, or declared on a nested class or one of its
     * methods: JUnit constructs the instance around with the extensions of that instance's class, so none of them
     * takes part in its constructor.
     */
    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    static class SpringInsideANestedClassFixture {

        private final GeneratorConfig fromConstructor;

        @Autowired
        SpringInsideANestedClassFixture(GeneratorConfig fromConstructor) {
            this.fromConstructor = fromConstructor;
        }

        @Nested
        class InAnInstanceField {

            @RegisterExtension
            final SpringExtension spring = new SpringExtension();

            @Test
            @RdgSeed(7L)
            void theConstructorAroundIsTheExtensions(@Autowired GeneratorConfig autowired, GeneratorConfig config) {
                assertSame(config, fromConstructor);
                assertSame(SpringExtension.BEAN, autowired);
            }
        }

        @Nested
        @ExtendWith(SpringExtension.class)
        class OnTheClass {

            @Test
            @RdgSeed(7L)
            void theConstructorAroundIsTheExtensions(@Autowired GeneratorConfig autowired, GeneratorConfig config) {
                assertSame(config, fromConstructor);
                assertSame(SpringExtension.BEAN, autowired);
            }
        }

        @Nested
        class OnAMethod {

            @Test
            @ExtendWith(SpringExtension.class)
            @RdgSeed(7L)
            void theConstructorAroundIsTheExtensions(@Autowired GeneratorConfig autowired, GeneratorConfig config) {
                assertSame(config, fromConstructor);
                assertSame(SpringExtension.BEAN, autowired);
            }
        }
    }

    /** Under the per-class lifecycle the instance, with the extension of its field, exists before a static method. */
    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    static class PerClassInstanceFieldFixture {

        @RegisterExtension
        final SpringExtension spring = new SpringExtension();

        @BeforeAll
        static void beforeAll(@Autowired GeneratorConfig bean, GeneratorConfig config) {
            assertSame(SpringExtension.BEAN, bean);
            assertNotSame(SpringExtension.BEAN, config);
        }

        @AfterAll
        static void afterAll(@Autowired GeneratorConfig bean, GeneratorConfig config) {
            assertSame(SpringExtension.BEAN, bean);
            assertNotSame(SpringExtension.BEAN, config);
        }

        @Test
        void aTestRuns() {}
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    static class PerClassInstanceFieldFactoryFixture {

        @RegisterExtension
        final SpringExtension spring = new SpringExtension();

        static Stream<String> values(@Autowired GeneratorConfig bean, GeneratorConfig config) {
            assertSame(SpringExtension.BEAN, bean);
            assertNotSame(SpringExtension.BEAN, config);
            return Stream.of("one");
        }

        @ParameterizedTest
        @MethodSource("values")
        void theFactoryRan(String value) {
            assertEquals("one", value);
        }
    }

    /** The per-class instance around a nested class exists before a static method of the nested class. */
    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    static class PerClassAroundANestedClassFixture {

        @RegisterExtension
        final SpringExtension spring = new SpringExtension();

        @Nested
        class Inner {

            private final GeneratorConfig bean;

            @Autowired
            Inner(GeneratorConfig bean) {
                this.bean = bean;
            }

            @BeforeAll
            static void beforeAll(@Autowired GeneratorConfig bean) {
                assertSame(SpringExtension.BEAN, bean);
            }

            @Test
            void theConstructorIsSprings() {
                assertSame(SpringExtension.BEAN, bean);
            }

            /** The per-class instance holds its field in the extensions of its class, which every class inside has. */
            @Nested
            class Deeper {

                @Test
                void theConstructorOfTheInstanceInBetweenIsSprings() {
                    assertSame(SpringExtension.BEAN, bean);
                }
            }
        }
    }

    /**
     * A per-class nested class inside a class of the default lifecycle: JUnit creates the instance around when it
     * creates the nested one, for the nested class, so the field around takes part in the nested constructor,
     * its static methods and the classes inside it.
     */
    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    static class PerClassNestedInsideADefaultClassFixture {

        @RegisterExtension
        final SpringExtension spring = new SpringExtension();

        @Nested
        @TestInstance(TestInstance.Lifecycle.PER_CLASS)
        class Inner {

            private final GeneratorConfig bean;

            @Autowired
            Inner(GeneratorConfig bean) {
                this.bean = bean;
            }

            @BeforeAll
            static void beforeAll(@Autowired GeneratorConfig bean) {
                assertSame(SpringExtension.BEAN, bean);
            }

            @Test
            void theConstructorIsSprings() {
                assertSame(SpringExtension.BEAN, bean);
            }

            @Nested
            class Deeper {

                private final GeneratorConfig deeperBean;

                @Autowired
                Deeper(GeneratorConfig deeperBean) {
                    this.deeperBean = deeperBean;
                }

                @Test
                void theConstructorInsideIsSprings() {
                    assertSame(SpringExtension.BEAN, deeperBean);
                }
            }
        }
    }

    /** An application's extension that builds on Spring's and leaves every parameter to others. */
    static class DecliningSpringExtension extends SpringExtension {

        @Override
        public boolean supportsParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
            return false;
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith({DecliningSpringExtension.class, RdgExtension.class})
    static class DecliningDeclaredFixture {

        @Test
        @RdgSeed(7L)
        void theParameterIsTheExtensions(@Autowired GeneratorConfig config) {
            assertEquals(7L, config.getSeed().orElseThrow());
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    static class DecliningInFieldsFixture {

        @RegisterExtension
        static final SpringExtension DECLINING_FOR_ALL = new DecliningSpringExtension();

        @RegisterExtension
        final SpringExtension decliningForEach = new DecliningSpringExtension();

        @Test
        @RdgSeed(7L)
        void theParameterIsTheExtensions(@Autowired GeneratorConfig config) {
            assertEquals(7L, config.getSeed().orElseThrow());
        }
    }

    /** Spring's extension in a static field of another declared type: JUnit registers the value of the field. */
    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    static class SupertypeFieldFixture {

        @RegisterExtension
        static final Extension SPRING = new SpringExtension();

        @Test
        @RdgSeed(7L)
        void theValueOfTheFieldTakesPart(@Autowired GeneratorConfig autowired, GeneratorConfig config) {
            assertSame(SpringExtension.BEAN, autowired);
            assertEquals(7L, config.getSeed().orElseThrow());
        }
    }

    /** A declared type of a field that cannot be created as JUnit creates an extension. */
    abstract static class AbstractApplicationSpringExtension extends SpringExtension {}

    static class ConfiguredSpringExtension extends SpringExtension {

        ConfiguredSpringExtension(String ignored) {}
    }

    /**
     * No instance is in reach while JUnit constructs a nested one, so the declared type of a field of the class
     * around stands for its value, and Spring's own class for a declared type that cannot be created.
     */
    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    static class AbstractDeclaredFieldFixture {

        @RegisterExtension
        final AbstractApplicationSpringExtension spring = new AbstractApplicationSpringExtension() {};

        @Nested
        class Inner {

            private final GeneratorConfig bean;

            @Autowired
            Inner(GeneratorConfig bean) {
                this.bean = bean;
            }

            @Test
            void theConstructorIsSprings() {
                assertSame(SpringExtension.BEAN, bean);
            }
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith(RdgExtension.class)
    static class ConfiguredDeclaredFieldFixture {

        @RegisterExtension
        final ConfiguredSpringExtension spring = new ConfiguredSpringExtension("application");

        @Nested
        class Inner {

            private final GeneratorConfig bean;

            @Autowired
            Inner(GeneratorConfig bean) {
                this.bean = bean;
            }

            @Test
            void theConstructorIsSprings() {
                assertSame(SpringExtension.BEAN, bean);
            }
        }
    }
}
