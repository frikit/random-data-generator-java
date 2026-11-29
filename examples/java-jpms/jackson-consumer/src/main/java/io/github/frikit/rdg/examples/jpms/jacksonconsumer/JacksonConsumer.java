/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.examples.jpms.jacksonconsumer;

import io.github.frikit.rdg.jackson.RdgJackson;
import tools.jackson.databind.json.JsonMapper;

/** Named-module consumer proving the random-data-generator-jackson automatic module resolves and works. */
public final class JacksonConsumer {

    private JacksonConsumer() {}

    public static void main(String[] args) {
        JsonMapper mapper = RdgJackson.newJsonMapper();
        String json = mapper.writeValueAsString(java.util.Map.of("module", "random-data-generator-jackson"));
        if (!json.contains("random-data-generator-jackson")) {
            throw new IllegalStateException("Unexpected serialization output: " + json);
        }
        System.out.println("jackson named-module consumer OK: " + json);
    }
}
