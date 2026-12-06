/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.spring;

import io.github.frikit.rdg.generator.GenerationRecipe;
import io.github.frikit.rdg.generator.GeneratorConfig;
import io.github.frikit.rdg.generator.provider.ProviderHub;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.IllformedLocaleException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * Auto-configuration for random-data-generator.
 *
 * <p>Registers a {@link GeneratorConfig}, {@link ProviderHub}, and
 * {@link RdgObjectFakerFactory} backed by {@code rdg.*} application properties.
 * All beans are {@code @ConditionalOnMissingBean} so users can override any of them.
 *
 * <p>Usage in {@code application.properties}:
 * <pre>
 *   rdg.seed=42
 *   rdg.locale=de-DE
 *   rdg.object-max-depth=3
 *   rdg.object-null-probability=0.1
 * </pre>
 *
 * <p>{@code rdg.recipe} is exclusive: the recipe already records the seed, locale, clock,
 * string and collection bounds, object settings, seeding settings, and safety and construction policies, so setting
 * any of those properties next to it fails startup instead of silently replaying a different
 * configuration. When the configuration is seed-owned, its effective recipe is logged at
 * {@code INFO} on startup, ready to be copied into {@code rdg.recipe}.
 */
@AutoConfiguration
@EnableConfigurationProperties(RdgProperties.class)
public class RdgAutoConfiguration {

    private static final Log LOGGER = LogFactory.getLog(RdgAutoConfiguration.class);

    /** Creates the auto-configuration. */
    public RdgAutoConfiguration() {}

    /**
     * Creates the generator configuration from the bound application properties.
     *
     * @param properties bound random-data-generator properties
     * @return the configured generator settings
     */
    @Bean
    @ConditionalOnMissingBean
    public GeneratorConfig generatorConfig(RdgProperties properties) {
        GeneratorConfig config =
                hasText(properties.getRecipe()) ? recipeConfig(properties) : propertiesConfig(properties);
        logEffectiveRecipe(config);
        return config;
    }

    /**
     * A recipe is a complete replay description: every other {@code rdg.*} generation
     * property maps onto a field it already records, so combining them would silently replay a
     * different configuration. Fail closed and name each conflicting property.
     */
    private static GeneratorConfig recipeConfig(RdgProperties properties) {
        List<String> conflicts = explicitlySetRecipeProperties(properties);
        if (!conflicts.isEmpty()) {
            throw new IllegalArgumentException(
                    "Configure rdg.recipe or the individual rdg.* properties, not both: the recipe already "
                            + "defines " + String.join(", ", conflicts));
        }
        return parseRecipe(properties.getRecipe()).toGeneratorConfig();
    }

    private static List<String> explicitlySetRecipeProperties(RdgProperties properties) {
        Map<String, Object> candidates = new LinkedHashMap<>();
        candidates.put("rdg.seed", properties.getSeed());
        candidates.put("rdg.locale", textOrNull(properties.getLocale()));
        candidates.put("rdg.clock", textOrNull(properties.getClock()));
        candidates.put("rdg.clock-zone", textOrNull(properties.getClockZone()));
        candidates.put("rdg.object-max-depth", properties.getObjectMaxDepth());
        candidates.put("rdg.object-null-probability", properties.getObjectNullProbability());
        candidates.put("rdg.min-string-length", properties.getMinStringLength());
        candidates.put("rdg.max-string-length", properties.getMaxStringLength());
        candidates.put("rdg.min-collection-size", properties.getMinCollectionSize());
        candidates.put("rdg.max-collection-size", properties.getMaxCollectionSize());
        candidates.put("rdg.payment-card-safety-policy", properties.getPaymentCardSafetyPolicy());
        candidates.put("rdg.phone-number-safety-policy", properties.getPhoneNumberSafetyPolicy());
        candidates.put("rdg.national-id-safety-policy", properties.getNationalIdSafetyPolicy());
        candidates.put("rdg.banking-safety-policy", properties.getBankingSafetyPolicy());
        candidates.put("rdg.securities-identifier-safety-policy", properties.getSecuritiesIdentifierSafetyPolicy());
        candidates.put("rdg.crypto-address-safety-policy", properties.getCryptoAddressSafetyPolicy());
        candidates.put("rdg.business-tax-identifier-safety-policy", properties.getBusinessTaxIdentifierSafetyPolicy());
        candidates.put("rdg.identity-document-safety-policy", properties.getIdentityDocumentSafetyPolicy());
        candidates.put("rdg.network-safety-policy", properties.getNetworkSafetyPolicy());
        candidates.put("rdg.object-construction-policy", properties.getObjectConstructionPolicy());
        List<String> set = new ArrayList<>();
        candidates.forEach((name, value) -> {
            if (value != null) {
                set.add(name);
            }
        });
        return set;
    }

    private static void logEffectiveRecipe(GeneratorConfig config) {
        if (!LOGGER.isInfoEnabled()) {
            return;
        }
        config.getGenerationRecipe().ifPresent(recipe -> {
            String serialized = recipe.serializeForDiagnostics();
            String encoded =
                    Base64.getUrlEncoder().withoutPadding().encodeToString(serialized.getBytes(StandardCharsets.UTF_8));
            LOGGER.info("random-data-generator: effective generation recipe (replay with rdg.recipe=base64:" + encoded
                    + "; without rdg.clock the recorded instant is the startup time):"
                    + System.lineSeparator() + serialized);
        });
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String textOrNull(String value) {
        return hasText(value) ? value : null;
    }

    private static GeneratorConfig propertiesConfig(RdgProperties properties) {
        GeneratorConfig defaults = GeneratorConfig.defaults();
        GeneratorConfig.Builder builder = GeneratorConfig.builder();
        if (properties.getSeed() != null) {
            builder.seed(properties.getSeed());
        }
        if (hasText(properties.getLocale())) {
            builder.locale(parseLocale(properties.getLocale()));
        }

        if (properties.getClock() != null && !properties.getClock().isBlank()) {
            builder.clock(parseClock(properties.getClock(), properties.getClockZone()));
        } else if (properties.getClockZone() != null
                && !properties.getClockZone().isBlank()) {
            throw new IllegalArgumentException("rdg.clock-zone requires rdg.clock to be set");
        }

        if (properties.getPaymentCardSafetyPolicy() != null) {
            builder.paymentCardSafetyPolicy(properties.getPaymentCardSafetyPolicy());
        }
        if (properties.getPhoneNumberSafetyPolicy() != null) {
            builder.phoneNumberSafetyPolicy(properties.getPhoneNumberSafetyPolicy());
        }
        if (properties.getNationalIdSafetyPolicy() != null) {
            builder.nationalIdSafetyPolicy(properties.getNationalIdSafetyPolicy());
        }
        if (properties.getBankingSafetyPolicy() != null) {
            builder.bankingSafetyPolicy(properties.getBankingSafetyPolicy());
        }
        if (properties.getSecuritiesIdentifierSafetyPolicy() != null) {
            builder.securitiesIdentifierSafetyPolicy(properties.getSecuritiesIdentifierSafetyPolicy());
        }
        if (properties.getCryptoAddressSafetyPolicy() != null) {
            builder.cryptoAddressSafetyPolicy(properties.getCryptoAddressSafetyPolicy());
        }
        if (properties.getBusinessTaxIdentifierSafetyPolicy() != null) {
            builder.businessTaxIdentifierSafetyPolicy(properties.getBusinessTaxIdentifierSafetyPolicy());
        }
        if (properties.getIdentityDocumentSafetyPolicy() != null) {
            builder.identityDocumentSafetyPolicy(properties.getIdentityDocumentSafetyPolicy());
        }
        if (properties.getNetworkSafetyPolicy() != null) {
            builder.networkSafetyPolicy(properties.getNetworkSafetyPolicy());
        }
        if (properties.getObjectConstructionPolicy() != null) {
            builder.objectConstructionPolicy(properties.getObjectConstructionPolicy());
        }

        if (properties.getObjectMaxDepth() != null) {
            value("rdg.object-max-depth", properties.getObjectMaxDepth(), builder::objectMaxDepth);
        }

        if (properties.getObjectNullProbability() != null) {
            value("rdg.object-null-probability", properties.getObjectNullProbability(), builder::objectNullProbability);
        }

        if (properties.getMinStringLength() != null || properties.getMaxStringLength() != null) {
            bounds(
                    "rdg.min-string-length",
                    properties.getMinStringLength(),
                    defaults.getMinStringLength(),
                    "rdg.max-string-length",
                    properties.getMaxStringLength(),
                    defaults.getMaxStringLength(),
                    builder::stringLength);
        }

        if (properties.getMinCollectionSize() != null || properties.getMaxCollectionSize() != null) {
            bounds(
                    "rdg.min-collection-size",
                    properties.getMinCollectionSize(),
                    defaults.getMinCollectionSize(),
                    "rdg.max-collection-size",
                    properties.getMaxCollectionSize(),
                    defaults.getMaxCollectionSize(),
                    builder::collectionSize);
        }

        return builder.build();
    }

    /** Sets one value, and names its property where the builder rejects it. */
    private static <T> void value(String property, T value, Consumer<T> setter) {
        try {
            setter.accept(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid " + property + "=" + value + ": " + e.getMessage(), e);
        }
    }

    /**
     * Sets a pair of bounds of which at least one is configured, with the default for the other. Where the
     * builder rejects the pair, the failure names both properties and both values and says which is a default,
     * because a bound that is valid alone can conflict with the default of the bound that is not set.
     */
    private static void bounds(
            String minProperty,
            Integer min,
            int defaultMin,
            String maxProperty,
            Integer max,
            int defaultMax,
            BiConsumer<Integer, Integer> setter) {
        try {
            setter.accept(min != null ? min : defaultMin, max != null ? max : defaultMax);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "Invalid " + bound(minProperty, min, defaultMin) + " and " + bound(maxProperty, max, defaultMax)
                            + ": " + e.getMessage(),
                    e);
        }
    }

    private static String bound(String property, Integer value, int defaultValue) {
        return value != null
                ? property + "=" + value
                : property + "=" + defaultValue + " (the default, as the property is not set)";
    }

    private static GenerationRecipe parseRecipe(String value) {
        try {
            String serialized = value.startsWith("base64:")
                    ? new String(
                            Base64.getUrlDecoder().decode(value.substring("base64:".length())), StandardCharsets.UTF_8)
                    : value.replace("\\n", "\n");
            return GenerationRecipe.parse(serialized);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Invalid rdg.recipe: " + e.getMessage(), e);
        }
    }

    private static Clock parseClock(String instant, String zone) {
        try {
            ZoneId zoneId = zone != null && !zone.isBlank() ? ZoneId.of(zone) : ZoneId.of("UTC");
            return Clock.fixed(java.time.Instant.parse(instant.trim()), zoneId);
        } catch (java.time.DateTimeException e) {
            throw new IllegalArgumentException("Invalid rdg.clock/rdg.clock-zone: " + e.getMessage(), e);
        }
    }

    private static Locale parseLocale(String tag) {
        String normalized = tag.trim().replace('_', '-');
        try {
            Locale locale = new Locale.Builder().setLanguageTag(normalized).build();
            if (locale.getLanguage().isBlank()) {
                throw new IllformedLocaleException("Locale language is required");
            }
            return locale;
        } catch (IllformedLocaleException e) {
            throw new IllegalArgumentException("Invalid rdg.locale: " + tag, e);
        }
    }

    /**
     * Creates the provider hub used by application code and applies every
     * {@link RdgProviderCustomizer} bean once, in order, before the hub is published.
     *
     * <p>Every {@code ProviderHub.get(...)} call asks the factory that is registered under the name for a
     * provider. A factory that builds a new provider from the configuration's root seed on every call, as
     * the one of the built-in {@code person.email} does, restarts the same sequence on each lookup when
     * {@code rdg.seed} or a recipe is set, and code that looks such a provider up for every value, such as
     * {@code providers.get("person.email", Generator.class).generate()} in a request handler, returns the
     * same value every time. Look a provider up once, keep it in a field, and call it for each value; the
     * kept provider gives the sequence of the seed. A factory that an {@link RdgProviderCustomizer} registers
     * decides this for itself: one that returns the same generator on every call, such as
     * {@code config -> existingGenerator}, continues that generator across lookups, with or without a seed.
     * The hub has no lookup that takes a stream name, so for a separate reproducible sequence per caller use
     * {@link RdgObjectFakerFactory}'s named streams.
     *
     * @param config      generator configuration
     * @param customizers provider registrations to apply
     * @return the configured provider hub
     */
    @Bean
    @ConditionalOnMissingBean
    public ProviderHub providerHub(GeneratorConfig config, ObjectProvider<RdgProviderCustomizer> customizers) {
        ProviderHub hub = new ProviderHub(config);
        customizers.orderedStream().forEach(customizer -> customizer.customize(hub));
        return hub;
    }

    /**
     * Creates the typed object-faker factory used by application code.
     *
     * @param config generator configuration
     * @return the configured object-faker factory
     */
    @Bean
    @ConditionalOnMissingBean
    public RdgObjectFakerFactory rdgObjectFakerFactory(GeneratorConfig config) {
        return new RdgObjectFakerFactory(config);
    }
}
