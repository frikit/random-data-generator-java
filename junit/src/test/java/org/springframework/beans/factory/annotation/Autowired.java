/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package org.springframework.beans.factory.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Test stand-in with the name of Spring's annotation. This module has no Spring dependency, so its tests of
 * the parameters that the extension leaves to Spring use a stand-in for Spring's extension, and that reads
 * annotations of these names. It has the retention and the targets that the tests use, and nothing else of
 * Spring's.
 */
@Target({ElementType.CONSTRUCTOR, ElementType.PARAMETER, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
public @interface Autowired {}
