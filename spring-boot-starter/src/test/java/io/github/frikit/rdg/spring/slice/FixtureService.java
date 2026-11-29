/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.spring.slice;

import io.github.frikit.rdg.spring.RdgObjectFakerFactory;
import org.springframework.stereotype.Service;

/** Application service a slice test opts into explicitly with {@code @Import}. */
@Service
public class FixtureService {

    private final RdgObjectFakerFactory factory;

    public FixtureService(RdgObjectFakerFactory factory) {
        this.factory = factory;
    }

    public RdgObjectFakerFactory factory() {
        return factory;
    }
}
