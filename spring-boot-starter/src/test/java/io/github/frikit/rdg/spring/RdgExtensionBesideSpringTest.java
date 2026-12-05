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
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.Extension;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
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

    /** The application of the classes below that register Spring's extension themselves. */
    @Configuration(proxyBeanMethods = false)
    static class SeededBeans {

        @Bean
        GeneratorConfig generatorConfig() {
            return GeneratorConfig.builder().seed(BEAN_SEED).build();
        }
    }

    /**
     * Spring's extension in an instance field of a nested class is registered once the nested instance exists,
     * so it has no part in the constructor of the class around it, which JUnit calls first.
     */
    @ExtendWith(RdgExtension.class)
    @RdgSeed(EXTENSION_SEED)
    static class SpringInANestedInstanceFieldTest {

        private final GeneratorConfig own;

        @Autowired
        SpringInANestedInstanceFieldTest(GeneratorConfig own) {
            this.own = own;
        }

        @Nested
        @ContextConfiguration(classes = SeededBeans.class)
        class Inner {

            @RegisterExtension
            final SpringExtension spring = new SpringExtension();

            @Test
            void theConstructorOfTheClassAroundKeepsTheExtensionsParameter(@Autowired GeneratorConfig autowired) {
                assertOwn(own);
                assertBean(autowired);
            }
        }
    }

    /**
     * Spring's extension in an instance field of the class around a nested class is registered before JUnit
     * constructs the nested instance, so it takes part in the nested constructor and methods.
     */
    @ContextConfiguration(classes = SeededBeans.class)
    @ExtendWith(RdgExtension.class)
    @RdgSeed(EXTENSION_SEED)
    static class SpringInAnOuterInstanceFieldTest {

        @RegisterExtension
        final SpringExtension spring = new SpringExtension();

        /** Under the default lifecycle no instance exists yet, so the field's extension is not registered. */
        @BeforeAll
        static void aStaticMethodKeepsTheExtensionsParameter(@Autowired GeneratorConfig own) {
            assertOwn(own);
        }

        @Nested
        class Inner {

            private final GeneratorConfig bean;

            @Autowired
            Inner(GeneratorConfig bean) {
                this.bean = bean;
            }

            @Test
            void theNestedConstructorAndMethodGetTheBean(@Autowired GeneratorConfig autowired, GeneratorConfig own) {
                assertBean(bean);
                assertBean(autowired);
                assertOwn(own);
            }

            /**
             * JUnit registers the field for the test that it creates the instances for: the constructor of the
             * test's own class has it, the constructor of the instance in between, called with the extensions of
             * its own class, does not.
             */
            @Nested
            class Deeper {

                private final GeneratorConfig deeperBean;

                @Autowired
                Deeper(GeneratorConfig deeperBean) {
                    this.deeperBean = deeperBean;
                }

                @Test
                void theInnermostConstructorGetsTheBeanAndTheOneInBetweenTheExtensionsConfiguration() {
                    assertBean(deeperBean);
                    assertOwn(bean);
                }
            }
        }
    }

    /**
     * Under the per-class lifecycle the instance exists, with the extension of its field, before JUnit calls a
     * static {@code @BeforeAll} or {@code @AfterAll} method.
     */
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    @ContextConfiguration(classes = SeededBeans.class)
    @ExtendWith(RdgExtension.class)
    @RdgSeed(EXTENSION_SEED)
    static class SpringInAnInstanceFieldPerClassTest {

        @RegisterExtension
        final SpringExtension spring = new SpringExtension();

        @BeforeAll
        static void aStaticBeforeAllMethodGetsTheBeanAndTheExtensionsConfiguration(
                @Autowired GeneratorConfig bean, GeneratorConfig own) {
            assertBean(bean);
            assertOwn(own);
        }

        @AfterAll
        static void aStaticAfterAllMethodGetsTheBeanAndTheExtensionsConfiguration(
                @Autowired GeneratorConfig bean, GeneratorConfig own) {
            assertBean(bean);
            assertOwn(own);
        }

        @Test
        void aTestRuns() {}
    }

    /** Under the per-class lifecycle the instance exists before JUnit calls a static factory of arguments. */
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    @ContextConfiguration(classes = SeededBeans.class)
    @ExtendWith(RdgExtension.class)
    @RdgSeed(EXTENSION_SEED)
    static class SpringInAnInstanceFieldPerClassFactoryTest {

        @RegisterExtension
        final SpringExtension spring = new SpringExtension();

        static Stream<String> values(@Autowired GeneratorConfig bean, GeneratorConfig own) {
            assertBean(bean);
            assertOwn(own);
            return Stream.of("one");
        }

        @ParameterizedTest
        @MethodSource("values")
        void aStaticFactoryGetsTheBeanAndTheExtensionsConfiguration(String value) {
            assertEquals("one", value);
        }
    }

    /**
     * The per-class instance around a nested class exists, with the extension of its field, before JUnit calls a
     * static {@code @BeforeAll} method of the nested class.
     */
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    @ContextConfiguration(classes = SeededBeans.class)
    @ExtendWith(RdgExtension.class)
    @RdgSeed(EXTENSION_SEED)
    static class SpringInAnInstanceFieldAroundANestedClassTest {

        @RegisterExtension
        final SpringExtension spring = new SpringExtension();

        @Nested
        class Inner {

            @BeforeAll
            static void aStaticMethodOfTheNestedClassGetsTheBean(@Autowired GeneratorConfig bean) {
                assertBean(bean);
            }

            @Test
            void aTestRuns() {}
        }
    }

    /**
     * A per-class nested class inside a class of the default lifecycle: JUnit creates the instance around, with
     * the extension of its field, for the nested class, before its constructor and its static methods.
     */
    @ContextConfiguration(classes = SeededBeans.class)
    @ExtendWith(RdgExtension.class)
    @RdgSeed(EXTENSION_SEED)
    static class PerClassNestedInsideADefaultClassTest {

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
            static void aStaticMethodOfTheNestedClassGetsTheBean(@Autowired GeneratorConfig bean) {
                assertBean(bean);
            }

            @Test
            void theNestedConstructorGetsTheBean(GeneratorConfig own) {
                assertBean(bean);
                assertOwn(own);
            }
        }
    }

    /** Spring's extension in a static field of another declared type: JUnit registers the value of the field. */
    @ContextConfiguration(classes = SeededBeans.class)
    @ExtendWith(RdgExtension.class)
    @RdgSeed(EXTENSION_SEED)
    static class SpringInAFieldOfASupertypeTest {

        @RegisterExtension
        static final Extension SPRING = new SpringExtension();

        @Test
        void theValueOfTheFieldTakesPart(@Autowired GeneratorConfig bean, GeneratorConfig own) {
            assertBean(bean);
            assertOwn(own);
        }
    }

    /** An extension of an application that builds on Spring's and leaves every parameter to others. */
    static class DecliningSpringExtension extends SpringExtension {

        @Override
        public boolean supportsParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
            return false;
        }
    }

    @ContextConfiguration(classes = SeededBeans.class)
    @ExtendWith({DecliningSpringExtension.class, RdgExtension.class})
    @RdgSeed(EXTENSION_SEED)
    static class DecliningSpringExtensionTest {

        @Test
        void aParameterThatTheRegisteredSubclassDeclinesIsTheExtensions(@Autowired GeneratorConfig own) {
            assertOwn(own);
        }
    }

    @ContextConfiguration(classes = SeededBeans.class)
    @ExtendWith(RdgExtension.class)
    @RdgSeed(EXTENSION_SEED)
    static class DecliningSpringExtensionInFieldsTest {

        @RegisterExtension
        static final SpringExtension DECLINING_FOR_ALL = new DecliningSpringExtension();

        @RegisterExtension
        final SpringExtension decliningForEach = new DecliningSpringExtension();

        @Test
        void aParameterThatTheRegisteredInstancesDeclineIsTheExtensions(@Autowired GeneratorConfig own) {
            assertOwn(own);
        }
    }

    /**
     * Spring's extension on a nested class, or on one of its methods, takes no part in the constructor of the
     * class around it, which JUnit calls with the extensions of that class only.
     */
    @ExtendWith(RdgExtension.class)
    @RdgSeed(EXTENSION_SEED)
    static class SpringOnANestedClassTest {

        private final GeneratorConfig fromConstructor;

        @Autowired
        SpringOnANestedClassTest(GeneratorConfig fromConstructor) {
            this.fromConstructor = fromConstructor;
        }

        @Nested
        @SpringJUnitConfig(SeededBeans.class)
        class Inner {

            @Test
            void theConstructorAroundKeepsTheExtensionsParameter(@Autowired GeneratorConfig bean) {
                assertOwn(fromConstructor);
                assertBean(bean);
            }
        }

        @Nested
        @ContextConfiguration(classes = SeededBeans.class)
        class OnAMethod {

            @Test
            @ExtendWith(SpringExtension.class)
            void theConstructorAroundKeepsTheExtensionsParameter(@Autowired GeneratorConfig bean) {
                assertOwn(fromConstructor);
                assertBean(bean);
            }
        }
    }

    /**
     * Spring's default for every test class of the JVM, set for the classes below only: each puts back the value
     * that it found, and runs while no other test class does where tests run in parallel, because every Spring
     * test of the JVM reads the property.
     */
    @Isolated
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
    @Isolated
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
