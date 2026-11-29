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
            builder.objectMaxDepth(properties.getObjectMaxDepth());
        }

        if (properties.getObjectNullProbability() != null) {
            builder.objectNullProbability(properties.getObjectNullProbability());
        }

        if (properties.getMinStringLength() != null || properties.getMaxStringLength() != null) {
            int min = properties.getMinStringLength() != null
                    ? properties.getMinStringLength()
                    : defaults.getMinStringLength();
            int max = properties.getMaxStringLength() != null
                    ? properties.getMaxStringLength()
                    : defaults.getMaxStringLength();
            builder.stringLength(min, max);
        }

        if (properties.getMinCollectionSize() != null || properties.getMaxCollectionSize() != null) {
            int min = properties.getMinCollectionSize() != null
                    ? properties.getMinCollectionSize()
                    : defaults.getMinCollectionSize();
            int max = properties.getMaxCollectionSize() != null
                    ? properties.getMaxCollectionSize()
                    : defaults.getMaxCollectionSize();
            builder.collectionSize(min, max);
        }

        return builder.build();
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
