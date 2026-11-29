/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.frikit.rdg.generator.BusinessTaxIdentifierSafetyPolicy;
import io.github.frikit.rdg.generator.GenerationRecipe;
import io.github.frikit.rdg.generator.GeneratorConfig;
import io.github.frikit.rdg.generator.finance.BankingSafetyPolicy;
import io.github.frikit.rdg.generator.finance.CryptoAddressSafetyPolicy;
import io.github.frikit.rdg.generator.finance.PaymentCardSafetyPolicy;
import io.github.frikit.rdg.generator.finance.SecuritiesIdentifierSafetyPolicy;
import io.github.frikit.rdg.generator.location.PhoneNumberSafetyPolicy;
import io.github.frikit.rdg.generator.network.NetworkSafetyPolicy;
import io.github.frikit.rdg.generator.object.ObjectConstructionPolicy;
import io.github.frikit.rdg.generator.user.IdentityDocumentSafetyPolicy;
import io.github.frikit.rdg.generator.user.nationalid.NationalIdSafetyPolicy;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class RdgRecipeExclusivityTest {

    private static final String RECIPE = encode(GeneratorConfig.builder()
            .seed(24680L)
            .locale(Locale.CANADA_FRENCH)
            .build()
            .getGenerationRecipe()
            .orElseThrow());

    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(RdgAutoConfiguration.class));

    static Stream<String> propertiesTheRecipeDefines() {
        return Stream.of(
                "rdg.seed=1",
                "rdg.locale=en-US",
                "rdg.clock=2026-01-01T00:00:00Z",
                "rdg.clock-zone=Europe/Berlin",
                "rdg.object-max-depth=3",
                "rdg.object-null-probability=0.1",
                "rdg.min-string-length=2",
                "rdg.max-string-length=9",
                "rdg.min-collection-size=1",
                "rdg.max-collection-size=3",
                "rdg.payment-card-safety-policy=" + PaymentCardSafetyPolicy.values()[0].name(),
                "rdg.phone-number-safety-policy=" + PhoneNumberSafetyPolicy.values()[0].name(),
                "rdg.national-id-safety-policy=" + NationalIdSafetyPolicy.values()[0].name(),
                "rdg.banking-safety-policy=" + BankingSafetyPolicy.values()[0].name(),
                "rdg.securities-identifier-safety-policy=" + SecuritiesIdentifierSafetyPolicy.values()[0].name(),
                "rdg.crypto-address-safety-policy=" + CryptoAddressSafetyPolicy.values()[0].name(),
                "rdg.business-tax-identifier-safety-policy=" + BusinessTaxIdentifierSafetyPolicy.values()[0].name(),
                "rdg.identity-document-safety-policy=" + IdentityDocumentSafetyPolicy.values()[0].name(),
                "rdg.network-safety-policy=" + NetworkSafetyPolicy.values()[0].name(),
                "rdg.object-construction-policy=" + ObjectConstructionPolicy.values()[0].name());
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("propertiesTheRecipeDefines")
    @DisplayName("rdg.recipe rejects an explicitly set property it already defines")
    void recipeRejectsConflictingProperty(String property) {
        String name = property.substring(0, property.indexOf('='));
        runner.withPropertyValues("rdg.recipe=" + RECIPE, property).run(context -> {
            Throwable failure = context.getStartupFailure();
            assertNotNull(failure, name + " must not silently override the recipe");
            String messages = messages(failure);
            assertTrue(messages.contains("rdg.recipe") && messages.contains(name), messages);
        });
    }

    @Test
    @DisplayName("rdg.recipe names every conflicting property at once")
    void recipeNamesAllConflicts() {
        runner.withPropertyValues("rdg.recipe=" + RECIPE, "rdg.seed=1", "rdg.clock=2026-01-01T00:00:00Z")
                .run(context -> {
                    String messages = messages(context.getStartupFailure());
                    assertTrue(messages.contains("rdg.seed") && messages.contains("rdg.clock"), messages);
                });
    }

    @Test
    @DisplayName("blank companion properties do not count as set")
    void blankPropertiesAreIgnored() {
        runner.withPropertyValues("rdg.recipe=" + RECIPE, "rdg.locale=", "rdg.clock=")
                .run(context -> {
                    GeneratorConfig config = context.getBean(GeneratorConfig.class);
                    assertEquals(24680L, config.getSeed().getAsLong());
                    assertEquals(Locale.CANADA_FRENCH, config.getLocale());
                });
    }

    @Test
    @DisplayName("rdg.recipe restores which unique fields were requested")
    void recipeRestoresRequestedUniqueFields() {
        GeneratorConfig original =
                GeneratorConfig.builder().seed(1L).objectUniqueField("code").build();
        String recipe = encode(original.getGenerationRecipe().orElseThrow());

        runner.withPropertyValues("rdg.recipe=" + recipe).run(context -> {
            GeneratorConfig config = context.getBean(GeneratorConfig.class);
            assertEquals(original.getObjectUniqueFieldNames(), config.getObjectUniqueFieldNames());
            assertEquals(Set.of("code"), config.getObjectRequestedUniqueFieldNames());
        });
        runner.withPropertyValues("rdg.recipe=" + RECIPE).run(context -> {
            GeneratorConfig config = context.getBean(GeneratorConfig.class);
            assertTrue(config.getObjectUniqueFieldNames().contains("email"));
            assertEquals(Set.of(), config.getObjectRequestedUniqueFieldNames());
        });
    }

    @Test
    @DisplayName("the effective recipe is logged at startup")
    void effectiveRecipeIsLogged(CapturedOutput output) {
        runner.withPropertyValues("rdg.seed=42", "rdg.clock=2026-01-01T00:00:00Z")
                .run(context -> {
                    assertNotNull(context.getBean(GeneratorConfig.class));
                    assertTrue(output.getAll().contains("rdg.recipe=base64:"), output.getAll());
                    assertTrue(output.getAll().contains("seed=42"), output.getAll());
                    assertTrue(output.getAll().contains("format=rdg-recipe"), output.getAll());
                });
    }

    @Test
    @DisplayName("an unseeded configuration logs no recipe")
    void unseededConfigurationLogsNoRecipe(CapturedOutput output) {
        runner.run(context -> {
            assertNotNull(context.getBean(GeneratorConfig.class));
            assertFalse(output.getAll().contains("format=rdg-recipe"), output.getAll());
        });
    }

    private static String encode(GenerationRecipe recipe) {
        return "base64:"
                + Base64.getUrlEncoder()
                        .withoutPadding()
                        .encodeToString(recipe.serialize().getBytes(StandardCharsets.UTF_8));
    }

    private static String messages(Throwable failure) {
        StringBuilder all = new StringBuilder();
        for (Throwable current = failure; current != null; current = current.getCause()) {
            all.append(current.getMessage()).append(' ');
        }
        return all.toString();
    }
}
