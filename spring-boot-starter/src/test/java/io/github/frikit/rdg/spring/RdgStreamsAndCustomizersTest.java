/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import io.github.frikit.rdg.generator.GenerationRecipe;
import io.github.frikit.rdg.generator.Generator;
import io.github.frikit.rdg.generator.GeneratorConfig;
import io.github.frikit.rdg.generator.object.ObjectGenerator;
import io.github.frikit.rdg.generator.object.exception.ObjectGenerationException;
import io.github.frikit.rdg.generator.provider.ProviderHub;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;

class RdgStreamsAndCustomizersTest {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(RdgAutoConfiguration.class));

    @Test
    @DisplayName("seeded generator(type) restarts the same sequence on every call")
    void seededGeneratorRestartsPerCall() {
        runner.withPropertyValues("rdg.seed=42").run(context -> {
            RdgObjectFakerFactory factory = context.getBean(RdgObjectFakerFactory.class);
            assertEquals(
                    fields(factory.generator(Account.class).generate()),
                    fields(factory.generator(Account.class).generate()));
        });
    }

    @Test
    @DisplayName("named streams derive independent, reproducible child seeds")
    void namedStreamsDeriveChildSeeds() {
        runner.withPropertyValues("rdg.seed=42").run(context -> {
            RdgObjectFakerFactory factory = context.getBean(RdgObjectFakerFactory.class);

            List<Object> first =
                    fields(factory.generator(Account.class, "order-1").generate());
            List<Object> again =
                    fields(factory.generator(Account.class, "order-1").generate());
            List<Object> second =
                    fields(factory.generator(Account.class, "order-2").generate());

            assertEquals(first, again, "the same stream name must replay the same sequence");
            assertNotEquals(first, second, "different stream names must not restart the same sequence");
            GeneratorConfig child = GeneratorConfig.builder()
                    .seed(GenerationRecipe.deriveChildSeed(42L, "order-1"))
                    .build();
            assertEquals(
                    fields(new ObjectGenerator<>(Account.class, child).generate()),
                    first,
                    "the child seed is GenerationRecipe.deriveChildSeed(seed, streamName)");
        });
    }

    @Test
    @DisplayName("named faker streams use the same child seed as named generator streams")
    void namedFakerStreams() {
        runner.withPropertyValues("rdg.seed=42").run(context -> {
            RdgObjectFakerFactory factory = context.getBean(RdgObjectFakerFactory.class);
            assertEquals(
                    fields(factory.generator(Account.class, "order-1").generate()),
                    fields(factory.faker(Account.class, "order-1").generate()));
            assertNotEquals(
                    fields(factory.faker(Account.class, "order-1").generate()),
                    fields(factory.faker(Account.class, "order-2").generate()));
        });
    }

    @Test
    @DisplayName("named streams keep the rest of the configuration")
    void namedStreamsKeepConfiguration() {
        runner.withPropertyValues("rdg.seed=42", "rdg.min-string-length=12", "rdg.max-string-length=13")
                .run(context -> {
                    RdgObjectFakerFactory factory = context.getBean(RdgObjectFakerFactory.class);
                    GeneratorConfig config = context.getBean(GeneratorConfig.class);
                    Account account =
                            factory.generator(Account.class, "lengths").generate();

                    GeneratorConfig child = config.toBuilder()
                            .seed(GenerationRecipe.deriveChildSeed(42L, "lengths"))
                            .build();
                    assertEquals(fields(new ObjectGenerator<>(Account.class, child).generate()), fields(account));
                    assertEquals(true, account.code.length() >= 12 && account.code.length() <= 13, account.code);
                });
    }

    @Test
    @DisplayName("named streams keep which unique fields were requested")
    void namedStreamsKeepRequestedUniqueFields() {
        GeneratorConfig.Builder pinned =
                GeneratorConfig.builder().seed(42L).objectOverride(Account.class, "code", () -> "fixed");

        RdgObjectFakerFactory requested =
                new RdgObjectFakerFactory(pinned.objectUniqueField("code").build());
        ObjectGenerator<Account> generator = requested.generator(Account.class, "requested");
        assertEquals("fixed", generator.generate().code);
        assertThrows(ObjectGenerationException.class, generator::generate);

        RdgObjectFakerFactory none =
                new RdgObjectFakerFactory(pinned.objectUniqueFields().build());
        assertEquals(
                List.of("fixed", "fixed"),
                none.generator(Account.class, "none").generateList(2).stream()
                        .map(account -> account.code)
                        .toList());
    }

    @Test
    @DisplayName("named streams of an unseeded configuration stay unseeded")
    void namedStreamsWithoutSeed() {
        runner.run(context -> {
            RdgObjectFakerFactory factory = context.getBean(RdgObjectFakerFactory.class);
            assertNotNull(factory.generator(Account.class, "any").generate());
        });
    }

    @Test
    @DisplayName("a blank stream name is rejected")
    void blankStreamNameIsRejected() {
        runner.withPropertyValues("rdg.seed=42").run(context -> {
            RdgObjectFakerFactory factory = context.getBean(RdgObjectFakerFactory.class);
            assertThrows(IllegalArgumentException.class, () -> factory.generator(Account.class, " "));
        });
    }

    @Test
    @DisplayName("a stream name of several lines is rejected, whichever line break it has")
    void multiLineStreamNameIsRejected() {
        runner.withPropertyValues("rdg.seed=42").run(context -> {
            RdgObjectFakerFactory factory = context.getBean(RdgObjectFakerFactory.class);
            for (String name : List.of("order\n42", "order\r42")) {
                IllegalArgumentException failure =
                        assertThrows(IllegalArgumentException.class, () -> factory.generator(Account.class, name));
                // The factory's own message, which names its parameter.
                assertEquals("streamName must be a non-blank single-line value", failure.getMessage());
            }
        });
    }

    @Test
    @DisplayName("provider customizers run once, in order, when the hub is created")
    void providerCustomizersApplyInOrder() {
        runner.withUserConfiguration(CustomizerConfiguration.class).run(context -> {
            ProviderHub hub = context.getBean(ProviderHub.class);
            assertEquals("fixed", hub.get("test.constant", Generator.class).generate());
            assertEquals("fixed", hub.get("test.alias", Generator.class).generate());
            assertSame(hub, context.getBean(ProviderHub.class));
        });
    }

    @Test
    @DisplayName("a provider registered as one instance continues across lookups, also with a seed")
    void providerRegisteredAsOneInstanceContinuesAcrossLookups() {
        runner.withPropertyValues("rdg.seed=42")
                .withUserConfiguration(SharedProviderConfiguration.class)
                .run(context -> {
                    ProviderHub hub = context.getBean(ProviderHub.class);

                    // The hub calls the registered factory on every lookup, and this one returns its one
                    // generator, so the lookups do not restart it as they restart a built-in provider.
                    Generator<?> first = hub.get("test.shared", Generator.class);
                    assertSame(first, hub.get("test.shared", Generator.class));
                    assertEquals(1, first.generate());
                    assertEquals(2, hub.get("test.shared", Generator.class).generate());
                    assertEquals(3, hub.get("test.shared", Generator.class).generate());
                });
    }

    @Test
    @DisplayName("provider customizers do not touch an application-defined hub")
    void customizersSkipUserHub() {
        runner.withUserConfiguration(CustomizerConfiguration.class, UserHubConfiguration.class)
                .run(context -> {
                    ProviderHub hub = context.getBean(ProviderHub.class);
                    assertEquals(false, hub.has("test.constant"));
                });
    }

    private static List<Object> fields(Account account) {
        return List.of(account.code, account.balance);
    }

    public static final class Account {
        public String code;
        public long balance;
    }

    @Configuration(proxyBeanMethods = false)
    static class CustomizerConfiguration {

        @Bean
        @Order(2)
        RdgProviderCustomizer aliasCustomizer() {
            return hub -> hub.registerAlias("test.alias", "test.constant");
        }

        @Bean
        @Order(1)
        RdgProviderCustomizer constantCustomizer() {
            return hub -> hub.register("test.constant", config -> (Generator<String>) () -> "fixed");
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class SharedProviderConfiguration {

        @Bean
        RdgProviderCustomizer sharedCustomizer() {
            AtomicInteger next = new AtomicInteger();
            Generator<Integer> shared = next::incrementAndGet;
            return hub -> hub.register("test.shared", config -> shared);
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class UserHubConfiguration {

        @Bean
        ProviderHub userHub() {
            return new ProviderHub();
        }
    }
}
