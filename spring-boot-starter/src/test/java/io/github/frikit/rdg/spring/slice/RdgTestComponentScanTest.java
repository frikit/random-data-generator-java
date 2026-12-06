/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.spring.slice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import io.github.frikit.rdg.generator.GeneratorConfig;
import io.github.frikit.rdg.spring.RdgAutoConfiguration;
import io.github.frikit.rdg.spring.RdgObjectFakerFactory;
import io.github.frikit.rdg.spring.RdgTest;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;

@RdgTest
@DisplayName("@RdgTest with a component-scanning application class")
class RdgTestComponentScanTest {

    @Autowired
    ApplicationContext context;

    @Autowired
    GeneratorConfig generatorConfig;

    @Autowired
    RdgObjectFakerFactory factory;

    @Test
    @DisplayName("excludes scanned application components that need full auto-configuration")
    void scannedApplicationComponentsAreExcluded() {
        assertEquals(0, context.getBeanNamesForType(ReportService.class).length);
        assertEquals(0, context.getBeanNamesForType(FixtureService.class).length);
        assertNotNull(generatorConfig);
        assertNotNull(factory.generator(SliceFixture.class).generate());
    }

    @Test
    @DisplayName("runs no auto-configuration that the application class enables, only the starter's")
    void applicationAutoConfigurationIsDisabled() {
        List<String> autoConfigurations = Arrays.stream(context.getBeanDefinitionNames())
                .filter(name -> name.endsWith("AutoConfiguration"))
                .toList();

        assertEquals(List.of(RdgAutoConfiguration.class.getName()), autoConfigurations);
    }

    public static class SliceFixture {
        public String name;
    }
}
