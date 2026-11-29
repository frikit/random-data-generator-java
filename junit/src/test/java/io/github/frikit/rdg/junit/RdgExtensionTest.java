/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.junit;

import static io.github.frikit.rdg.junit.EngineTestSupport.draw;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.frikit.rdg.generator.GeneratorConfig;
import io.github.frikit.rdg.generator.Generators;
import io.github.frikit.rdg.generator.RandomDataGenerator;
import java.util.Locale;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

class RdgExtensionTest {

    @RdgSeed(42L)
    @Test
    void pinnedNumericSeedIsInjectedAndMetaRegistersTheExtension(GeneratorConfig config) {
        assertEquals(42L, config.getSeed().getAsLong());
    }

    @RdgSeed(text = "checkout-flow")
    @Test
    void pinnedTextSeedDerivesLikeGeneratorConfig(GeneratorConfig config) {
        assertEquals(
                GeneratorConfig.deriveSeed("checkout-flow"), config.getSeed().getAsLong());
        assertEquals("checkout-flow", config.getStringSeed().orElseThrow());
    }

    @RdgSeed(42L)
    @Test
    void builderInjectionCarriesThePinnedSeed(GeneratorConfig.Builder builder) {
        assertEquals(42L, builder.build().getSeed().getAsLong());
    }

    @RdgSeed(1234L)
    @Test
    void sameSeedProducesSameData(GeneratorConfig first, GeneratorConfig second) {
        assertEquals(
                Generators.ofFullName(first).generate(),
                Generators.ofFullName(second).generate());
    }

    @RdgSeed(42L)
    @Test
    void pinnedNumericSeedBuildsTheSession(RandomDataGenerator fake) {
        assertEquals(42L, fake.getConfig().getSeed().getAsLong());
        assertEquals(EngineTestSupport.newSession(42L).fullName(), fake.fullName());
    }

    @RdgSeed(text = "checkout-flow")
    @Test
    void pinnedTextSeedBuildsTheSession(RandomDataGenerator fake) {
        assertEquals("checkout-flow", fake.getConfig().getStringSeed().orElseThrow());
        assertEquals(RandomDataGenerator.seeded("checkout-flow").fullName(), fake.fullName());
    }

    @RdgSeed(1234L)
    @Test
    void sessionDrawsWhatASessionBuiltFromTheInjectedConfigDraws(RandomDataGenerator fake, GeneratorConfig config) {
        assertSame(config, fake.getConfig());
        RandomDataGenerator rebuilt = RandomDataGenerator.of(config);
        assertEquals(rebuilt.fullName(), fake.fullName());
        assertEquals(rebuilt.email(), fake.email());
        assertEquals(draw(rebuilt), draw(fake));
    }

    @RdgSeed(1234L)
    @Test
    void everyRdgParameterOfOneMethodIsTheSameSession(RandomDataGenerator first, RandomDataGenerator second) {
        assertSame(first, second);
    }

    @RdgSeed(1234L)
    @Test
    void sessionBuiltFromTheInjectedBuilderKeepsTheSeedAndTakesTheChange(
            RandomDataGenerator fake, GeneratorConfig.Builder builder) {
        RandomDataGenerator british =
                RandomDataGenerator.of(builder.locale(Locale.UK).build());

        assertEquals(Locale.UK, british.getConfig().getLocale());
        assertEquals(fake.getConfig().getSeed(), british.getConfig().getSeed());
        assertEquals(Locale.US, fake.getConfig().getLocale(), "the injected session keeps the test's configuration");
    }

    @RdgSeed(1234L)
    @Test
    void streamConfigDerivesASessionWithStreamsOfItsOwn(RandomDataGenerator fake) {
        RandomDataGenerator derived = RandomDataGenerator.of(fake.streamConfig("class-fixtures"));

        assertNotEquals(draw(derived), draw(fake));
    }

    @RdgSeed(5150L)
    @Nested
    class SessionAcrossLifecycleMethods {

        private final RandomDataGenerator fromConstructor;
        private RandomDataGenerator fromBeforeEach;
        private int drawnInBeforeEach;

        SessionAcrossLifecycleMethods(RandomDataGenerator fake) {
            this.fromConstructor = fake;
        }

        @BeforeEach
        void setUp(RandomDataGenerator fake) {
            fromBeforeEach = fake;
            drawnInBeforeEach = draw(fake);
        }

        @Test
        void theTestMethodContinuesTheStreamsOfBeforeEach(RandomDataGenerator fake, GeneratorConfig config) {
            assertSame(fromConstructor, fake);
            assertSame(fromBeforeEach, fake);

            int drawnInTest = draw(fake);

            RandomDataGenerator afresh = RandomDataGenerator.of(config);
            int first = draw(afresh);
            int second = draw(afresh);
            assertNotEquals(first, second, "the stream must be able to show a restart");
            assertEquals(first, drawnInBeforeEach);
            assertEquals(second, drawnInTest, "a session built again here would repeat the value of @BeforeEach");
        }

        @AfterEach
        void tearDown(RandomDataGenerator fake) {
            assertSame(fromBeforeEach, fake);
            RandomDataGenerator afresh = RandomDataGenerator.of(fake.getConfig());
            draw(afresh);
            draw(afresh);
            assertEquals(draw(afresh), draw(fake), "@AfterEach continues after @BeforeEach and the test method");
        }
    }

    @ExtendWith(RdgExtension.class)
    @Nested
    class Unpinned {

        @Test
        void unpinnedTestStillRunsWithAConcreteSeed(GeneratorConfig config) {
            assertTrue(config.getSeed().isPresent());
        }

        @Test
        void allInjectionsInOneTestShareTheSameSeed(GeneratorConfig first, GeneratorConfig.Builder second) {
            assertEquals(first.getSeed(), second.build().getSeed());
        }

        @Test
        void unpinnedSessionIsBuiltFromTheConfigurationOfTheTest(RandomDataGenerator fake, GeneratorConfig config) {
            assertSame(config, fake.getConfig());
            assertTrue(fake.getConfig().getSeed().isPresent());
        }
    }

    @RdgSeed(7L)
    @Nested
    class ClassLevelSeed {

        @Test
        void classLevelSeedAppliesToUnannotatedTests(GeneratorConfig config) {
            assertEquals(7L, config.getSeed().getAsLong());
        }

        @RdgSeed(8L)
        @Test
        void methodLevelSeedOverridesClassLevelSeed(GeneratorConfig config) {
            assertEquals(8L, config.getSeed().getAsLong());
        }
    }
}
