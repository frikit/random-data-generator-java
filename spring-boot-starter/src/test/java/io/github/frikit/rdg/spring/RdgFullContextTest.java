/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.frikit.rdg.generator.GeneratorConfig;
import io.github.frikit.rdg.generator.finance.BankingSafetyPolicy;
import io.github.frikit.rdg.generator.network.NetworkSafetyPolicy;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Locale;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(
        classes = RdgFullContextTest.FullContextConfiguration.class,
        properties = {
            "rdg.seed=24680",
            "rdg.locale=fr-FR",
            "rdg.object-max-depth=3",
            "rdg.object-null-probability=0.25",
            "rdg.min-string-length=7",
            "rdg.max-string-length=11",
            "rdg.min-collection-size=2",
            "rdg.max-collection-size=4",
            "rdg.clock=2026-01-01T00:00:00Z",
            "rdg.clock-zone=Europe/Paris",
            "rdg.banking-safety-policy=realistic-unclassified",
            "rdg.network-safety-policy=test-safe-reserved"
        })
@DisplayName("full Spring Boot context")
class RdgFullContextTest {

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class FullContextConfiguration {}

    @Autowired
    GeneratorConfig generatorConfig;

    @Test
    @DisplayName("binds the same GeneratorConfig contract as the random-data-generator test slice")
    void bindsConfiguredGeneratorContract() {
        assertEquals(24680L, generatorConfig.getSeed().getAsLong());
        assertEquals(Locale.FRANCE, generatorConfig.getLocale());
        assertEquals(3, generatorConfig.getObjectMaxDepth());
        assertEquals(0.25, generatorConfig.getObjectNullProbability());
        assertEquals(7, generatorConfig.getMinStringLength());
        assertEquals(11, generatorConfig.getMaxStringLength());
        assertEquals(2, generatorConfig.getMinCollectionSize());
        assertEquals(4, generatorConfig.getMaxCollectionSize());
        assertEquals(
                Instant.parse("2026-01-01T00:00:00Z"),
                generatorConfig.getClock().instant());
        assertEquals(ZoneId.of("Europe/Paris"), generatorConfig.getClock().getZone());
        assertEquals(BankingSafetyPolicy.REALISTIC_UNCLASSIFIED, generatorConfig.getBankingSafetyPolicy());
        assertEquals(NetworkSafetyPolicy.TEST_SAFE_RESERVED, generatorConfig.getNetworkSafetyPolicy());
    }
}
