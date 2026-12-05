/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.junit;

import io.github.frikit.rdg.generator.GenerationRecipe;
import io.github.frikit.rdg.generator.GeneratorConfig;
import io.github.frikit.rdg.generator.RandomDataGenerator;
import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Constructor;
import java.lang.reflect.Executable;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Parameter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.StringJoiner;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.DynamicTestInvocationContext;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.ExtensionConfigurationException;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ExtensionContext.Namespace;
import org.junit.jupiter.api.extension.InvocationInterceptor;
import org.junit.jupiter.api.extension.LifecycleMethodExecutionExceptionHandler;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.junit.jupiter.api.extension.ReflectiveInvocationContext;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.extension.TestWatcher;
import org.junit.platform.commons.support.AnnotationSupport;
import org.junit.platform.commons.support.ReflectionSupport;
import org.opentest4j.TestAbortedException;

/**
 * JUnit Jupiter extension that fixes the random-data-generator seed per test and reports it on failure.
 *
 * <p>Every test runs with a deterministic seed: either pinned via {@link RdgSeed} (method
 * level wins over class level, enclosing classes are searched for {@code @Nested} tests) or a
 * random per-test seed when unpinned. The seed is injectable as a {@link RandomDataGenerator} session, a
 * {@link GeneratorConfig} or a {@link GeneratorConfig.Builder} test parameter, all pre-seeded with
 * the test's seed.
 *
 * <p><b>Parameters.</b> The extension resolves a parameter of one of those three types unless Spring or
 * JUnit supplies it, because JUnit fails a parameter that two resolvers support. It leaves to JUnit a
 * parameter that takes an argument of a {@code @ParameterizedTest} or of the constructor of a
 * {@code @ParameterizedClass}, and one that carries {@code @AggregateWith}. The parameters beside those still
 * come from the extension, so a test can take an application's {@code @Autowired GeneratorConfig} and its own
 * seeded {@code RandomDataGenerator}.
 *
 * <p>It leaves a parameter to Spring exactly when both hold: Spring's {@code SpringExtension}, or a subclass
 * of it, is registered for the call of the parameter's constructor or method in one of the ways listed below,
 * and that registered extension's own {@code supportsParameter} accepts the parameter. For Spring's class that
 * is Spring's rule in the version on the class path, such as a parameter with {@code @Autowired},
 * {@code @Qualifier}, {@code @Value} or a bean override like {@code @MockitoBean}, and every parameter of a
 * constructor that Spring autowires because of {@code @Autowired} or {@code @Inject} on it,
 * {@code @TestConstructor(autowireMode = ALL)} or the {@code spring.test.constructor.autowire.mode=all}
 * setting; a subclass that overrides the method is asked itself. Everywhere else nobody else resolves the
 * parameter, so the extension resolves it whatever annotations it carries. The registrations that the
 * extension reads from the test:
 *
 * <ul>
 *   <li>{@code @ExtendWith} on the test class, directly, on a composed annotation such as
 *       {@code @SpringBootTest}, on a superclass or an interface, or on a class that a {@code @Nested} class
 *       inherits extensions from, and {@code @ExtendWith} on the test method. A new instance of the declared
 *       class is asked.</li>
 *   <li>A static {@code @RegisterExtension} field, whatever its declared type. The value of the field is
 *       asked.</li>
 *   <li>An instance {@code @RegisterExtension} field, where JUnit has registered it. JUnit registers it after
 *       creating the instance that holds it, in the extensions of what it created that instance for: a test, or
 *       a class whose instance it creates before its tests under {@code @TestInstance(PER_CLASS)}. So the field
 *       takes part
 *       <ul>
 *         <li>in every method that runs with that instance or with an instance of a {@code @Nested} class
 *             inside it;</li>
 *         <li>in the static {@code @BeforeAll} and {@code @AfterAll} methods and static factories of a
 *             {@code PER_CLASS} class that is the field's class or is nested inside it, and in the constructors
 *             of the classes nested inside such a class;</li>
 *         <li>in the constructor of a class nested inside the field's class when JUnit constructs it for one of
 *             that nested class's own tests, or before its tests under {@code PER_CLASS}.</li>
 *       </ul>
 *       It takes no part in the constructor of its own class, in a static method that runs before the instance
 *       exists, as under the default lifecycle, or in the constructor of an instance that JUnit creates around
 *       the instance of a test nested deeper while the field's class has the default lifecycle. The value of the
 *       field is asked, except while no instance that holds it is in reach, which is the constructor of a nested
 *       class whose outer instance JUnit created for this test or class: there a new instance of the declared
 *       type of the field is asked, or of Spring's own class when that type is abstract or has no constructor
 *       without parameters.</li>
 * </ul>
 *
 * <p>A constructor has the registrations of its own class and of the classes around it, and those of the test
 * method when JUnit constructs the instance of that test's class under the default lifecycle. JUnit constructs
 * the instance around a {@code @Nested} test with the extensions of that instance's class, so a registration
 * on a nested class or its methods has no part in the constructor of the class around it.
 *
 * <p>Some cases are out of the extension's sight and fail as a parameter of two resolvers when Spring
 * supports the parameter too: a {@code SpringExtension} that is registered through the service loader or with
 * {@code @ExtendWith} on a field or a parameter; an instance field of a declared type that is not Spring's
 * extension, such as {@code Extension}, for the constructor of a nested class; and a
 * {@code @BeforeParameterizedClassInvocation} or {@code @AfterParameterizedClassInvocation} method that takes
 * an argument of its parameterized class of one of the three types. A subclass in an instance field whose value
 * decides otherwise than a new instance of its declared type is asked wrongly for the constructor of a nested
 * class. Declare Spring's extension in one of the ways above, and read that argument from the field or the
 * constructor of the class instead.
 *
 * <p><b>Scopes.</b> Test-method parameters and test-class constructor parameters (under the
 * default {@code PER_METHOD} lifecycle) share the test method's configuration. Parameters of
 * {@code @BeforeAll}/{@code @AfterAll} methods, constructor parameters under
 * {@code @TestInstance(PER_CLASS)}, parameters of {@code @MethodSource} factory methods, and
 * parameters of {@code @BeforeParameterizedClassInvocation}/{@code @AfterParameterizedClassInvocation}
 * methods are resolved against the test class instead: they receive one class-scoped configuration
 * seeded from the class-level {@link RdgSeed} (or a random seed), shared by those class-level
 * methods and independent of every test method's seed. A {@code @ParameterizedTest} therefore
 * keeps its method-level {@code @RdgSeed} for its invocations, not for its factory. A
 * class-scoped configuration never leaks into a test method, so a method-level
 * {@code @RdgSeed} always applies to the test. When a test fails, the class-scoped seeds of its
 * enclosing classes are reported next to the test's own seed, and the printed replay commands
 * restore them.
 *
 * <p><b>Sessions.</b> A {@link RandomDataGenerator} session is built from the configuration above when first
 * injected. Every {@code RandomDataGenerator} parameter of one test (its constructor, {@code @BeforeEach}, test
 * method and {@code @AfterEach}) is the same instance, so the streams continue from one method to
 * the next. Each test, repetition and parameterized invocation has a session of its own, so tests
 * running concurrently do not share one. The class-level session of {@code @BeforeAll},
 * {@code @AfterAll}, {@code PER_CLASS} constructors and the factory of a {@code @ParameterizedClass}
 * is a separate instance that tests neither reuse nor advance; a class-level {@link RdgSeed}
 * gives it the seed of those tests, so their sessions then repeat its values. The factory of a
 * {@code @ParameterizedTest}, and the invocation callbacks of one {@code @ParameterizedClass}
 * invocation, have a session of their own built from the class-scoped configuration: it starts the
 * class-level streams again and leaves the class-level session where it was.
 *
 * <p><b>Configuration.</b> The {@code rdg.junit.*} settings below are read as JUnit Platform
 * configuration parameters, so a launcher configuration parameter, a JVM system property of the
 * test JVM, or an entry in {@code junit-platform.properties} all work; the matching
 * {@code RDG_JUNIT_*} environment variable is consulted only when no configuration parameter
 * is present. Environment variables are the portable way to reach a forked test JVM from Gradle,
 * because {@code ./gradlew test -Dname=value} sets a property on the Gradle JVM only.
 *
 * <ul>
 *   <li>{@code rdg.junit.snapshot-clock=true} ({@code RDG_JUNIT_SNAPSHOT_CLOCK}) captures
 *       one fixed clock per configuration before parameter injection, so generation and failure
 *       diagnostics use the same instant. The default remains a live clock; the failure recipe then
 *       records the instant at which the failure was reported, which the failure output states.</li>
 *   <li>{@code rdg.junit.recipe=base64:<serialized recipe>} ({@code RDG_JUNIT_RECIPE}) or
 *       {@code rdg.junit.seed=<numeric seed>} ({@code RDG_JUNIT_SEED}) replay a run without
 *       editing its source. A recipe takes the same form as {@link GenerationRecipe#serialize()},
 *       encoded with URL-safe Base64 without padding; literal recipes with {@code \n} line
 *       separators are also accepted. Replay overrides take precedence over {@link RdgSeed} and
 *       apply to test-method and class-scoped configurations alike; configuring both a recipe and a
 *       seed is an error.</li>
 *   <li>{@code rdg.junit.class-recipe=<test class>=base64:<recipe>,...}
 *       ({@code RDG_JUNIT_CLASS_RECIPE}) replays class-scoped configurations: each entry names a
 *       test class by its canonical name and gives the recipe of that class's class-scoped
 *       configuration. A listed class ignores the other overrides and {@link RdgSeed} for its
 *       class-scoped configuration; test methods and unlisted classes are unaffected.</li>
 *   <li>{@code rdg.junit.redact-invocation-names} ({@code RDG_JUNIT_REDACT_INVOCATION_NAMES}):
 *       by default, or when {@code true}, the failure line names an invocation of a test template,
 *       such as a {@code @ParameterizedTest} or {@code @RepeatedTest}, by its template's display
 *       name and invocation index, as in {@code 'rejects(String) [2]'}, rather than by its own
 *       display name, which JUnit formats from the arguments, and a dynamic test by the display name of its
 *       {@code @TestFactory} method and its position, because the test chooses its display name.
 *       {@code false} quotes the display name; other values are rejected.</li>
 * </ul>
 *
 * <p>A replay that cannot reproduce the arguments of a {@code @MethodSource} factory says so on
 * {@code System.err}: a {@code rdg.junit.recipe} override applied to a class-scoped
 * configuration that {@code rdg.junit.class-recipe} does not list, and a {@link RdgSeed}
 * on a {@code @ParameterizedTest} whose factory takes an unpinned class-scoped configuration.
 *
 * <p>Customizations to an injected builder are not tracked by the extension; report the actual
 * customized configuration's recipe yourself.
 *
 * <p>When a test fails, the seed is published as a JUnit report entry under the
 * {@value #REPORT_ENTRY_KEY} key and a safe portable recipe under {@value #RECIPE_REPORT_ENTRY_KEY}.
 * Both are printed to {@code System.err} with a reproduction hint, the source of the recorded
 * clock instant, and copyable Gradle and Maven replay commands, so a failing unpinned run can be
 * replayed either by one of those commands or by annotating the test with
 * {@code @RdgSeed(<reported seed>L)}. When the {@code @MethodSource} factory of a failing
 * invocation took an unpinned class-scoped configuration, the hint also names that class's seed,
 * so that annotating the class as well reproduces the factory's arguments.
 *
 * <p><b>Replay commands.</b> The two printed commands are written for {@code sh}, {@code bash} and
 * {@code zsh}, which the failure output says; in another shell, set the same environment variables and
 * properties in its syntax. A command replays the failing run where it is pasted: when the
 * environment of that run has {@code RDG_JUNIT_SEED}, which is an error beside the recipe of the command, the
 * command starts with {@code env -u RDG_JUNIT_SEED} and so runs without it. A seed from
 * {@code rdg.junit.seed} is a configuration parameter, which no command line can remove, so the failure output
 * names that setting as the one to remove before a replay. A run with both has both: the configured seed
 * took precedence, and without it the variable would be the seed beside the recipe.
 *
 * <p><b>Failures outside a test.</b> JUnit reports some failures for a container instead of a test, and the
 * extension reports the seed of those in the same form, once each:
 *
 * <ul>
 *   <li>A failing {@code @BeforeAll} or {@code @AfterAll} method and a failing {@code PER_CLASS}
 *       constructor report the class-scoped seed of their class. Their replay commands carry the class
 *       recipes alone, so the tests of the replay keep the seeds they would have had.</li>
 *   <li>A failing {@code @TestFactory} method, a failing constructor, {@code @BeforeEach} or
 *       {@code @AfterEach} method of one, and a dynamic test that throws report the seed of the
 *       {@code @TestFactory} method. A dynamic test is named by that method and its position, as in
 *       {@code 'generated(RandomDataGenerator) [2]'}, and inside dynamic containers by the position of each,
 *       as in {@code [2.1]}.</li>
 * </ul>
 *
 * <p>Except for a dynamic test, only a failure is reported. JUnit shows an extension that a dynamic test threw
 * and never how it ended, so the report of one says {@code threw an exception with seed} where the others say
 * {@code failed with seed}, and it is printed also in the one case where the test then passes: the
 * {@code InvocationInterceptor} of an extension that is registered before this one consumes the exception.
 * A dynamic test that is aborted reports nothing, also when the interceptor of an extension registered before
 * this one turns the abort into a failure.
 *
 * <p>An aborted method, such as one with a failed assumption, reports nothing,
 * and neither does an exception of a class-level method or of a {@code @BeforeEach} method that another
 * {@code LifecycleMethodExecutionExceptionHandler} consumes or turns into an abort: the extension reports
 * these when JUnit closes the class or the {@code @TestFactory} method, and only if that failed. So an abort
 * of a class-level method, a {@code PER_CLASS} constructor, a {@code @TestFactory} method or one of its
 * lifecycle methods that another extension turns into a failure is reported as that failure. The report
 * names the method whose exception the failure is or holds, as a cause or a suppressed exception; an abort
 * names its method only as the failure or a cause of it. A class that
 * fails with another exception after one of its methods threw, for example in the callback of another
 * extension after a handler recovered from its {@code @BeforeAll} method, is reported as the class, as in
 * {@code 'OrderServiceTest' failed with class-scoped seed 42}, because nothing ties the failure to that
 * method. A class whose methods threw nothing that the extension saw reports nothing.
 *
 * <p>Four failures stay unreported, because nothing shows them to an extension: a {@code @MethodSource}
 * factory, whether it throws or its stream fails later, which JUnit does not tell apart from a factory that
 * was aborted or gave no arguments; a {@code @TestFactory} method whose stream of dynamic tests fails while
 * JUnit reads it; the factory of a {@code @ParameterizedClass}; and its
 * {@code @BeforeParameterizedClassInvocation} and {@code @AfterParameterizedClassInvocation} methods. Where
 * such code must replay, pin its class with {@link RdgSeed} or set {@code rdg.junit.seed}.
 *
 * <p><b>Usage</b>
 * <pre>{@code
 *   @ExtendWith(RdgExtension.class)
 *   class OrderServiceTest {
 *
 *       @Test
 *       void totalsAreNonNegative(GeneratorConfig config) {
 *           Order order = Generators.ofObject(Order.class, config).generate();
 *           assertTrue(service.total(order).signum() >= 0);
 *           // on failure: "random-data-generator: test 'totalsAreNonNegative(GeneratorConfig)' failed with
 *           //              seed 1234567890. Annotate it with @RdgSeed(1234567890L) ..."
 *       }
 *   }
 * }</pre>
 *
 * <p>The extension composes with the Spring Boot starter's {@code @RdgTest} slice: JUnit
 * extensions stack, so a Spring test can keep its auto-configured beans and still receive a
 * seeded {@code GeneratorConfig} parameter from this extension.
 *
 * @see RdgSeed
 */
public final class RdgExtension
        implements BeforeEachCallback,
                ParameterResolver,
                TestWatcher,
                LifecycleMethodExecutionExceptionHandler,
                InvocationInterceptor {

    /** Key under which the failing test's seed is published as a JUnit report entry. */
    public static final String REPORT_ENTRY_KEY = "rdg.seed";

    /** Key under which the failing test's safe portable replay recipe is published. */
    public static final String RECIPE_REPORT_ENTRY_KEY = "rdg.recipe";

    private static final Namespace NAMESPACE = Namespace.create(RdgExtension.class);
    private static final Random UNPINNED_SEEDS = new Random();
    private static final String REPLAY_RECIPE_PROPERTY = "rdg.junit.recipe";
    private static final String REPLAY_RECIPE_ENVIRONMENT = "RDG_JUNIT_RECIPE";
    private static final String REPLAY_SEED_PROPERTY = "rdg.junit.seed";
    private static final String REPLAY_SEED_ENVIRONMENT = "RDG_JUNIT_SEED";
    private static final String CLASS_REPLAY_RECIPE_PROPERTY = "rdg.junit.class-recipe";
    private static final String CLASS_REPLAY_RECIPE_ENVIRONMENT = "RDG_JUNIT_CLASS_RECIPE";
    private static final String SNAPSHOT_CLOCK_PROPERTY = "rdg.junit.snapshot-clock";
    private static final String SNAPSHOT_CLOCK_ENVIRONMENT = "RDG_JUNIT_SNAPSHOT_CLOCK";
    private static final String REDACT_INVOCATION_NAMES_PROPERTY = "rdg.junit.redact-invocation-names";
    private static final String REDACT_INVOCATION_NAMES_ENVIRONMENT = "RDG_JUNIT_REDACT_INVOCATION_NAMES";
    private static final String CLASS_SCOPED_PARAMETERS =
            "(@BeforeAll/@AfterAll, PER_CLASS constructor and @MethodSource factory parameters)";
    /** Spring's JUnit extension, the other resolver of a parameter in a test that runs with Spring. */
    private static final String SPRING_EXTENSION = "org.springframework.test.context.junit.jupiter.SpringExtension";

    /** JUnit's record of the parameters and the arguments of one parameterized invocation. */
    private static final String PARAMETER_INFO = "org.junit.jupiter.params.ParameterInfo";

    private static final String PARAMETER_DECLARATION = "org.junit.jupiter.params.support.ParameterDeclaration";
    /** The annotation with which JUnit builds one parameter from the arguments of a parameterized invocation. */
    private static final String AGGREGATE_WITH = "org.junit.jupiter.params.aggregator.AggregateWith";

    /**
     * Starts a replay command without {@code RDG_JUNIT_SEED}: {@code env -u} removes a variable from the
     * environment of the command it runs, in GNU, BSD, macOS and BusyBox alike.
     */
    private static final String CLEAR_SEED_ENVIRONMENT = "env -u " + REPLAY_SEED_ENVIRONMENT + " ";

    private static final String REPLAY_COMMAND_SHELLS =
            "random-data-generator: the replay commands are written for sh, bash and zsh; in PowerShell or cmd.exe,"
                    + " set the same environment variables and properties in that shell's syntax.";
    private static final String SEED_PROPERTY_BESIDE_RECIPE = "random-data-generator: this run took its seed from "
            + REPLAY_SEED_PROPERTY + ", and a replay recipe beside a seed is a configuration error. Remove "
            + REPLAY_SEED_PROPERTY + ", which is a JUnit configuration parameter, a system property of the test JVM or"
            + " an entry of junit-platform.properties, before you run a replay command.";
    /** One unique ID segment of a dynamic container or test, whose index is its position among its siblings. */
    private static final Pattern DYNAMIC_SEGMENT = Pattern.compile("/\\[dynamic-(?:container|test):#(\\d+)]");

    private final Function<String, @Nullable String> environment;

    /** Creates the extension. */
    public RdgExtension() {
        this(System::getenv);
    }

    /** Creates the extension with an explicit environment-variable lookup (for tests). */
    RdgExtension(Function<String, @Nullable String> environment) {
        this.environment = Objects.requireNonNull(environment, "environment must not be null");
    }

    /** Where the clock instant recorded in a failure recipe comes from. */
    private enum ClockSource {
        /** A live clock: the recipe records the instant at which the failure was reported. */
        LIVE,
        /** {@code rdg.junit.snapshot-clock=true}: generation used the recorded instant. */
        SNAPSHOT,
        /** A replay recipe: the clock was fixed by the recipe. */
        RECIPE
    }

    /**
     * Resolved configuration for one extension context, whether its source is explicit, the name of the
     * seed override that gave its seed ({@code rdg.junit.seed} or {@code RDG_JUNIT_SEED}), if one did, whether
     * the environment has {@code RDG_JUNIT_SEED}, also where a configured {@code rdg.junit.seed} took
     * precedence over it, and whether its failure line names an invocation of a test template without its
     * display name.
     */
    private record SeedInfo(
            GeneratorConfig config,
            boolean pinned,
            ClockSource clockSource,
            @Nullable String seedOverride,
            boolean environmentSeed,
            boolean redactInvocationNames) {

        private SeedInfo(GeneratorConfig config, boolean pinned, ClockSource clockSource) {
            this(config, pinned, clockSource, null, false, false);
        }

        private long seed() {
            return config.getSeed().orElseThrow();
        }

        private GenerationRecipe recipe() {
            return config.getGenerationRecipe()
                    .orElseThrow(() -> new IllegalStateException("test replay configuration has no recipe"));
        }
    }

    /**
     * Store key bound to exactly one extension context. Stores are hierarchical, so a key shared
     * by every context would let a test method silently reuse a configuration that an enclosing
     * class context created for {@code @BeforeAll} or constructor injection.
     */
    private record ContextKey(String uniqueId) {}

    /** Store key of the session of exactly one extension context, for the reason given on {@link ContextKey}. */
    private record SessionKey(String uniqueId) {}

    /** Store key marking that the factory of one parameterized test has been warned about. */
    private record FactoryWarningKey(String uniqueId) {}

    /** Store key marking that the factory of one parameterized test resolved a parameter of this extension. */
    private record FactoryKey(String uniqueId) {}

    /** Store key of the {@link ObservedFailures} of one extension context. */
    private record FailureKey(String uniqueId) {}

    /**
     * An exception that the extension saw, with the report to make if its context failed with it, and the
     * report of the context alone, which names nothing that threw. Each report takes the exception that the
     * context failed with.
     */
    private record ObservedFailure(Throwable thrown, Consumer<Throwable> report, Consumer<Throwable> contextReport) {}

    /**
     * The exceptions that the extension saw at class level or in a {@code @TestFactory} method, kept in the
     * store of their context until JUnit closes that context. An exception that the extension sees is not yet
     * a failure: a handler that JUnit calls after it can consume the exception, turn it into an abort or throw
     * another one, and the context can fail later with an exception of other code. The context holds what
     * remained when it closes, and one report is made only for a failure that remained. It is the report of
     * the exception that the failure is or holds, as a cause or as a suppressed exception at any depth. A
     * failure that holds none of the exceptions seen cannot be put down to the code that threw them, so it is
     * reported for the context, which took generated data and failed, and names no method. An abort is
     * observed too: a handler can turn it into a failure, and only the outcome of the context says whether it
     * failed.
     *
     * <p>JUnit closes a store value that is {@code AutoCloseable} unless
     * {@code junit.jupiter.extensions.store.close.autocloseable.enabled} is {@code false}, and then closes only
     * its older, deprecated {@code CloseableResource}. The value is both, so that the report does not depend on
     * that setting, and JUnit closes it once in either case.
     */
    @SuppressWarnings("deprecation")
    private static final class ObservedFailures implements AutoCloseable, ExtensionContext.Store.CloseableResource {

        private final ExtensionContext context;
        private final List<ObservedFailure> seen = new CopyOnWriteArrayList<>();

        private ObservedFailures(ExtensionContext context) {
            this.context = context;
        }

        @Override
        public void close() {
            context.getExecutionException()
                    .filter(outcome -> !(outcome instanceof TestAbortedException))
                    .ifPresent(outcome -> seenIn(outcome)
                            .map(ObservedFailure::report)
                            .orElse(seen.get(0).contextReport())
                            .accept(outcome));
        }

        /**
         * Finds the first exception seen among the failure, its causes and its suppressed exceptions, the
         * failure itself first: JUnit adds a later exception of a context to the first as suppressed. An abort
         * counts only as the failure or a cause of it, as when a handler wraps it in a failure: JUnit keeps an
         * abort that a later failure follows as a suppressed exception of that failure, which the abort did not
         * cause.
         */
        private Optional<ObservedFailure> seenIn(Throwable outcome) {
            Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<>());
            Set<Throwable> suppressed = Collections.newSetFromMap(new IdentityHashMap<>());
            Deque<Throwable> pending = new ArrayDeque<>();
            pending.add(outcome);
            while (!pending.isEmpty()) {
                Throwable current = pending.remove();
                // An exception can be its own cause at some depth.
                if (!visited.add(current)) {
                    continue;
                }
                boolean underSuppressed = suppressed.contains(current);
                for (ObservedFailure failure : seen) {
                    if (failure.thrown() == current && !(underSuppressed && current instanceof TestAbortedException)) {
                        return Optional.of(failure);
                    }
                }
                if (current.getCause() != null) {
                    pending.add(current.getCause());
                    if (underSuppressed) {
                        suppressed.add(current.getCause());
                    }
                }
                for (Throwable added : current.getSuppressed()) {
                    pending.add(added);
                    suppressed.add(added);
                }
            }
            return Optional.empty();
        }
    }

    private record ConfiguredValue(String value, String source) {}

    /** The class-scoped configuration of one enclosing test class. */
    private record ClassScope(Class<?> testClass, SeedInfo info) {}

    /**
     * Resolves constructor parameters against the test method, so constructor-injected
     * configurations share the test method's seed. Under {@code PER_CLASS} JUnit still supplies the
     * class context, which then receives the class-scoped configuration.
     */
    @Override
    public ExtensionContextScope getTestInstantiationExtensionContextScope(ExtensionContext rootContext) {
        return ExtensionContextScope.TEST_METHOD;
    }

    @Override
    public void beforeEach(ExtensionContext context) {
        seedInfo(context);
    }

    @Override
    public boolean supportsParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
        Class<?> type = parameterContext.getParameter().getType();
        return (type == RandomDataGenerator.class
                        || type == GeneratorConfig.class
                        || type == GeneratorConfig.Builder.class)
                && !resolvedBySpring(parameterContext, extensionContext)
                && !suppliedByArguments(parameterContext.getParameter(), extensionContext);
    }

    /**
     * Whether JUnit supplies this parameter from the arguments of a parameterized test or class, so that it is
     * not this extension's: JUnit fails a parameter that two resolvers support. JUnit supplies a parameter of a
     * {@code @ParameterizedTest} method or of the constructor of a {@code @ParameterizedClass} whose index is
     * below the number of arguments of the invocation, and one that carries {@code @AggregateWith}. The
     * invocation's {@code ParameterInfo} holds both; it is read by name, because this module does not depend
     * on {@code junit-jupiter-params}, and a test run without that module has no such parameter.
     */
    private static boolean suppliedByArguments(Parameter parameter, ExtensionContext extensionContext) {
        return ReflectionSupport.tryToLoadClass(AGGREGATE_WITH)
                        .toOptional()
                        .filter(aggregateWith ->
                                AnnotationSupport.isAnnotated(parameter, aggregateWith.asSubclass(Annotation.class)))
                        .isPresent()
                || ReflectionSupport.tryToLoadClass(PARAMETER_INFO)
                        .toOptional()
                        .filter(infoType -> suppliedByArguments(infoType, parameter, extensionContext))
                        .isPresent();
    }

    private static boolean suppliedByArguments(Class<?> infoType, Parameter parameter, ExtensionContext context) {
        Method get = method(infoType, "get", ExtensionContext.class);
        Method getDeclarations = method(infoType, "getDeclarations");
        Method getAll = method(getDeclarations.getReturnType(), "getAll");
        Method getArguments = method(infoType, "getArguments");
        Method size = method(getArguments.getReturnType(), "size");
        Class<?> declarationType = ReflectionSupport.tryToLoadClass(PARAMETER_DECLARATION)
                .toOptional()
                .orElseThrow();
        Method getAnnotatedElement = method(declarationType, "getAnnotatedElement");
        Method getParameterIndex = method(declarationType, "getParameterIndex");
        // A parameterized test in a parameterized class has two records: its own, and its class's in a parent.
        for (Optional<ExtensionContext> current = Optional.of(context);
                current.isPresent();
                current = current.get().getParent()) {
            Object info = ReflectionSupport.invokeMethod(get, null, current.get());
            if (info == null) {
                continue;
            }
            int arguments = (Integer) invoke(size, invoke(getArguments, info));
            for (Object declaration : (List<?>) invoke(getAll, invoke(getDeclarations, info))) {
                if (parameter.equals(invoke(getAnnotatedElement, declaration))
                        && (Integer) invoke(getParameterIndex, declaration) < arguments) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Method method(Class<?> type, String name, Class<?>... parameterTypes) {
        return ReflectionSupport.findMethod(type, name, parameterTypes).orElseThrow();
    }

    private static Object invoke(Method method, Object target) {
        return Objects.requireNonNull(ReflectionSupport.invokeMethod(method, target));
    }

    /**
     * Whether Spring's {@code SpringExtension} resolves this parameter in this test, so that it is not this
     * extension's: JUnit fails a parameter that two resolvers support. Two things must hold. Spring's extension,
     * or a subclass of it, takes part in the test, which {@link #springExtensions} reads from the declarations of
     * the test, and that extension supports the parameter, which it says itself. Its {@code supportsParameter}
     * is Spring's whole rule, whatever the version, or the rule of the subclass: a constructor that Spring
     * autowires, a parameter with one of Spring's injection annotations or with a bean override such as
     * {@code @MockitoBean}, and Spring's own types. Without Spring's extension in the test nobody else resolves
     * the parameter, whatever annotations it carries. The extension is found by name and called as a JUnit
     * {@code ParameterResolver}, because this module does not depend on Spring.
     */
    private static boolean resolvedBySpring(ParameterContext parameterContext, ExtensionContext extensionContext) {
        return springExtensions(parameterContext, extensionContext).stream()
                .anyMatch(spring -> spring.supportsParameter(parameterContext, extensionContext));
    }

    /**
     * Returns the Spring extensions that take part in the call of this parameter's constructor or method, in the
     * ways that can be read from the test, as the resolvers to ask. JUnit gives an extension no list of the
     * extensions of a test, so a registration that leaves no trace in the declarations is not seen.
     *
     * <ul>
     *   <li>{@code @ExtendWith} on the test class, directly, on a composed annotation such as
     *       {@code @SpringBootTest}, on a superclass or an interface, or on a class that JUnit lets a
     *       {@code @Nested} class inherit extensions from, and {@code @ExtendWith} on the test method: a new
     *       instance of the declared class, as JUnit creates one.</li>
     *   <li>A static {@code @RegisterExtension} field: the value of the field, whatever its declared type.</li>
     *   <li>An instance {@code @RegisterExtension} field, which JUnit registers once the instance that holds it
     *       exists: see {@link #extensionInInstanceField}.</li>
     * </ul>
     *
     * <p>A method sees the extensions of its test and of every class around it. A constructor sees those of its
     * own class and of the classes around it, with those of the test method when JUnit constructs the instance of
     * that test's class under the default lifecycle, and not those of a {@code @Nested} class inside it: JUnit
     * constructs the instance around a nested test with the extensions of that instance's class. Which instance
     * fields a constructor sees is narrower still: see {@link #extensionInInstanceField}.
     */
    private static List<ParameterResolver> springExtensions(
            ParameterContext parameterContext, ExtensionContext context) {
        Executable executable = parameterContext.getDeclaringExecutable();
        @Nullable Class<?> constructed =
                executable instanceof Constructor<?> constructor ? constructor.getDeclaringClass() : null;
        Set<Class<?>> declared = new LinkedHashSet<>();
        List<ParameterResolver> registered = new ArrayList<>();
        Set<Field> fields = new LinkedHashSet<>();
        for (Optional<ExtensionContext> current = Optional.of(context);
                current.isPresent();
                current = current.get().getParent()) {
            Optional<Class<?>> testClass = current.get().getTestClass();
            if (testClass.isEmpty()
                    || constructed != null
                            && testClass.get() != constructed
                            && !encloses(testClass.get(), constructed)) {
                continue;
            }
            // Under the default lifecycle JUnit creates the test instance with the extensions of its method.
            current.get().getTestMethod().ifPresent(method -> declared.addAll(extendedWith(method)));
            declared.addAll(extendedWith(testClass.get()));
            for (Field field : AnnotationSupport.findAnnotatedFields(testClass.get(), RegisterExtension.class)) {
                if (!fields.add(field)) {
                    continue;
                }
                Optional<Object> value = Modifier.isStatic(field.getModifiers())
                        ? ReflectionSupport.tryToReadFieldValue(field, null).toOptional()
                        : extensionInInstanceField(field, testClass.get(), executable, context);
                value.flatMap(RdgExtension::asSpringExtension).ifPresent(registered::add);
            }
        }
        for (Class<?> type : declared) {
            asSpringExtension(type).ifPresent(registered::add);
        }
        return registered;
    }

    /**
     * Returns the extension of an instance field of {@code testClass} when JUnit has registered it for this call.
     * JUnit registers the field once it has created the instance that holds it, in the extensions of the test
     * that it created the instance for.
     *
     * <p>When that instance is among the test instances of the context or of one of its parents, the field is
     * registered and its value is the extension. That is so for a method, static or not, that runs with the
     * instance; under the per-class lifecycle the instance exists before a static {@code @BeforeAll} method or
     * factory, and before the constructor of a {@code @Nested} class inside it, under the default lifecycle it
     * does not.
     *
     * <p>While JUnit constructs an instance under the default lifecycle, no instance is in reach, also not the
     * one around a {@code @Nested} class. JUnit has created the instances around first, and registered their
     * fields in the extensions of the test that it constructs for, which the constructor of that test's own class
     * has; the declared type of the field then stands for its value. The constructor of an instance that JUnit
     * creates around the instance of a test nested deeper has the extensions of its own class only, without
     * those fields, and the field of the constructed class itself is not registered yet.
     */
    private static Optional<Object> extensionInInstanceField(
            Field field, Class<?> testClass, Executable executable, ExtensionContext context) {
        for (Optional<ExtensionContext> current = Optional.of(context);
                current.isPresent();
                current = current.get().getParent()) {
            Optional<?> instance =
                    current.get().getTestInstances().flatMap(instances -> instances.findInstance(testClass));
            if (instance.isPresent()) {
                return ReflectionSupport.tryToReadFieldValue(field, instance.get())
                        .toOptional();
            }
        }
        if (executable instanceof Constructor<?> constructor
                && context.getTestClass()
                        .filter(constructor.getDeclaringClass()::equals)
                        .isPresent()
                && encloses(testClass, constructor.getDeclaringClass())) {
            return Optional.of(field.getType());
        }
        return Optional.empty();
    }

    /** Whether an instance of {@code outer} exists around every instance of {@code constructed}. */
    private static boolean encloses(Class<?> outer, Class<?> constructed) {
        for (Class<?> inner = constructed;
                inner.isMemberClass() && !Modifier.isStatic(inner.getModifiers());
                inner = inner.getEnclosingClass()) {
            if (inner.getEnclosingClass().isAssignableFrom(outer)) {
                return true;
            }
        }
        return false;
    }

    private static List<Class<?>> extendedWith(AnnotatedElement element) {
        return AnnotationSupport.findRepeatableAnnotations(element, ExtendWith.class).stream()
                .<Class<?>>flatMap(extendWith -> Arrays.stream(extendWith.value()))
                .toList();
    }

    /**
     * Returns the resolver to ask when this extension, or this extension type, is Spring's extension or a
     * subclass of it: the extension itself, or a new instance of the type, as JUnit creates one. A type that
     * cannot be created so, such as the abstract declared type of a field, is asked through a new instance of
     * Spring's own class.
     */
    private static Optional<ParameterResolver> asSpringExtension(Object extension) {
        Class<?> type = extension instanceof Class<?> declared ? declared : extension.getClass();
        return springExtensionType(type).map(spring -> {
            if (!(extension instanceof Class<?>)) {
                return (ParameterResolver) extension;
            }
            // The constructor of an inner class takes the instance around it, so it has a parameter.
            boolean creatable = !Modifier.isAbstract(type.getModifiers())
                    && Arrays.stream(type.getDeclaredConstructors())
                            .anyMatch(constructor -> constructor.getParameterCount() == 0);
            Class<?> created = creatable ? type : spring;
            return (ParameterResolver) ReflectionSupport.newInstance(created);
        });
    }

    /** Returns Spring's extension class when this extension type is it or a subclass of it. */
    private static Optional<Class<?>> springExtensionType(Class<?> extension) {
        for (@Nullable Class<?> type = extension; type != null; type = type.getSuperclass()) {
            if (type.getName().equals(SPRING_EXTENSION)) {
                return Optional.of(type);
            }
        }
        return Optional.empty();
    }

    @Override
    public Object resolveParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
        SeedInfo info = seedInfo(extensionContext);
        if (isTestTemplate(extensionContext)) {
            extensionContext.getStore(NAMESPACE).put(new FactoryKey(extensionContext.getUniqueId()), Boolean.TRUE);
            warnIfOnlyTheTestIsPinned(extensionContext, info);
        }
        GeneratorConfig config = info.config();
        Class<?> type = parameterContext.getParameter().getType();
        if (type == RandomDataGenerator.class) {
            return session(extensionContext, config);
        }
        if (type == GeneratorConfig.class) {
            return config;
        }
        return config.toBuilder();
    }

    /**
     * Warns once per parameterized test when a {@link RdgSeed} on the test method pins its
     * invocations while its {@code @MethodSource} factory, which JUnit resolves against the context
     * of the test as a whole, takes an unpinned class-scoped configuration: the arguments then change
     * from run to run, and the seed that a failure reports for the test does not reproduce them.
     */
    private static void warnIfOnlyTheTestIsPinned(ExtensionContext factoryContext, SeedInfo classInfo) {
        boolean testPinned = factoryContext
                .getTestMethod()
                .flatMap(method -> AnnotationSupport.findAnnotation(method, RdgSeed.class))
                .isPresent();
        if (testPinned && !classInfo.pinned()) {
            factoryContext
                    .getStore(NAMESPACE)
                    .computeIfAbsent(
                            new FactoryWarningKey(factoryContext.getUniqueId()),
                            key -> {
                                String testClass = scopeContext(factoryContext)
                                        .getRequiredTestClass()
                                        .getSimpleName();
                                System.err.println("random-data-generator: @RdgSeed on '"
                                        + factoryContext.getDisplayName()
                                        + "' pins its invocations, not the arguments of its @MethodSource factory,"
                                        + " which takes the unpinned class-scoped configuration of '" + testClass
                                        + "'. To reproduce the arguments of a failing run, also annotate '"
                                        + testClass + "' with the class-scoped seed that the failure output"
                                        + " printed, or replay with the printed commands.");
                                return Boolean.TRUE;
                            },
                            Boolean.class);
        }
    }

    /**
     * Returns the one session of this exact context, so that every parameter resolved for it
     * continues the same streams. {@link RandomDataGenerator#of} refuses only caller-owned randomness, and every
     * configuration this extension creates owns a seed instead, whether from {@link RdgSeed}, a
     * replay override or a recipe.
     */
    private static RandomDataGenerator session(ExtensionContext context, GeneratorConfig config) {
        return context.getStore(NAMESPACE)
                .computeIfAbsent(
                        new SessionKey(context.getUniqueId()),
                        key -> RandomDataGenerator.of(config),
                        RandomDataGenerator.class);
    }

    @Override
    public void testFailed(ExtensionContext context, Throwable cause) {
        reportTestFailure(context, context, cause);
    }

    /**
     * Reports a failing {@code @BeforeAll} method. {@link TestWatcher} hears of tests only, and this failure
     * fails the class as a container, so nothing else would report the class-scoped seed. The report is made
     * when JUnit closes the class, and only if the class failed: see {@link ObservedFailures}.
     */
    @Override
    public void handleBeforeAllMethodExecutionException(ExtensionContext context, Throwable throwable)
            throws Throwable {
        reportClassFailure(context, throwable, "a @BeforeAll method");
        throw throwable;
    }

    /** Reports a failing {@code @AfterAll} method, for the reason given on {@link #handleBeforeAllMethodExecutionException}. */
    @Override
    public void handleAfterAllMethodExecutionException(ExtensionContext context, Throwable throwable) throws Throwable {
        reportClassFailure(context, throwable, "an @AfterAll method");
        throw throwable;
    }

    /**
     * Reports a failing {@code @BeforeEach} method of a {@code @TestFactory} method, which JUnit runs as a
     * container and so never passes to {@link #testFailed}. A test's own failure is reported there.
     */
    @Override
    public void handleBeforeEachMethodExecutionException(ExtensionContext context, Throwable throwable)
            throws Throwable {
        reportTestFactoryFailure(context, throwable);
        throw throwable;
    }

    /** Reports a failing {@code @AfterEach} method of a {@code @TestFactory} method. */
    @Override
    public void handleAfterEachMethodExecutionException(ExtensionContext context, Throwable throwable)
            throws Throwable {
        reportTestFactoryFailure(context, throwable);
        throw throwable;
    }

    /**
     * Reports a failing constructor that {@link #testFailed} does not see: one that JUnit calls for the class
     * under {@code PER_CLASS}, or for a {@code @TestFactory} method.
     */
    @Override
    public <T> T interceptTestClassConstructor(
            Invocation<T> invocation,
            ReflectiveInvocationContext<Constructor<T>> invocationContext,
            ExtensionContext extensionContext)
            throws Throwable {
        try {
            return invocation.proceed();
        } catch (Throwable thrown) {
            if (extensionContext.getTestMethod().isEmpty()) {
                reportClassFailure(extensionContext, thrown, "the constructor");
            } else {
                reportTestFactoryFailure(extensionContext, thrown);
            }
            throw thrown;
        }
    }

    /** Reports a failing {@code @TestFactory} method. */
    @Override
    public <T> T interceptTestFactoryMethod(
            Invocation<T> invocation,
            ReflectiveInvocationContext<Method> invocationContext,
            ExtensionContext extensionContext)
            throws Throwable {
        try {
            return invocation.proceed();
        } catch (Throwable thrown) {
            reportTestFactoryFailure(extensionContext, thrown);
            throw thrown;
        }
    }

    /**
     * Reports a dynamic test that throws, with the configuration of its {@code @TestFactory} method. JUnit
     * shows an extension nothing else of a dynamic test: it calls neither {@link TestWatcher} nor an exception
     * handler for one, and the context of a dynamic test never holds its exception. The report is therefore
     * made here and says that the test threw. The test failed unless the interceptor of another extension
     * around this one, which is one that was registered before it, consumes the exception.
     */
    @Override
    public void interceptDynamicTest(
            Invocation<Void> invocation,
            DynamicTestInvocationContext invocationContext,
            ExtensionContext extensionContext)
            throws Throwable {
        try {
            invocation.proceed();
        } catch (Throwable thrown) {
            ExtensionContext factory = extensionContext;
            while (factory.getTestMethod().isEmpty()) {
                factory = factory.getParent().orElseThrow();
            }
            reportTestFailure(extensionContext, factory, thrown);
            throw thrown;
        }
    }

    private static void reportTestFactoryFailure(ExtensionContext context, Throwable thrown) {
        if (isTestFactory(context)) {
            // The report names the @TestFactory method, which is the context, whatever threw, and is made for the
            // failure of the context, which is no abort, also when the exception seen here was one.
            Consumer<Throwable> report = outcome -> reportTestFailure(context, context, outcome);
            observe(context, thrown, report, report);
        }
    }

    /** Keeps the reports of an exception until JUnit closes its context: see {@link ObservedFailures}. */
    private static void observe(
            ExtensionContext context, Throwable thrown, Consumer<Throwable> report, Consumer<Throwable> contextReport) {
        context.getStore(NAMESPACE)
                .computeIfAbsent(
                        new FailureKey(context.getUniqueId()),
                        key -> new ObservedFailures(context),
                        ObservedFailures.class)
                .seen
                .add(new ObservedFailure(thrown, report, contextReport));
    }

    /**
     * Reports a failure with the configuration of {@code test}, the context of a test or of a
     * {@code @TestFactory} method, as entries of {@code failed}: that context, or a dynamic test under it.
     */
    private static void reportTestFailure(ExtensionContext failed, ExtensionContext test, Throwable thrown) {
        SeedInfo info = ownSeedInfo(test);
        // Without a configuration the failure came before a seed was established, such as a @RdgSeed
        // configuration error, and an aborted test did not fail: neither has anything to reproduce.
        if (info == null || thrown instanceof TestAbortedException) {
            return;
        }
        boolean dynamic = failed != test;
        // Seeds are joined as text, never formatted: a formatter writes numbers in the digits of the default
        // locale, and the hint must stay a Java literal.
        StringBuilder headline = new StringBuilder("random-data-generator: ")
                .append(dynamic ? "dynamic test '" : "test '")
                .append(info.redactInvocationNames() ? redactedTestName(failed, test) : failed.getDisplayName())
                // A test is reported once JUnit says that it failed. A dynamic test is reported when it throws,
                // which is all that JUnit shows of it, so its report does not say how the test ended.
                .append(dynamic ? "' threw an exception with " : "' failed with ");
        if (info.pinned()) {
            headline.append("pinned seed ").append(info.seed()).append('.');
        } else {
            headline.append("seed ")
                    .append(info.seed())
                    .append(
                            dynamic
                                    ? ". Annotate its @TestFactory method with @RdgSeed("
                                    : ". Annotate it with @RdgSeed(")
                    .append(info.seed())
                    .append("L)");
            unpinnedFactoryClass(test)
                    .ifPresent(classInfo -> headline.append(" and its class with @RdgSeed(")
                            .append(classInfo.seed())
                            .append("L)"));
            headline.append(" to reproduce this run.");
        }
        report(failed, info, headline, classScopes(test), null, replayTestClassName(test));
    }

    /**
     * Reports a failure at class level with the class-scoped configuration of its class, if that class has
     * one: without it nothing that the failing code received came from this extension.
     */
    private static void reportClassFailure(ExtensionContext context, Throwable thrown, String what) {
        ExtensionContext scope = scopeContext(context);
        SeedInfo info = ownSeedInfo(scope);
        if (info == null) {
            return;
        }
        // An abort is kept as well: whether the class failed is decided when it closes.
        observe(
                context,
                thrown,
                outcome -> reportClassFailure(context, scope, info, what + " of "),
                outcome -> reportClassFailure(context, scope, info, ""));
    }

    /**
     * Makes the report of a class that failed: {@code thrower} names what threw, as in
     * {@code "a @BeforeAll method of "}, and is empty when the failure cannot be put down to one thing.
     */
    private static void reportClassFailure(
            ExtensionContext context, ExtensionContext scope, SeedInfo info, String thrower) {
        String testClass = scope.getRequiredTestClass().getSimpleName();
        StringBuilder headline = new StringBuilder("random-data-generator: ")
                .append(thrower)
                .append('\'')
                .append(testClass)
                .append("' failed with ");
        if (info.pinned()) {
            headline.append("pinned class-scoped seed ").append(info.seed()).append('.');
        } else {
            headline.append("class-scoped seed ")
                    .append(info.seed())
                    .append(". Annotate '")
                    .append(testClass)
                    .append("' with @RdgSeed(")
                    .append(info.seed())
                    .append("L) to reproduce this run.");
        }
        report(context, info, headline, classScopes(scope), scope, replayTestClassName(scope));
    }

    /**
     * Publishes the seed and the recipe of a failure as report entries of {@code failed} and prints them with
     * the replay commands. {@code classScope} is the class whose class-scoped configuration failed, or
     * {@code null} for a test, whose own recipe the commands then carry beside the class recipes of
     * {@code enclosing}.
     */
    private static void report(
            ExtensionContext failed,
            SeedInfo info,
            StringBuilder headline,
            Deque<ClassScope> enclosing,
            @Nullable ExtensionContext classScope,
            String testClass) {
        GenerationRecipe recipe = info.recipe();
        String serialized = recipe.serializeForDiagnostics();
        failed.publishReportEntry(REPORT_ENTRY_KEY, Long.toString(info.seed()));
        failed.publishReportEntry(RECIPE_REPORT_ENTRY_KEY, serialized);

        StringBuilder message = headline;
        message.append(System.lineSeparator()).append(clockLine(info.clockSource(), recipe));
        StringJoiner classRecipes = new StringJoiner(",");
        for (ClassScope scope : enclosing) {
            message.append(System.lineSeparator()).append(classScopedLine(scope, classScope == null));
            classRecipes.add(classRecipe(scope.testClass(), scope.info()));
        }
        boolean testFailed = classScope == null;
        String testRecipe = "";
        if (testFailed) {
            testRecipe = "=base64:" + encode(serialized);
        } else {
            classRecipes.add(classRecipe(classScope.getRequiredTestClass(), info));
        }
        // The commands of a test carry its recipe, and a recipe beside a seed override is a configuration
        // error. They clear a seed that the environment has, so that they replay where they are pasted, also
        // where a configured seed took precedence over it in this run: once that setting is removed, as the
        // line below asks, the variable would be the seed beside the recipe. A seed from a configuration
        // parameter is out of a command's reach and is named below. The commands of a class-level failure
        // carry class recipes only, which a seed override may stand beside.
        String clearSeed = testFailed && info.environmentSeed() ? CLEAR_SEED_ENVIRONMENT : "";
        message.append(System.lineSeparator()).append("Replay with Gradle: ").append(clearSeed);
        if (classRecipes.length() > 0) {
            message.append(CLASS_REPLAY_RECIPE_ENVIRONMENT)
                    .append("='")
                    .append(classRecipes)
                    .append("' ");
        }
        if (testFailed) {
            message.append(REPLAY_RECIPE_ENVIRONMENT).append(testRecipe).append(' ');
        }
        message.append("./gradlew test --tests '")
                .append(testClass)
                .append("' --rerun")
                .append(System.lineSeparator())
                .append("Replay with Maven: ")
                .append(clearSeed)
                .append("mvn test -Dtest='")
                .append(testClass)
                .append('\'');
        if (testFailed) {
            message.append(" -D").append(REPLAY_RECIPE_PROPERTY).append(testRecipe);
        }
        if (classRecipes.length() > 0) {
            message.append(" -D")
                    .append(CLASS_REPLAY_RECIPE_PROPERTY)
                    .append("='")
                    .append(classRecipes)
                    .append('\'');
        }
        message.append(System.lineSeparator()).append(REPLAY_COMMAND_SHELLS);
        if (testFailed && REPLAY_SEED_PROPERTY.equals(info.seedOverride())) {
            message.append(System.lineSeparator()).append(SEED_PROPERTY_BESIDE_RECIPE);
        }
        message.append(System.lineSeparator())
                .append("Replay recipe:")
                .append(System.lineSeparator())
                .append(serialized);
        System.err.println(message);
    }

    private static String classRecipe(Class<?> testClass, SeedInfo info) {
        return classKey(testClass) + "=base64:" + encode(info.recipe().serializeForDiagnostics());
    }

    /**
     * Returns the unpinned class-scoped configuration that the {@code @MethodSource} factory of this
     * invocation's parameterized test took, if it took one: annotating that class with its seed, as
     * well as the test with its own, then reproduces the factory's arguments. Its class is the one
     * that {@link #scopeContext} gives the test template, which holds the configuration.
     */
    private static Optional<SeedInfo> unpinnedFactoryClass(ExtensionContext context) {
        return context.getParent()
                .filter(RdgExtension::isTestTemplate)
                .filter(template -> template.getStore(NAMESPACE).get(new FactoryKey(template.getUniqueId())) != null)
                .map(template -> ownSeedInfo(scopeContext(template)))
                .filter(classInfo -> !classInfo.pinned());
    }

    /**
     * Names a failing test without the text that JUnit or the test formats from data, which may be generated.
     * An invocation of a test template, such as a {@code @ParameterizedTest}, is named by the display name of
     * its template and its invocation index, because JUnit formats its display name from its arguments. A
     * dynamic test is named by the display name of its {@code @TestFactory} method and its position, because
     * the test chooses its display name; a dynamic test inside dynamic containers gives the position of each,
     * outermost first, as in {@code [2.1]}. Any other test keeps its display name. The indexes are the values
     * of the unique ID segments, which the Jupiter engine writes as {@code [test-template-invocation:#<index>]},
     * {@code [dynamic-container:#<index>]} and {@code [dynamic-test:#<index>]}.
     */
    private static String redactedTestName(ExtensionContext failed, ExtensionContext test) {
        if (failed != test) {
            String path = failed.getUniqueId().substring(test.getUniqueId().length());
            return test.getDisplayName() + " ["
                    + DYNAMIC_SEGMENT.matcher(path).replaceAll(".$1").substring(1) + "]";
        }
        return failed.getParent()
                .filter(RdgExtension::isTestTemplate)
                .map(template -> {
                    String uniqueId = failed.getUniqueId();
                    String index = uniqueId.substring(uniqueId.lastIndexOf(":#") + 2, uniqueId.length() - 1);
                    return template.getDisplayName() + " [" + index + "]";
                })
                .orElseGet(failed::getDisplayName);
    }

    private static String encode(String serializedRecipe) {
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(serializedRecipe.getBytes(StandardCharsets.UTF_8));
    }

    private static String clockLine(ClockSource source, GenerationRecipe recipe) {
        String clock = recipe.getClockInstant() + " (" + recipe.getClockZone().getId() + ")";
        return switch (source) {
            case LIVE ->
                "random-data-generator: recipe clock " + clock + " was read when the failure was reported; the test ran"
                        + " with a live clock, so time-relative data may not replay exactly. Set "
                        + SNAPSHOT_CLOCK_PROPERTY + "=true for time-sensitive tests.";
            case SNAPSHOT ->
                "random-data-generator: recipe clock " + clock + " was captured before parameter injection" + " ("
                        + SNAPSHOT_CLOCK_PROPERTY + "=true); generation used this instant.";
            case RECIPE -> "random-data-generator: recipe clock " + clock + " was fixed by the replay recipe.";
        };
    }

    /**
     * Returns the class-scoped configurations of the enclosing classes, outermost first. A test
     * template or a class template invocation holds none: {@link #seedInfo} keeps its configuration
     * under its test class, so each class is listed once.
     */
    private static Deque<ClassScope> classScopes(ExtensionContext context) {
        Deque<ClassScope> scopes = new ArrayDeque<>();
        for (@Nullable ExtensionContext current = context.getParent().orElse(null);
                current != null;
                current = current.getParent().orElse(null)) {
            SeedInfo classInfo = ownSeedInfo(current);
            if (classInfo == null || current.getTestClass().isEmpty()) {
                continue;
            }
            scopes.addFirst(new ClassScope(current.getRequiredTestClass(), classInfo));
        }
        return scopes;
    }

    /** Describes the class-scoped configuration of a class that encloses a failing test or a failing class. */
    private static String classScopedLine(ClassScope scope, boolean testFailed) {
        SeedInfo classInfo = scope.info();
        String prefix = "random-data-generator: class-scoped configuration of '"
                + scope.testClass().getSimpleName()
                + "' " + CLASS_SCOPED_PARAMETERS;
        return classInfo.pinned()
                ? prefix + " used pinned seed " + classInfo.seed() + "."
                : prefix + " used seed " + classInfo.seed() + "; the replay commands restore it. To pin it in source,"
                        + " annotate that class with @RdgSeed(" + classInfo.seed() + "L) and keep the "
                        + (testFailed ? "test's own" : "failing class's") + " @RdgSeed.";
    }

    /** Names a test class in class replay recipes; canonical names contain no shell-sensitive {@code $}. */
    private static String classKey(Class<?> testClass) {
        String canonicalName = testClass.getCanonicalName();
        return canonicalName != null ? canonicalName : testClass.getName();
    }

    /**
     * Returns the binary name of the top-level class JUnit discovered for this test, which both
     * Gradle's {@code --tests} filter and Surefire's {@code -Dtest} accept; {@code @Nested} classes
     * run through their top-level class.
     */
    private static String replayTestClassName(ExtensionContext context) {
        ExtensionContext current = context;
        Optional<ExtensionContext> parent = current.getParent();
        while (parent.isPresent() && parent.get().getParent().isPresent()) {
            current = parent.get();
            parent = current.getParent();
        }
        return current.getTestClass()
                .or(context::getTestClass)
                .map(Class::getName)
                .orElse("<test class>");
    }

    /**
     * Returns the configuration of this context's scope, computing and storing it on first access so
     * that parameter resolution and failure reporting observe the same value.
     */
    private SeedInfo seedInfo(ExtensionContext context) {
        ExtensionContext scope = scopeContext(context);
        return scope.getStore(NAMESPACE)
                .computeIfAbsent(new ContextKey(scope.getUniqueId()), key -> computeSeedInfo(scope), SeedInfo.class);
    }

    /**
     * Returns the context that owns the configuration of this context: the context itself for a test
     * or a test class, and the test class's context for the two contexts JUnit resolves class-level
     * parameters against besides it. A {@code @MethodSource} factory is called with the context of
     * the parameterized test as a whole, and {@code @BeforeParameterizedClassInvocation} and
     * {@code @AfterParameterizedClassInvocation} methods with the context of one invocation of a
     * {@code @ParameterizedClass}. Neither is a test, so both share the class-scoped configuration
     * rather than create a second one, which failure reports would list under the same class name.
     */
    private static ExtensionContext scopeContext(ExtensionContext context) {
        ExtensionContext current = context;
        while (isTestTemplate(current) || isClassTemplateInvocation(current)) {
            current = current.getParent().orElseThrow();
        }
        return current;
    }

    /**
     * Whether this is the context of a test template as a whole, such as a {@code @ParameterizedTest}
     * method, rather than of one of its invocations. It has the test class, test method and parent
     * that the context of a {@code @Test} method would have, so this reads the type of the last unique
     * ID segment, which the Jupiter engine names {@code test-template}
     * ({@code TestTemplateTestDescriptor.SEGMENT_TYPE}). Unique IDs encode {@code /} inside segments,
     * so the last {@code /} starts the last segment.
     */
    private static boolean isTestTemplate(ExtensionContext context) {
        String uniqueId = context.getUniqueId();
        return uniqueId.startsWith("[test-template:", uniqueId.lastIndexOf('/') + 1);
    }

    /**
     * Whether this is the context of a {@code @TestFactory} method, which JUnit runs as a container, so
     * {@link TestWatcher} never hears of it. Like a test template it differs from a {@code @Test} method only
     * in the type of its last unique ID segment, {@code test-factory}
     * ({@code TestFactoryTestDescriptor.SEGMENT_TYPE}).
     */
    private static boolean isTestFactory(ExtensionContext context) {
        String uniqueId = context.getUniqueId();
        return uniqueId.startsWith("[test-factory:", uniqueId.lastIndexOf('/') + 1);
    }

    /**
     * Whether this is the context of one invocation of a class template, such as a
     * {@code @ParameterizedClass}: no other context without a test method has a parent of the same
     * test class.
     */
    private static boolean isClassTemplateInvocation(ExtensionContext context) {
        Optional<Class<?>> parentClass = context.getParent().flatMap(ExtensionContext::getTestClass);
        return context.getTestMethod().isEmpty()
                && parentClass.isPresent()
                && parentClass.equals(context.getTestClass());
    }

    /** Returns the configuration stored for this exact context, never one of an ancestor. */
    private static @Nullable SeedInfo ownSeedInfo(ExtensionContext context) {
        return context.getStore(NAMESPACE).get(new ContextKey(context.getUniqueId()), SeedInfo.class);
    }

    private SeedInfo computeSeedInfo(ExtensionContext context) {
        boolean snapshotClock = booleanSetting(context, SNAPSHOT_CLOCK_PROPERTY, SNAPSHOT_CLOCK_ENVIRONMENT, false);
        boolean redactInvocationNames =
                booleanSetting(context, REDACT_INVOCATION_NAMES_PROPERTY, REDACT_INVOCATION_NAMES_ENVIRONMENT, true);
        SeedInfo info = computeConfiguredSeedInfo(context);
        GeneratorConfig config = info.config();
        ClockSource clockSource = info.clockSource();
        if (snapshotClock && clockSource != ClockSource.RECIPE) {
            config = config.snapshotClock();
            clockSource = ClockSource.SNAPSHOT;
        }
        return new SeedInfo(
                config,
                info.pinned(),
                clockSource,
                info.seedOverride(),
                environment.apply(REPLAY_SEED_ENVIRONMENT) != null,
                redactInvocationNames);
    }

    private boolean booleanSetting(ExtensionContext context, String property, String variable, boolean defaultValue) {
        Optional<ConfiguredValue> configured = configuredValue(context, property, variable);
        if (configured.isEmpty()) {
            return defaultValue;
        }
        return switch (configured.get().value()) {
            case "true" -> true;
            case "false" -> false;
            default ->
                throw new ExtensionConfigurationException(property + " must be true or false, got '"
                        + configured.get().value() + "' from "
                        + configured.get().source());
        };
    }

    private SeedInfo computeConfiguredSeedInfo(ExtensionContext context) {
        boolean classScoped =
                context.getTestMethod().isEmpty() && context.getTestClass().isPresent();
        if (classScoped) {
            Optional<SeedInfo> classReplay = classRecipeInfo(context);
            if (classReplay.isPresent()) {
                return classReplay.get();
            }
        }
        Optional<ConfiguredValue> recipeOverride =
                configuredValue(context, REPLAY_RECIPE_PROPERTY, REPLAY_RECIPE_ENVIRONMENT);
        Optional<ConfiguredValue> seedOverride =
                configuredValue(context, REPLAY_SEED_PROPERTY, REPLAY_SEED_ENVIRONMENT);
        if (recipeOverride.isPresent() && seedOverride.isPresent()) {
            throw new ExtensionConfigurationException("Configure only one replay override: "
                    + recipeOverride.get().source() + " or "
                    + seedOverride.get().source());
        }
        if (recipeOverride.isPresent()) {
            SeedInfo info = recipeInfo(recipeOverride.get());
            if (classScoped) {
                warnThatTheRecipeReplaysClassScopedData(context, recipeOverride.get());
            }
            return info;
        }
        if (seedOverride.isPresent()) {
            return numericSeedInfo(seedOverride.get());
        }

        Optional<RdgSeed> annotation = findSeedAnnotation(context);
        if (annotation.isEmpty()) {
            return new SeedInfo(
                    GeneratorConfig.builder().seed(UNPINNED_SEEDS.nextLong()).build(), false, ClockSource.LIVE);
        }
        RdgSeed seed = annotation.get();
        boolean hasValue = seed.value() != RdgSeed.UNSET;
        boolean hasText = !seed.text().isEmpty();
        if (hasValue && hasText) {
            throw new ExtensionConfigurationException("@RdgSeed must set either value or text, not both");
        }
        if (hasValue) {
            return new SeedInfo(GeneratorConfig.builder().seed(seed.value()).build(), true, ClockSource.LIVE);
        }
        if (!hasText) {
            throw new ExtensionConfigurationException("@RdgSeed requires a numeric value or a non-blank text seed");
        }
        if (seed.text().isBlank()) {
            throw new ExtensionConfigurationException("@RdgSeed text seed must not be blank");
        }
        return new SeedInfo(GeneratorConfig.builder().seed(seed.text()).build(), true, ClockSource.LIVE);
    }

    /**
     * Warns that a recipe override, which replays one failing test, also seeds a class-scoped
     * configuration that no class recipe restores. The failure output prints a class recipe for
     * every class-scoped configuration beside the test's recipe, so this replay leaves out a value
     * that it printed, and what {@code @MethodSource} factories and {@code @BeforeAll} methods
     * generate may differ from the failing run. A seed override does not warn, because a build may
     * set one permanently.
     */
    private static void warnThatTheRecipeReplaysClassScopedData(ExtensionContext context, ConfiguredValue recipe) {
        System.err.println("random-data-generator: " + recipe.source() + " replays the class-scoped configuration of '"
                + context.getRequiredTestClass().getSimpleName() + "' " + CLASS_SCOPED_PARAMETERS
                + " as well, so @MethodSource arguments and other data created there come from that recipe and may"
                + " differ from the failing run. To replay them, also set " + CLASS_REPLAY_RECIPE_ENVIRONMENT
                + " (Maven: -D" + CLASS_REPLAY_RECIPE_PROPERTY + ") to the value that the failure output printed.");
    }

    /**
     * Looks a setting up as a JUnit configuration parameter (launcher parameter, JVM system
     * property, or {@code junit-platform.properties}), then as a JVM system property for launchers
     * that disable implicit configuration parameters, then as an environment variable.
     */
    private Optional<ConfiguredValue> configuredValue(ExtensionContext context, String property, String variable) {
        Optional<String> parameter = context.getConfigurationParameter(property);
        if (parameter.isPresent()) {
            return Optional.of(new ConfiguredValue(parameter.get(), property));
        }
        String systemProperty = System.getProperty(property);
        if (systemProperty != null) {
            return Optional.of(new ConfiguredValue(systemProperty, property));
        }
        String environmentValue = environment.apply(variable);
        if (environmentValue != null) {
            return Optional.of(new ConfiguredValue(environmentValue, variable));
        }
        return Optional.empty();
    }

    /** Returns the class replay recipe listed for the test class of this class context, if any. */
    private Optional<SeedInfo> classRecipeInfo(ExtensionContext context) {
        Optional<ConfiguredValue> configured =
                configuredValue(context, CLASS_REPLAY_RECIPE_PROPERTY, CLASS_REPLAY_RECIPE_ENVIRONMENT);
        if (configured.isEmpty()) {
            return Optional.empty();
        }
        String recipe = classRecipes(configured.get()).get(classKey(context.getRequiredTestClass()));
        return recipe == null
                ? Optional.empty()
                : Optional.of(
                        recipeInfo(new ConfiguredValue(recipe, configured.get().source())));
    }

    /** Parses {@code <test class>=base64:<recipe>} entries separated by commas. */
    private static Map<String, String> classRecipes(ConfiguredValue configured) {
        Map<String, String> recipes = new HashMap<>();
        String[] entries = configured.value().split(",", -1);
        for (int i = 0; i < entries.length; i++) {
            String entry = entries[i];
            int separator = entry.indexOf('=');
            boolean wellFormed = separator > 0 && entry.startsWith("base64:", separator + 1);
            if (!wellFormed
                    || recipes.putIfAbsent(entry.substring(0, separator), entry.substring(separator + 1)) != null) {
                throw new ExtensionConfigurationException("Invalid " + configured.source() + " entry " + (i + 1)
                        + ": expected unique" + " <test class>=base64:<recipe> entries separated by commas");
            }
        }
        return recipes;
    }

    private static SeedInfo recipeInfo(ConfiguredValue override) {
        try {
            GeneratorConfig config =
                    GenerationRecipe.parse(decodeRecipe(override.value())).toGeneratorConfig();
            return new SeedInfo(config, true, ClockSource.RECIPE);
        } catch (IllegalArgumentException exception) {
            throw new ExtensionConfigurationException(
                    "Invalid " + override.source() + " replay recipe: " + exception.getMessage(), exception);
        }
    }

    private static String decodeRecipe(String value) {
        if (value.startsWith("base64:")) {
            byte[] decoded = Base64.getUrlDecoder().decode(value.substring("base64:".length()));
            return new String(decoded, StandardCharsets.UTF_8);
        }
        return value.replace("\\n", "\n");
    }

    private static SeedInfo numericSeedInfo(ConfiguredValue override) {
        try {
            GeneratorConfig config = GeneratorConfig.builder()
                    .seed(Long.parseLong(override.value()))
                    .build();
            return new SeedInfo(config, true, ClockSource.LIVE, override.source(), false, false);
        } catch (NumberFormatException exception) {
            throw new ExtensionConfigurationException("Invalid " + override.source() + " numeric seed", exception);
        }
    }

    /**
     * Finds the nearest {@link RdgSeed} by walking the context hierarchy: test method
     * first, then test class, then enclosing classes of {@code @Nested} tests.
     */
    private static Optional<RdgSeed> findSeedAnnotation(ExtensionContext context) {
        for (@Nullable ExtensionContext current = context;
                current != null;
                current = current.getParent().orElse(null)) {
            Optional<RdgSeed> found =
                    current.getElement().flatMap(element -> AnnotationSupport.findAnnotation(element, RdgSeed.class));
            if (found.isPresent()) {
                return found;
            }
        }
        return Optional.empty();
    }
}
