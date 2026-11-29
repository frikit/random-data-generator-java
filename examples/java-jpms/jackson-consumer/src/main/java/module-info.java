/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
module io.github.frikit.rdg.examples.jpms.jackson {
    // Automatic modules do not declare their dependencies; Gradle needs the explicit
    // core requirement to place random-data-generator-core on the module path.
    requires io.github.frikit.rdg.jackson;
    requires io.github.frikit.rdg;
    requires tools.jackson.databind;
}
