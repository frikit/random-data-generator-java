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
import java.lang.reflect.Constructor;
import java.lang.reflect.Parameter;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.aggregator.AggregateWith;
import org.junit.jupiter.params.aggregator.ArgumentsAccessor;
import org.junit.jupiter.params.aggregator.ArgumentsAggregator;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.platform.commons.support.AnnotationSupport;
import org.junit.platform.commons.support.SearchOption;
import org.junit.platform.testkit.engine.EngineExecutionResults;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.TestConstructor;

/**
 * Verifies that the extension resolves only the parameters that are its own: a parameter of one of its three
 * types that Spring injects, because it or its constructor carries one of Spring's injection annotations, is
 * left to Spring, one that takes an argument of a parameterized test or class is left to JUnit, and the plain
 * parameters beside them still come from the extension. JUnit fails a parameter
 * that two resolvers claim, so every fixture below fails before its body runs when the extension claims too
 * much. This module has no Spring dependency, so {@link BeanResolver} stands in for Spring's
 * {@code SpringExtension} and claims what that claims, and the annotations are stand-ins of Spring's names in
 * this module's test sources.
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
        EngineExecutionResults results = EngineTestSupport.run(fixture);

        results.containerEvents().assertStatistics(stats -> stats.failed(0));
        results.testEvents().assertStatistics(stats -> stats.succeeded(tests).failed(0));
    }

    /** A qualifier composed from Spring's, as applications write them. */
    @Target(ElementType.PARAMETER)
    @Retention(RetentionPolicy.RUNTIME)
    @Qualifier("replay") @interface ReplayConfig {}

    /**
     * Resolves a {@code GeneratorConfig} "bean" for the parameters that Spring's {@code SpringExtension}
     * supports: one annotated with {@code @Autowired}, {@code @Qualifier} or {@code @Value}, also through a
     * composed annotation, and every parameter of a constructor that is annotated with {@code @Autowired} or
     * {@code @Inject} or belongs to a class under {@code @TestConstructor(autowireMode = ALL)}.
     */
    static class BeanResolver implements ParameterResolver {

        static final GeneratorConfig BEAN = GeneratorConfig.builder().seed(42L).build();

        @Override
        public boolean supportsParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
            Parameter parameter = parameterContext.getParameter();
            if (AnnotationSupport.isAnnotated(parameter, Autowired.class)
                    || AnnotationSupport.isAnnotated(parameter, Qualifier.class)
                    || AnnotationSupport.isAnnotated(parameter, Value.class)) {
                return true;
            }
            if (!(parameterContext.getDeclaringExecutable() instanceof Constructor<?> constructor)) {
                return false;
            }
            return constructor.isAnnotationPresent(Autowired.class)
                    || constructor.isAnnotationPresent(Inject.class)
                    || AnnotationSupport.findAnnotation(
                                    constructor.getDeclaringClass(),
                                    TestConstructor.class,
                                    SearchOption.INCLUDE_ENCLOSING_CLASSES)
                            .filter(annotation -> annotation.autowireMode() == TestConstructor.AutowireMode.ALL)
                            .isPresent();
        }

        @Override
        public Object resolveParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
            return BEAN;
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith({BeanResolver.class, RdgExtension.class})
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
            assertSame(BeanResolver.BEAN, autowired);
            assertSame(BeanResolver.BEAN, qualified);
            assertSame(BeanResolver.BEAN, value);
            assertSame(BeanResolver.BEAN, composed);
            assertEquals(7L, config.getSeed().orElseThrow());
            assertSame(config, fake.getConfig());
            assertEquals(7L, builder.build().getSeed().orElseThrow());
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith({BeanResolver.class, RdgExtension.class})
    static class AutowiredConstructorFixture {

        private final GeneratorConfig bean;

        @Autowired
        AutowiredConstructorFixture(GeneratorConfig bean) {
            this.bean = bean;
        }

        @Test
        @RdgSeed(7L)
        void theConstructorGetsTheBeanAndTheTestItsOwnConfiguration(GeneratorConfig config) {
            assertSame(BeanResolver.BEAN, bean);
            assertEquals(7L, config.getSeed().orElseThrow());
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith({BeanResolver.class, RdgExtension.class})
    static class InjectConstructorFixture {

        private final GeneratorConfig bean;

        @Inject
        InjectConstructorFixture(GeneratorConfig bean) {
            this.bean = bean;
        }

        @Test
        @RdgSeed(7L)
        void theConstructorGetsTheBeanAndTheTestItsOwnConfiguration(GeneratorConfig config) {
            assertSame(BeanResolver.BEAN, bean);
            assertEquals(7L, config.getSeed().orElseThrow());
        }
    }

    @Disabled("fixture for RdgExtensionParameterOwnershipEngineTest")
    @ExtendWith({BeanResolver.class, RdgExtension.class})
    @TestConstructor(autowireMode = TestConstructor.AutowireMode.ALL)
    static class AutowireAllFixture {

        private final GeneratorConfig bean;

        AutowireAllFixture(GeneratorConfig bean) {
            this.bean = bean;
        }

        @Test
        @RdgSeed(7L)
        void theConstructorGetsTheBeanAndTheTestItsOwnConfiguration(GeneratorConfig config) {
            assertSame(BeanResolver.BEAN, bean);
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
                assertSame(BeanResolver.BEAN, innerBean);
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
    @ExtendWith({BeanResolver.class, RdgExtension.class})
    @TestConstructor(autowireMode = TestConstructor.AutowireMode.ANNOTATED)
    static class AutowireAnnotatedFixture {

        private final GeneratorConfig fromConstructor;

        AutowireAnnotatedFixture(GeneratorConfig fromConstructor) {
            this.fromConstructor = fromConstructor;
        }

        @Test
        @RdgSeed(7L)
        void theConstructorSharesTheConfigurationOfItsTest(GeneratorConfig config) {
            assertNotSame(BeanResolver.BEAN, fromConstructor);
            assertSame(config, fromConstructor);
        }
    }
}
