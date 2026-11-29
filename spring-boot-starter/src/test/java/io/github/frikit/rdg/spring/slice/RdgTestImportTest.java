/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.spring.slice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import io.github.frikit.rdg.spring.RdgObjectFakerFactory;
import io.github.frikit.rdg.spring.RdgTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;

@RdgTest
@Import(FixtureService.class)
@DisplayName("@RdgTest with explicitly imported application beans")
class RdgTestImportTest {

    @Autowired
    ApplicationContext context;

    @Autowired
    FixtureService fixtureService;

    @Autowired
    RdgObjectFakerFactory factory;

    @Test
    @DisplayName("imports opted-in beans while other scanned components stay excluded")
    void importedBeansAreAvailable() {
        assertSame(factory, fixtureService.factory());
        assertEquals(0, context.getBeanNamesForType(ReportService.class).length);
    }
}
