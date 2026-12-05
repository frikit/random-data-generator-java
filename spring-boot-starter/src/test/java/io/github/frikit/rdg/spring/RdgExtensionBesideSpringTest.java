/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.frikit.rdg.generator.GeneratorConfig;
import io.github.frikit.rdg.generator.RandomDataGenerator;
import io.github.frikit.rdg.junit.RdgExtension;
import io.github.frikit.rdg.junit.RdgSeed;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.parallel.ResourceLock;
import org.junit.jupiter.api.parallel.Resources;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.NestedTestConfiguration;
import org.springframework.test.context.NestedTestConfiguration.EnclosingConfiguration;
import org.springframework.test.context.TestConstructor;
import org.springframework.test.context.TestConstructor.AutowireMode;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringExtension;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

/**
 * Runs {@code RdgExtension} beside Spring's own {@code SpringExtension}, mostly that of {@link RdgTest}, and
 * verifies which of the two gives a {@code GeneratorConfig} parameter. Spring gives the application's bean, whose
 * seed is {@code rdg.seed}, where Spring's own rule injects the parameter; the extension gives its configuration,
 * whose seed is the {@code @RdgSeed} of the class, everywhere else, and in a test without Spring's extension
 * always. A parameter that both or neither took would fail the test in JUnit before its body runs.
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

    /** Sets Spring's default autowire mode for the whole JVM and returns what puts back the value before it. */
    private static Runnable setAutowireMode(String mode) {
        String previous = System.setProperty(AUTOWIRE_MODE_PROPERTY, mode);
        return previous == null
                ? () -> System.clearProperty(AUTOWIRE_MODE_PROPERTY)
                : () -> System.setProperty(AUTOWIRE_MODE_PROPERTY, previous);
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

    /** A test that runs without Spring: an annotation of Spring's on its constructor gives nobody else a part. */
    @ExtendWith(RdgExtension.class)
    @RdgSeed(EXTENSION_SEED)
    static class PlainAutowiredConstructorTest {

        private final GeneratorConfig own;

        @Autowired
        PlainAutowiredConstructorTest(GeneratorConfig own) {
            this.own = own;
        }

        @Test
        void anAutowiredConstructorOfATestWithoutSpringKeepsTheExtensionsParameter() {
            assertOwn(own);
        }
    }

    @ExtendWith(RdgExtension.class)
    @RdgSeed(EXTENSION_SEED)
    static class PlainAnnotatedParametersTest {

        @Test
        void anAnnotatedParameterOfATestWithoutSpringIsTheExtensions(
                @Qualifier("config") GeneratorConfig qualified, @Autowired GeneratorConfig autowired) {
            assertOwn(qualified);
            assertOwn(autowired);
        }
    }

    @SpringJUnitConfig
    @ExtendWith(RdgExtension.class)
    @RdgSeed(EXTENSION_SEED)
    static class MockBeanTest {

        @Configuration(proxyBeanMethods = false)
        static class Beans {}

        private final GeneratorConfig mock;
        private final GeneratorConfig own;

        MockBeanTest(@MockitoBean GeneratorConfig mock, GeneratorConfig own) {
            this.mock = mock;
            this.own = own;
        }

        @Test
        void aBeanOverrideParameterIsSpringsMockAndThePlainOneIsTheExtensions() {
            assertTrue(Mockito.mockingDetails(mock).isMock(), "Spring gives the mock of the bean override");
            assertOwn(own);
        }
    }

    /** Spring's extension registered in a field instead of with {@code @ExtendWith}. */
    @ContextConfiguration
    @TestConstructor(autowireMode = AutowireMode.ALL)
    @ExtendWith(RdgExtension.class)
    @RdgSeed(EXTENSION_SEED)
    static class RegisteredSpringExtensionTest {

        @RegisterExtension
        static final SpringExtension SPRING = new SpringExtension();

        @Configuration(proxyBeanMethods = false)
        static class Beans {

            @Bean
            GeneratorConfig generatorConfig() {
                return GeneratorConfig.builder().seed(BEAN_SEED).build();
            }
        }

        private final GeneratorConfig bean;

        RegisteredSpringExtensionTest(GeneratorConfig bean) {
            this.bean = bean;
        }

        @Test
        void aSpringExtensionInAStaticFieldTakesPartInTheTest(
                @Autowired GeneratorConfig autowired, GeneratorConfig own) {
            assertBean(bean);
            assertBean(autowired);
            assertOwn(own);
        }
    }

    /**
     * Spring's default for every test class of the JVM, set for the classes below only: each puts back the value
     * that it found, and holds JUnit's lock on the system properties, so that no test that runs in parallel sees
     * the value in between.
     */
    @ResourceLock(Resources.SYSTEM_PROPERTIES)
    abstract static class AutowiringByDefault {

        private static Runnable restore = () -> {};

        @BeforeAll
        static void autowireEveryConstructor() {
            restore = setAutowireMode("all");
        }

        @AfterAll
        static void putBackWhatWasFound() {
            restore.run();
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

    /**
     * The classes that set Spring's default change a property of the whole JVM. This one sets a value of its own
     * around such a class and expects to find it again, as a build that sets the property for every test would.
     */
    @ResourceLock(Resources.SYSTEM_PROPERTIES)
    static class RestoredAutowireModeTest {

        private static final String FOUND = "annotated";
        private static Runnable restore = () -> {};

        @BeforeAll
        static void setAValueToFind() {
            restore = setAutowireMode(FOUND);
        }

        @AfterAll
        static void theClassInsideGaveTheValueBack() {
            String left = System.getProperty(AUTOWIRE_MODE_PROPERTY);
            restore.run();
            assertEquals(FOUND, left, "a class that sets Spring's default leaves the value that it found");
        }

        @Nested
        class Inside extends AutowiringByDefault {

            @Test
            void springsDefaultIsSetWhileTheClassRuns() {
                assertEquals("all", System.getProperty(AUTOWIRE_MODE_PROPERTY));
            }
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
