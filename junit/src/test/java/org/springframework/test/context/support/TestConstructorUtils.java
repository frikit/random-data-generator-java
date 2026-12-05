/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package org.springframework.test.context.support;

import jakarta.inject.Inject;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Modifier;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestConstructor;

/**
 * Test stand-in with the name and the method of Spring Test's utility, which {@code RdgExtension} calls by
 * name when it is on the class path. It answers as Spring does for the cases that this module's tests use: a
 * constructor that carries {@code @Autowired} or {@code @Inject}, a class under {@code @TestConstructor}, which
 * an inner class takes from the class around it and a static one does not, and the default
 * {@code spring.test.constructor.autowire.mode}, read from the property provider. The starter's tests run the
 * extension against Spring's own class.
 */
public abstract class TestConstructorUtils {

    /** The name of Spring's property for the default autowire mode. */
    public static final String AUTOWIRE_MODE_PROPERTY = "spring.test.constructor.autowire.mode";

    private TestConstructorUtils() {}

    /**
     * Whether Spring autowires every parameter of this executable.
     *
     * @param executable a constructor or a method
     * @param fallbackPropertyProvider where the default autowire mode is read from
     * @return {@code true} for a constructor that Spring autowires
     */
    public static boolean isAutowirableConstructor(Executable executable, PropertyProvider fallbackPropertyProvider) {
        if (!(executable instanceof Constructor<?> constructor)) {
            return false;
        }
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
        return "all".equalsIgnoreCase(fallbackPropertyProvider.get(AUTOWIRE_MODE_PROPERTY));
    }
}
