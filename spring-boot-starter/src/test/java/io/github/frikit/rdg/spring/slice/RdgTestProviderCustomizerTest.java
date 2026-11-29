/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.spring.slice;

import static org.junit.jupiter.api.Assertions.assertEquals;

import io.github.frikit.rdg.generator.Generator;
import io.github.frikit.rdg.generator.provider.ProviderHub;
import io.github.frikit.rdg.spring.RdgProviderCustomizer;
import io.github.frikit.rdg.spring.RdgTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

@RdgTest
@DisplayName("@RdgTest with a provider customizer on a cached context")
class RdgTestProviderCustomizerTest {

    @TestConfiguration(proxyBeanMethods = false)
    static class Providers {

        @Bean
        RdgProviderCustomizer ticketNumbers() {
            return hub -> hub.register("test.ticket", config -> (Generator<String>) () -> "TICKET-1");
        }
    }

    @Autowired
    ProviderHub providerHub;

    @Test
    @DisplayName("the first test sees the provider registered once at startup")
    void firstTestUsesProvider() {
        assertEquals("TICKET-1", providerHub.get("test.ticket", Generator.class).generate());
    }

    @Test
    @DisplayName("later tests reuse the cached hub without registering again")
    void secondTestUsesProvider() {
        assertEquals("TICKET-1", providerHub.get("test.ticket", Generator.class).generate());
    }
}
