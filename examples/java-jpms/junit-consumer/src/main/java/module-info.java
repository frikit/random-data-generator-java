/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
module io.github.frikit.rdg.examples.jpms.junit {
    // Automatic modules do not declare their dependencies; the consumer states the
    // core and JUnit API requirements explicitly.
    requires io.github.frikit.rdg.junit;
    requires io.github.frikit.rdg;
    requires org.junit.jupiter.api;
}
