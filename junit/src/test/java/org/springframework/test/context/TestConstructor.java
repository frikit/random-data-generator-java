/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package org.springframework.test.context;

import java.lang.annotation.ElementType;
import java.lang.annotation.Inherited;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Test stand-in with the name and the {@code autowireMode} attribute of Spring's annotation.
 * {@code RdgExtension} recognises Spring's injection annotations by name, because this module has no Spring
 * dependency, so its tests need annotations of those names.
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Inherited
public @interface TestConstructor {

    /**
     * Whether Spring autowires every parameter of the test class constructor.
     *
     * @return the mode
     */
    AutowireMode autowireMode();

    /** The modes of Spring's annotation. */
    enum AutowireMode {
        /** Spring autowires every parameter of the constructor. */
        ALL,
        /** Spring autowires a constructor only when it is annotated. */
        ANNOTATED
    }
}
