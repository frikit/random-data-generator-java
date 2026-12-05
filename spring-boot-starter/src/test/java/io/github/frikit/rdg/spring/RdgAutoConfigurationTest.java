/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.frikit.rdg.generator.Generator;
import io.github.frikit.rdg.generator.GeneratorConfig;
import io.github.frikit.rdg.generator.provider.ProviderHub;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class RdgAutoConfigurationTest {

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(RdgAutoConfiguration.class));

    @Test
    @DisplayName("default auto-configuration registers all three beans")
    void defaultBeans() {
        runner.run(context -> {
            assertNotNull(context.getBean(GeneratorConfig.class));
            assertNotNull(context.getBean(ProviderHub.class));
            assertNotNull(context.getBean(RdgObjectFakerFactory.class));
        });
    }

    @Test
    @DisplayName("seed property produces deterministic config")
    void seedProperty() {
        runner.withPropertyValues("rdg.seed=42").run(context -> {
            GeneratorConfig config = context.getBean(GeneratorConfig.class);
            // Two randoms from the same seed should produce the same first value
            long first = config.createRandom().nextLong();
            GeneratorConfig config2 = GeneratorConfig.builder().seed(42L).build();
            long second = config2.createRandom().nextLong();
            assertEquals(first, second);
        });
    }

    @Test
    @DisplayName("a seeded provider hub restarts the sequence on every lookup; a kept generator continues it")
    void seededProviderHubRestartsOnEveryLookup() {
        runner.withPropertyValues("rdg.seed=42").run(context -> {
            ProviderHub hub = context.getBean(ProviderHub.class);

            Object first = hub.get("person.email", Generator.class).generate();
            assertEquals(first, hub.get("person.email", Generator.class).generate());
            assertEquals(first, hub.get("person.email", Generator.class).generate());

            Generator<?> kept = hub.get("person.email", Generator.class);
            Set<Object> values = new HashSet<>();
            for (int i = 0; i < 5; i++) {
                values.add(kept.generate());
            }
            assertTrue(values.contains(first));
            assertTrue(values.size() > 1, "a generator that is kept gives the sequence of the seed: " + values);
        });
    }

    @Test
    @DisplayName("locale property is propagated to GeneratorConfig")
    void localeProperty() {
        runner.withPropertyValues("rdg.locale=de_DE").run(context -> {
            GeneratorConfig config = context.getBean(GeneratorConfig.class);
            assertEquals("de", config.getLocale().getLanguage());
            assertEquals("DE", config.getLocale().getCountry());
        });
    }

    @Test
    @DisplayName("BCP 47 hyphenated locale tag is propagated to GeneratorConfig")
    void hyphenatedLocaleProperty() {
        runner.withPropertyValues("rdg.locale=en-US").run(context -> {
            GeneratorConfig config = context.getBean(GeneratorConfig.class);
            assertEquals(Locale.US, config.getLocale());
        });
    }

    @Test
    @DisplayName("object-max-depth property is propagated")
    void objectMaxDepthProperty() {
        runner.withPropertyValues("rdg.object-max-depth=3").run(context -> {
            GeneratorConfig config = context.getBean(GeneratorConfig.class);
            assertEquals(3, config.getObjectMaxDepth());
        });
    }

    @Test
    @DisplayName("string length bounds can be configured independently")
    void stringLengthBoundsCanBeConfiguredIndependently() {
        GeneratorConfig defaults = GeneratorConfig.defaults();

        runner.withPropertyValues("rdg.max-string-length=17").run(context -> {
            GeneratorConfig config = context.getBean(GeneratorConfig.class);
            assertEquals(defaults.getMinStringLength(), config.getMinStringLength());
            assertEquals(17, config.getMaxStringLength());
        });

        runner.withPropertyValues("rdg.min-string-length=7").run(context -> {
            GeneratorConfig config = context.getBean(GeneratorConfig.class);
            assertEquals(7, config.getMinStringLength());
            assertEquals(defaults.getMaxStringLength(), config.getMaxStringLength());
        });
    }

    @Test
    @DisplayName("a bound that conflicts with the default of the other bound names both properties and values")
    void oneSidedBoundFailsWithThePropertiesAndBothValues() {
        GeneratorConfig defaults = GeneratorConfig.defaults();
        int aboveMaxLength = defaults.getMaxStringLength() + 5;
        int aboveMaxSize = defaults.getMaxCollectionSize() + 1;

        assertStartupFails(
                "rdg.min-string-length=" + aboveMaxLength,
                "Invalid rdg.min-string-length=" + aboveMaxLength + " and rdg.max-string-length="
                        + defaults.getMaxStringLength() + " (the default, as the property is not set): ");
        assertStartupFails(
                "rdg.max-string-length=0",
                "Invalid rdg.min-string-length=" + defaults.getMinStringLength()
                        + " (the default, as the property is not set) and rdg.max-string-length=0: ");
        assertStartupFails(
                "rdg.min-collection-size=" + aboveMaxSize,
                "Invalid rdg.min-collection-size=" + aboveMaxSize + " and rdg.max-collection-size="
                        + defaults.getMaxCollectionSize() + " (the default, as the property is not set): ");
        assertStartupFails(
                "rdg.max-collection-size=-1",
                "Invalid rdg.min-collection-size=" + defaults.getMinCollectionSize()
                        + " (the default, as the property is not set) and rdg.max-collection-size=-1: ");
    }

    @Test
    @DisplayName("an invalid value names its property")
    void invalidValueFailsWithItsProperty() {
        runner.withPropertyValues("rdg.min-string-length=9", "rdg.max-string-length=2")
                .run(context -> {
                    assertNotNull(context.getStartupFailure());
                    assertTrue(
                            rootMessage(context.getStartupFailure())
                                    .contains("Invalid rdg.min-string-length=9 and rdg.max-string-length=2: "),
                            rootMessage(context.getStartupFailure()));
                });
        assertStartupFails("rdg.object-null-probability=1.5", "Invalid rdg.object-null-probability=1.5: ");
        assertStartupFails("rdg.object-max-depth=0", "Invalid rdg.object-max-depth=0: ");
    }

    private void assertStartupFails(String property, String message) {
        runner.withPropertyValues(property).run(context -> {
            assertNotNull(context.getStartupFailure(), property);
            assertTrue(
                    rootMessage(context.getStartupFailure()).contains(message),
                    rootMessage(context.getStartupFailure()));
        });
    }

    @Test
    @DisplayName("collection size bounds can be configured independently")
    void collectionSizeBoundsCanBeConfiguredIndependently() {
        GeneratorConfig defaults = GeneratorConfig.defaults();

        runner.withPropertyValues("rdg.max-collection-size=4").run(context -> {
            GeneratorConfig config = context.getBean(GeneratorConfig.class);
            assertEquals(defaults.getMinCollectionSize(), config.getMinCollectionSize());
            assertEquals(4, config.getMaxCollectionSize());
        });

        runner.withPropertyValues("rdg.min-collection-size=3").run(context -> {
            GeneratorConfig config = context.getBean(GeneratorConfig.class);
            assertEquals(3, config.getMinCollectionSize());
            assertEquals(defaults.getMaxCollectionSize(), config.getMaxCollectionSize());
        });
    }

    @Test
    @DisplayName("string and collection bounds are propagated when both sides are configured")
    void completeBoundsArePropagated() {
        runner.withPropertyValues(
                        "rdg.min-string-length=2",
                        "rdg.max-string-length=9",
                        "rdg.min-collection-size=0",
                        "rdg.max-collection-size=3")
                .run(context -> {
                    GeneratorConfig config = context.getBean(GeneratorConfig.class);
                    assertEquals(2, config.getMinStringLength());
                    assertEquals(9, config.getMaxStringLength());
                    assertEquals(0, config.getMinCollectionSize());
                    assertEquals(3, config.getMaxCollectionSize());
                });
    }

    @Test
    @DisplayName("factory produces independent ObjectFaker and ObjectGenerator instances")
    void factoryProducesInstances() {
        runner.run(context -> {
            RdgObjectFakerFactory factory = context.getBean(RdgObjectFakerFactory.class);
            var faker1 = factory.faker(SampleUser.class);
            var faker2 = factory.faker(SampleUser.class);
            assertNotSame(faker1, faker2);

            var gen1 = factory.generator(SampleUser.class);
            var gen2 = factory.generator(SampleUser.class);
            assertNotSame(gen1, gen2);

            // Verify generation works
            SampleUser user = gen1.generate();
            assertNotNull(user);
        });
    }

    @Test
    @DisplayName("user-provided GeneratorConfig bean overrides auto-configured one")
    void userOverridesConfig() {
        runner.withUserConfiguration(CustomConfigConfiguration.class).run(context -> {
            GeneratorConfig config = context.getBean(GeneratorConfig.class);
            // Verify the custom bean is the one injected (same instance)
            assertSame(config, context.getBean("customConfig"));
            // Only one GeneratorConfig bean should exist
            assertEquals(1, context.getBeansOfType(GeneratorConfig.class).size());
        });
    }

    @Test
    @DisplayName("language-only locale tag is supported")
    void languageOnlyLocale() {
        runner.withPropertyValues("rdg.locale=de").run(context -> {
            GeneratorConfig config = context.getBean(GeneratorConfig.class);
            assertEquals("de", config.getLocale().getLanguage());
        });
    }

    @Test
    @DisplayName("blank locale property keeps the default locale")
    void blankLocalePropertyKeepsDefault() {
        runner.withPropertyValues("rdg.locale=").run(context -> {
            GeneratorConfig config = context.getBean(GeneratorConfig.class);
            assertEquals(Locale.US, config.getLocale());
        });
    }

    @Test
    @DisplayName("invalid locale property fails fast")
    void invalidLocalePropertyFailsFast() {
        runner.withPropertyValues("rdg.locale=en--US").run(context -> {
            Throwable failure = context.getStartupFailure();
            assertNotNull(failure);
            assertTrue(hasMessage(failure, "Invalid rdg.locale"));
        });
    }

    @Test
    @DisplayName("generated configuration metadata covers all bindable properties and core defaults")
    void generatedMetadataMatchesCoreDefaults() throws IOException {
        Map<String, JsonNode> metadata = generatedMetadata();
        GeneratorConfig defaults = GeneratorConfig.defaults();

        assertEquals(
                Set.of(
                        "rdg.seed",
                        "rdg.locale",
                        "rdg.object-max-depth",
                        "rdg.object-null-probability",
                        "rdg.min-string-length",
                        "rdg.max-string-length",
                        "rdg.min-collection-size",
                        "rdg.max-collection-size",
                        "rdg.recipe",
                        "rdg.clock",
                        "rdg.clock-zone",
                        "rdg.payment-card-safety-policy",
                        "rdg.phone-number-safety-policy",
                        "rdg.national-id-safety-policy",
                        "rdg.banking-safety-policy",
                        "rdg.securities-identifier-safety-policy",
                        "rdg.crypto-address-safety-policy",
                        "rdg.business-tax-identifier-safety-policy",
                        "rdg.identity-document-safety-policy",
                        "rdg.network-safety-policy",
                        "rdg.object-construction-policy"),
                metadata.keySet());
        assertTrue(metadata.values().stream()
                .allMatch(property -> !property.path("description").asString().isBlank()));
        // The annotation processor writes the source type; the hand-written additional metadata has none.
        assertTrue(metadata.values().stream()
                .allMatch(property -> RdgProperties.class
                        .getName()
                        .equals(property.path("sourceType").asString())));

        assertEquals(
                defaults.getLocale().toLanguageTag(),
                metadata.get("rdg.locale").path("defaultValue").asString());
        assertEquals(
                defaults.getObjectMaxDepth(),
                metadata.get("rdg.object-max-depth").path("defaultValue").asInt());
        assertEquals(
                defaults.getObjectNullProbability(),
                metadata.get("rdg.object-null-probability").path("defaultValue").asDouble());
        assertEquals(
                defaults.getMinStringLength(),
                metadata.get("rdg.min-string-length").path("defaultValue").asInt());
        assertEquals(
                defaults.getMaxStringLength(),
                metadata.get("rdg.max-string-length").path("defaultValue").asInt());
        assertEquals(
                defaults.getMinCollectionSize(),
                metadata.get("rdg.min-collection-size").path("defaultValue").asInt());
        assertEquals(
                defaults.getMaxCollectionSize(),
                metadata.get("rdg.max-collection-size").path("defaultValue").asInt());
        assertEquals(
                defaults.getPaymentCardSafetyPolicy().name(),
                metadata.get("rdg.payment-card-safety-policy")
                        .path("defaultValue")
                        .asString());
        assertEquals(
                defaults.getPhoneNumberSafetyPolicy().name(),
                metadata.get("rdg.phone-number-safety-policy")
                        .path("defaultValue")
                        .asString());
        assertEquals(
                defaults.getNationalIdSafetyPolicy().name(),
                metadata.get("rdg.national-id-safety-policy")
                        .path("defaultValue")
                        .asString());
        assertEquals(
                defaults.getBankingSafetyPolicy().name(),
                metadata.get("rdg.banking-safety-policy").path("defaultValue").asString());
        assertEquals(
                defaults.getSecuritiesIdentifierSafetyPolicy().name(),
                metadata.get("rdg.securities-identifier-safety-policy")
                        .path("defaultValue")
                        .asString());
        assertEquals(
                defaults.getCryptoAddressSafetyPolicy().name(),
                metadata.get("rdg.crypto-address-safety-policy")
                        .path("defaultValue")
                        .asString());
        assertEquals(
                defaults.getBusinessTaxIdentifierSafetyPolicy().name(),
                metadata.get("rdg.business-tax-identifier-safety-policy")
                        .path("defaultValue")
                        .asString());
        assertEquals(
                defaults.getIdentityDocumentSafetyPolicy().name(),
                metadata.get("rdg.identity-document-safety-policy")
                        .path("defaultValue")
                        .asString());
        assertEquals(
                defaults.getNetworkSafetyPolicy().name(),
                metadata.get("rdg.network-safety-policy").path("defaultValue").asString());
        assertEquals(
                defaults.getObjectConstructionPolicy().name(),
                metadata.get("rdg.object-construction-policy")
                        .path("defaultValue")
                        .asString());
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    public static final class SampleUser {
        public String firstName;
        public String lastName;
        public int age;
    }

    @Test
    @DisplayName("user-provided RdgObjectFakerFactory bean overrides auto-configured one")
    void userOverridesObjectFakerFactory() {
        runner.withUserConfiguration(CustomFactoryConfiguration.class).run(context -> {
            assertNull(context.getStartupFailure());
            assertEquals(
                    Set.of("customFactory"),
                    context.getBeansOfType(RdgObjectFakerFactory.class).keySet());
        });
    }

    @Test
    @DisplayName("clock without clock-zone is in UTC, whatever the time zone of the JVM")
    void clockWithoutZoneIsUtc() {
        TimeZone previous = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tokyo"));
        try {
            runner.withPropertyValues("rdg.clock=2026-01-01T00:00:00Z").run(context -> {
                GeneratorConfig config = context.getBean(GeneratorConfig.class);
                assertEquals(ZoneId.of("UTC"), config.getClock().getZone());
                assertEquals(
                        Instant.parse("2026-01-01T00:00:00Z"), config.getClock().instant());
            });
        } finally {
            TimeZone.setDefault(previous);
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class CustomFactoryConfiguration {

        @Bean
        RdgObjectFakerFactory customFactory(GeneratorConfig config) {
            return new RdgObjectFakerFactory(config);
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class CustomConfigConfiguration {

        @Bean
        GeneratorConfig customConfig() {
            return GeneratorConfig.builder().seed(99L).build();
        }
    }

    private static boolean hasMessage(Throwable failure, String expected) {
        Throwable current = failure;
        while (current != null) {
            if (current.getMessage() != null && current.getMessage().contains(expected)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private static Map<String, JsonNode> generatedMetadata() throws IOException {
        Enumeration<URL> resources = RdgAutoConfigurationTest.class
                .getClassLoader()
                .getResources("META-INF/spring-configuration-metadata.json");
        Map<String, JsonNode> metadata = new HashMap<>();
        while (resources.hasMoreElements()) {
            URL resource = resources.nextElement();
            try (InputStream input = resource.openStream()) {
                mergeRdgProperties(input, metadata);
            }
        }
        // Only the generated metadata is read: it is what an IDE and Spring Boot's tooling use, and the
        // annotation processor has merged the hand-written additional metadata, with the defaults, into it.
        assertFalse(metadata.isEmpty(), "Spring configuration metadata must be generated with the starter");
        return metadata;
    }

    private static void mergeRdgProperties(InputStream input, Map<String, JsonNode> metadata) throws IOException {
        JsonNode properties = JsonMapper.shared().readTree(input).path("properties");
        for (JsonNode property : properties) {
            String name = property.path("name").asString();
            if (name.startsWith("rdg.")) {
                assertNull(metadata.put(name, property), "one metadata entry for " + name);
            }
        }
    }

    @Test
    @DisplayName("recipe property replays seed, locale, and profile")
    void recipePropertyReplaysConfiguration() {
        io.github.frikit.rdg.generator.GenerationRecipe recipe = GeneratorConfig.builder()
                .seed(24680L)
                .locale(Locale.CANADA_FRENCH)
                .generationProfile("spring-replay")
                .build()
                .getGenerationRecipe()
                .orElseThrow();
        String encoded = "base64:"
                + java.util.Base64.getUrlEncoder()
                        .withoutPadding()
                        .encodeToString(recipe.serialize().getBytes(java.nio.charset.StandardCharsets.UTF_8));

        runner.withPropertyValues("rdg.recipe=" + encoded).run(context -> {
            GeneratorConfig config = context.getBean(GeneratorConfig.class);
            assertEquals(24680L, config.getSeed().getAsLong());
            assertEquals(Locale.CANADA_FRENCH, config.getLocale());
            assertEquals("spring-replay", config.getGenerationProfile());
        });
    }

    @Test
    @DisplayName("recipe conflicts with seed and locale properties")
    void recipeConflictsWithSeedProperty() {
        runner.withPropertyValues("rdg.recipe=base64:xxx", "rdg.seed=1").run(context -> {
            assertNotNull(context.getStartupFailure());
            String message = rootMessage(context.getStartupFailure());
            assertTrue(
                    message.contains("Configure rdg.recipe or the individual rdg.* properties")
                            && message.contains("already defines rdg.seed"),
                    message);
        });
    }

    @Test
    @DisplayName("malformed recipe fails with an actionable message")
    void malformedRecipeFails() {
        runner.withPropertyValues("rdg.recipe=base64:not-a-recipe").run(context -> {
            assertNotNull(context.getStartupFailure());
            assertTrue(rootMessage(context.getStartupFailure()).contains("Invalid rdg.recipe"));
        });
    }

    @Test
    @DisplayName("a kRandom recipe fails with a message that names kRandom")
    void kRandomRecipeFails() {
        String kRandomRecipe = java.util.Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString("format=krandom-recipe\nrecipe-version=v2\nlibrary-version=4.1.0\n"
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        runner.withPropertyValues("rdg.recipe=base64:" + kRandomRecipe).run(context -> {
            assertNotNull(context.getStartupFailure());
            String message = rootMessage(context.getStartupFailure());
            assertTrue(
                    message.contains(
                                    "Invalid rdg.recipe: Unsupported format: krandom-recipe. kRandom wrote this recipe")
                            && message.contains("A krandom-recipe recipe replays only with the kRandom release that"
                                    + " its library-version line names."),
                    message);
        });
    }

    @Test
    @DisplayName("clock and clock-zone bind to a fixed clock")
    void clockPropertyBindsFixedClock() {
        runner.withPropertyValues("rdg.clock=2026-01-01T00:00:00Z", "rdg.clock-zone=Europe/Berlin")
                .run(context -> {
                    GeneratorConfig config = context.getBean(GeneratorConfig.class);
                    assertEquals(
                            java.time.Instant.parse("2026-01-01T00:00:00Z"),
                            config.getClock().instant());
                    assertEquals(
                            java.time.ZoneId.of("Europe/Berlin"),
                            config.getClock().getZone());
                });
    }

    @Test
    @DisplayName("clock-zone without clock fails fast")
    void clockZoneWithoutClockFails() {
        runner.withPropertyValues("rdg.clock-zone=Europe/Berlin").run(context -> {
            assertNotNull(context.getStartupFailure());
            assertTrue(rootMessage(context.getStartupFailure()).contains("rdg.clock-zone requires rdg.clock"));
        });
    }

    @Test
    @DisplayName("invalid clock instant fails with an actionable message")
    void invalidClockFails() {
        runner.withPropertyValues("rdg.clock=not-a-time").run(context -> {
            assertNotNull(context.getStartupFailure());
            assertTrue(rootMessage(context.getStartupFailure()).contains("Invalid rdg.clock"));
        });
    }

    @Test
    @DisplayName("safety and construction policies bind by relaxed enum name")
    void safetyAndConstructionPoliciesBind() {
        runner.withPropertyValues(
                        "rdg.banking-safety-policy=realistic-unclassified",
                        "rdg.national-id-safety-policy=realistic-unclassified",
                        "rdg.object-construction-policy="
                                + io.github.frikit.rdg.generator.object.ObjectConstructionPolicy.values()[0].name())
                .run(context -> {
                    GeneratorConfig config = context.getBean(GeneratorConfig.class);
                    assertEquals(
                            io.github.frikit.rdg.generator.finance.BankingSafetyPolicy.REALISTIC_UNCLASSIFIED,
                            config.getBankingSafetyPolicy());
                    assertEquals(
                            io.github.frikit.rdg.generator.user.nationalid.NationalIdSafetyPolicy
                                    .REALISTIC_UNCLASSIFIED,
                            config.getNationalIdSafetyPolicy());
                    assertEquals(
                            io.github.frikit.rdg.generator.object.ObjectConstructionPolicy.values()[0],
                            config.getObjectConstructionPolicy());
                });
    }

    private static String rootMessage(Throwable failure) {
        Throwable current = failure;
        StringBuilder all = new StringBuilder();
        while (current != null) {
            all.append(current.getMessage()).append(' ');
            current = current.getCause();
        }
        return all.toString();
    }
}
