/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.examples.jpms.junitconsumer;

import io.github.frikit.rdg.generator.GeneratorConfig;
import io.github.frikit.rdg.junit.RdgExtension;

/** Named-module consumer proving the random-data-generator-junit automatic module resolves and works. */
public final class JunitConsumer {

    private JunitConsumer() {}

    public static void main(String[] args) {
        RdgExtension extension = new RdgExtension();
        GeneratorConfig config = GeneratorConfig.builder().seed(42L).build();
        if (!"rdg.seed".equals(RdgExtension.REPORT_ENTRY_KEY)
                || config.getSeed().isEmpty()) {
            throw new IllegalStateException("Unexpected extension contract: " + extension);
        }
        System.out.println("junit named-module consumer OK: " + RdgExtension.RECIPE_REPORT_ENTRY_KEY);
    }
}
