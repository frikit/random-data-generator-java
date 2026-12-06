/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package org.springframework.test.context.junit.jupiter;

import io.github.frikit.rdg.generator.GeneratorConfig;
import jakarta.inject.Inject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.junit.platform.commons.support.AnnotationSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.TestConstructor;

/**
 * Test stand-in with the name of Spring's extension. {@code RdgExtension} looks for an extension of this name
 * in the declarations of a test, creates one and asks it whether it supports a parameter, so this module's
 * tests need a class of that name. It supports what Spring's extension supports in the cases that these tests
 * use, and resolves a {@code GeneratorConfig} "bean" for them: a parameter annotated with {@code @Autowired},
 * {@code @Qualifier} or {@code @Value}, also through a composed annotation, and every parameter of a constructor
 * that carries {@code @Autowired} or {@code @Inject}, that belongs to a class under
 * {@code @TestConstructor(autowireMode = ALL)}, which an inner class takes from the class around it and a static
 * one does not, or that Spring's default autowire mode covers. The starter's tests run {@code RdgExtension}
 * beside Spring's own class.
 */
public class SpringExtension implements ParameterResolver {

    /** The bean that this stand-in gives for every parameter it supports. */
    public static final GeneratorConfig BEAN =
            GeneratorConfig.builder().seed(42L).build();

    /** The name of Spring's setting for the default autowire mode, read as a JUnit configuration parameter. */
    public static final String AUTOWIRE_MODE_PROPERTY = "spring.test.constructor.autowire.mode";

    /** Creates the stand-in, as JUnit and {@code RdgExtension} do. */
    public SpringExtension() {}

    @Override
    public boolean supportsParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
        Parameter parameter = parameterContext.getParameter();
        return AnnotationSupport.isAnnotated(parameter, Autowired.class)
                || AnnotationSupport.isAnnotated(parameter, Qualifier.class)
                || AnnotationSupport.isAnnotated(parameter, Value.class)
                || parameterContext.getDeclaringExecutable() instanceof Constructor<?> constructor
                        && autowires(constructor, extensionContext);
    }

    private static boolean autowires(Constructor<?> constructor, ExtensionContext extensionContext) {
        if (constructor.isAnnotationPresent(Autowired.class) || constructor.isAnnotationPresent(Inject.class)) {
            return true;
        }
        for (@Nullable Class<?> testClass = constructor.getDeclaringClass();
                testClass != null;
                testClass = Modifier.isStatic(testClass.getModifiers()) ? null : testClass.getEnclosingClass()) {
            TestConstructor testConstructor = testClass.getAnnotation(TestConstructor.class);
            if (testConstructor != null) {
                return testConstructor.autowireMode() == TestConstructor.AutowireMode.ALL;
            }
        }
        return extensionContext
                .getConfigurationParameter(AUTOWIRE_MODE_PROPERTY)
                .filter("all"::equalsIgnoreCase)
                .isPresent();
    }

    @Override
    public Object resolveParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
        return BEAN;
    }
}
