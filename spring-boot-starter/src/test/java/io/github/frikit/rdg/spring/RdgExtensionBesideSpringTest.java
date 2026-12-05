/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.frikit.rdg.generator.GeneratorConfig;
import io.github.frikit.rdg.generator.RandomDataGenerator;
import io.github.frikit.rdg.junit.RdgExtension;
import io.github.frikit.rdg.junit.RdgSeed;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.test.context.NestedTestConfiguration;
import org.springframework.test.context.NestedTestConfiguration.EnclosingConfiguration;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;
import org.springframework.test.context.TestPropertySource;

/**
 * Runs {@code RdgExtension} beside the {@code SpringExtension} of {@link RdgTest} and verifies which of the two
 * gives a {@code GeneratorConfig} parameter. Spring gives the application's bean, whose seed is {@code rdg.seed},
 * where Spring's own rule injects the parameter; the extension gives its configuration, whose seed is the
 * {@code @RdgSeed} of the class, everywhere else. A parameter that both or neither took would fail the test in
 * JUnit before its body runs.
 */
class RdgExtensionBesideSpringTest {

    private static final long BEAN_SEED = 42L;
    private static final long EXTENSION_SEED = 7L;
    private static final String AUTOWIRE_MODE_PROPERTY = "spring.test.constructor.autowire.mode";

    private static void assertBean(GeneratorConfig config) {
        assertEquals(BEAN_SEED, config.getSeed().orElseThrow(), "Spring gives the application's bean");
    }

    private static void assertOwn(GeneratorConfig config) {
        assertEquals(EXTENSION_SEED, config.getSeed().orElseThrow(), "the extension gives its own configuration");
    }

    @RdgTest
    @ExtendWith(RdgExtension.class)
    @RdgSeed(EXTENSION_SEED)
    @TestPropertySource(properties = "rdg.seed=" + BEAN_SEED)
    static class AnnotatedParametersTest {

        @SpringBootConfiguration
        static class Configuration {}

        private final GeneratorConfig bean;
        private final GeneratorConfig own;

        AnnotatedParametersTest(@Autowired GeneratorConfig bean, GeneratorConfig own) {
            this.bean = bean;
            this.own = own;
        }

        @Test
        void anAutowiredConstructorParameterIsTheBeanAndThePlainOneIsTheExtensions() {
            assertBean(bean);
            assertOwn(own);
        }

        @Test
        void aQualifiedMethodParameterIsTheBeanBesideTheExtensionsSession(
                @Qualifier("generatorConfig") GeneratorConfig qualified, RandomDataGenerator fake) {
            assertBean(qualified);
            RandomDataGenerator seeded = RandomDataGenerator.of(
                    GeneratorConfig.builder().seed(EXTENSION_SEED).build());
            assertEquals(seeded.intBetween(0, Integer.MAX_VALUE), fake.intBetween(0, Integer.MAX_VALUE));
        }
    }

    @RdgTest
    @ExtendWith(RdgExtension.class)
    @RdgSeed(EXTENSION_SEED)
    @TestPropertySource(properties = "rdg.seed=" + BEAN_SEED)
    static class AutowiredConstructorTest {

        @SpringBootConfiguration
        static class Configuration {}

        private final GeneratorConfig bean;

        @Autowired
        AutowiredConstructorTest(GeneratorConfig bean) {
            this.bean = bean;
        }

        @Test
        void everyParameterOfAnAutowiredConstructorIsABean() {
            assertBean(bean);
        }
    }

    @RdgTest
    @ExtendWith(RdgExtension.class)
    @RdgSeed(EXTENSION_SEED)
    @TestConstructor(autowireMode = AutowireMode.ALL)
    @TestPropertySource(properties = "rdg.seed=" + BEAN_SEED)
    static class AutowiringClassTest {

        @SpringBootConfiguration
        static class Configuration {}

        private final GeneratorConfig bean;

        AutowiringClassTest(GeneratorConfig bean) {
            this.bean = bean;
        }

        @Test
        void aClassThatAutowiresItsConstructorsGetsTheBean() {
            assertBean(bean);
        }

        @Nested
        class Inheriting {

            private final GeneratorConfig nestedBean;

            Inheriting(GeneratorConfig nestedBean) {
                this.nestedBean = nestedBean;
            }

            @Test
            void aNestedClassInheritsTheAutowiringOfItsEnclosingClass() {
                assertBean(nestedBean);
            }
        }

        @Nested
        @NestedTestConfiguration(EnclosingConfiguration.OVERRIDE)
        @RdgTest
        @TestPropertySource(properties = "rdg.seed=" + BEAN_SEED)
        class Overriding {

            @SpringBootConfiguration
            static class Configuration {}

            private final GeneratorConfig own;

            Overriding(GeneratorConfig own) {
                this.own = own;
            }

            @Test
            void aNestedClassThatOverridesTheSpringConfigurationKeepsTheExtensionsParameter() {
                assertOwn(own);
            }
        }

        /** Spring gives a static class nothing of the class around it, so its constructor is not autowired. */
        @RdgTest
        @ExtendWith(RdgExtension.class)
        @RdgSeed(EXTENSION_SEED)
        @TestPropertySource(properties = "rdg.seed=" + BEAN_SEED)
        static class StaticInsideTest {

            @SpringBootConfiguration
            static class Configuration {}

            private final GeneratorConfig own;

            StaticInsideTest(GeneratorConfig own) {
                this.own = own;
            }

            @Test
            void aStaticClassInsideAnAutowiringClassKeepsTheExtensionsParameter() {
                assertOwn(own);
            }
        }
    }

    @TestConstructor(autowireMode = AutowireMode.ALL)
    interface Autowiring {}

    @RdgTest
    @ExtendWith(RdgExtension.class)
    @RdgSeed(EXTENSION_SEED)
    @TestPropertySource(properties = "rdg.seed=" + BEAN_SEED)
    static class AutowiringInterfaceTest implements Autowiring {

        @SpringBootConfiguration
        static class Configuration {}

        private final GeneratorConfig bean;

        AutowiringInterfaceTest(GeneratorConfig bean) {
            this.bean = bean;
        }

        @Test
        void aClassWhoseInterfaceAutowiresConstructorsGetsTheBean() {
            assertBean(bean);
        }
    }

    /** Spring's default for every test class of the JVM, set for the classes below only. */
    abstract static class AutowiringByDefault {

        @BeforeAll
        static void autowireEveryConstructor() {
            System.setProperty(AUTOWIRE_MODE_PROPERTY, "all");
        }

        @AfterAll
        static void restore() {
            System.clearProperty(AUTOWIRE_MODE_PROPERTY);
        }
    }

    @RdgTest
    @ExtendWith(RdgExtension.class)
    @RdgSeed(EXTENSION_SEED)
    @TestPropertySource(properties = "rdg.seed=" + BEAN_SEED)
    static class AutowiringByDefaultTest extends AutowiringByDefault {

        @SpringBootConfiguration
        static class Configuration {}

        private final GeneratorConfig bean;

        AutowiringByDefaultTest(GeneratorConfig bean) {
            this.bean = bean;
        }

        @Test
        void aSpringTestGetsTheBeanWhenSpringAutowiresConstructorsByDefault() {
            assertBean(bean);
        }
    }

    @ExtendWith(RdgExtension.class)
    @RdgSeed(EXTENSION_SEED)
    static class WithoutSpringTest extends AutowiringByDefault {

        private final GeneratorConfig own;

        WithoutSpringTest(GeneratorConfig own) {
            this.own = own;
        }

        @Test
        void aTestWithoutSpringKeepsTheExtensionsParameterWhenSpringAutowiresConstructorsByDefault() {
            assertOwn(own);
        }
    }
}
