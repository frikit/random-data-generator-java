/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package org.springframework.test.context.support;

import org.jspecify.annotations.Nullable;

/**
 * Test stand-in with the name and the method of Spring Test's interface, through which
 * {@link TestConstructorUtils} reads a JUnit configuration parameter.
 */
public interface PropertyProvider {

    /**
     * Returns the value of a property.
     *
     * @param name the property name
     * @return the value, or {@code null} when the property is not set
     */
    @Nullable String get(String name);
}
