/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package org.springframework.test.context.junit.jupiter;

import io.github.frikit.rdg.generator.GeneratorConfig;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.junit.platform.commons.support.AnnotationSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.support.TestConstructorUtils;

/**
 * Test stand-in with the name of Spring's extension, which {@code RdgExtension} looks for by name on a test
 * class. It resolves a {@code GeneratorConfig} "bean" for the parameters that Spring's extension supports: one
 * annotated with {@code @Autowired}, {@code @Qualifier} or {@code @Value}, also through a composed annotation,
 * and every parameter of a constructor that {@link TestConstructorUtils} says Spring autowires.
 */
public class SpringExtension implements ParameterResolver {

    /** The bean that this stand-in gives for every parameter it supports. */
    public static final GeneratorConfig BEAN =
            GeneratorConfig.builder().seed(42L).build();

    /** Creates the stand-in, as JUnit does for {@code @ExtendWith}. */
    public SpringExtension() {}

    @Override
    public boolean supportsParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
        return AnnotationSupport.isAnnotated(parameterContext.getParameter(), Autowired.class)
                || AnnotationSupport.isAnnotated(parameterContext.getParameter(), Qualifier.class)
                || AnnotationSupport.isAnnotated(parameterContext.getParameter(), Value.class)
                || TestConstructorUtils.isAutowirableConstructor(
                        parameterContext.getDeclaringExecutable(),
                        name -> extensionContext.getConfigurationParameter(name).orElse(null));
    }

    @Override
    public Object resolveParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
        return BEAN;
    }
}
