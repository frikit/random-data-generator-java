/*
 * Copyright (c) 2026 random-data-generator contributors
 *
 * Licensed under the MIT License. See LICENSE in the project root for license information.
 */
package io.github.frikit.rdg.junit;

import static io.github.frikit.rdg.junit.EngineTestSupport.draw;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import io.github.frikit.rdg.generator.RandomDataGenerator;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.junit.jupiter.api.io.TempDir;

/**
 * Verifies that a printed replay command replays the failing run when it is pasted into the shell that the
 * failure output names, also where the failing run took its seed from {@code RDG_JUNIT_SEED}, which a recipe
 * beside it would turn into a configuration error. The tests run each printed command through {@code /bin/sh}
 * with a stand-in for {@code ./gradlew} and {@code mvn} that records the environment and the arguments it
 * receives, and then run the fixture again with exactly those.
 */
class RdgExtensionPastedReplayEngineTest {

    private static final Pattern GRADLE_LINE = Pattern.compile("Replay with Gradle: (.+)");
    private static final Pattern MAVEN_LINE = Pattern.compile("Replay with Maven: (.+)");
    private static final String SHELLS = "random-data-generator: the replay commands are written for sh, bash and zsh;"
            + " in PowerShell or cmd.exe, set the same environment variables and properties in that shell's syntax.";
    /** Records the {@code RDG_JUNIT_*} environment and the arguments of the command that a pasted line starts. */
    private static final String RECORDER = String.join(
            "\n",
            "#!/bin/sh",
            "directory=$(dirname \"$0\")",
            "env | grep '^RDG_JUNIT_' > \"$directory/environment.txt\"",
            "printf '%s\\n' \"$@\" > \"$directory/arguments.txt\"",
            "");

    @TempDir
    Path directory;

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void aPastedGradleCommandReplaysARunThatTookItsSeedFromTheEnvironment() throws Exception {
        EngineTestSupport.Captured first = failWithEnvironment(Map.of("RDG_JUNIT_SEED", "13579"));
        List<Integer> failing = List.copyOf(EnvironmentFixture.VALUES);
        assertEquals(2, failing.size());
        Matcher gradle = GRADLE_LINE.matcher(first.stderr());
        assertTrue(gradle.find(), first.stderr());

        Pasted pasted = paste(gradle.group(1), Map.of("RDG_JUNIT_SEED", "13579"));

        assertEquals(List.of("test", "--tests", EnvironmentFixture.class.getName(), "--rerun"), pasted.arguments());
        assertEquals(
                List.of("RDG_JUNIT_CLASS_RECIPE", "RDG_JUNIT_RECIPE"),
                pasted.environment().keySet().stream().sorted().toList(),
                "the command clears the seed, which a recipe beside it would make a configuration error");
        EnvironmentFixture.VALUES.clear();
        EnvironmentFixture.environment = pasted.environment();
        EngineTestSupport.run(EnvironmentFixture.class).testEvents().assertStatistics(stats -> stats.failed(1));
        assertEquals(failing, List.copyOf(EnvironmentFixture.VALUES));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void aPastedMavenCommandReplaysARunThatTookItsSeedFromTheEnvironment() throws Exception {
        EngineTestSupport.Captured first = failWithEnvironment(Map.of("RDG_JUNIT_SEED", "13579"));
        List<Integer> failing = List.copyOf(EnvironmentFixture.VALUES);
        Matcher maven = MAVEN_LINE.matcher(first.stderr());
        assertTrue(maven.find(), first.stderr());

        Pasted pasted = paste(maven.group(1), Map.of("RDG_JUNIT_SEED", "13579"));

        assertEquals("test", pasted.arguments().get(0));
        Map<String, String> properties = new HashMap<>();
        for (String argument : pasted.arguments().subList(1, pasted.arguments().size())) {
            assertTrue(argument.startsWith("-D"), argument);
            properties.put(argument.substring(2, argument.indexOf('=')), argument.substring(argument.indexOf('=') + 1));
        }
        assertEquals(EnvironmentFixture.class.getName(), properties.remove("test"));
        assertEquals(Map.of(), pasted.environment(), "the command clears the seed");
        EnvironmentFixture.VALUES.clear();
        EnvironmentFixture.environment = pasted.environment();
        EngineTestSupport.run(EnvironmentFixture.class, properties)
                .testEvents()
                .assertStatistics(stats -> stats.failed(1));
        assertEquals(failing, List.copyOf(EnvironmentFixture.VALUES));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void aPastedCommandOfAnUnpinnedRunReplaysItAndLeavesTheEnvironmentAlone() throws Exception {
        EngineTestSupport.Captured first = failWithEnvironment(Map.of());
        List<Integer> failing = List.copyOf(EnvironmentFixture.VALUES);
        Matcher gradle = GRADLE_LINE.matcher(first.stderr());
        assertTrue(gradle.find(), first.stderr());
        assertFalse(first.stderr().contains("env -u"), first.stderr());

        Pasted pasted = paste(gradle.group(1), Map.of("RDG_JUNIT_SNAPSHOT_CLOCK", "false"));

        assertEquals(
                List.of("RDG_JUNIT_CLASS_RECIPE", "RDG_JUNIT_RECIPE", "RDG_JUNIT_SNAPSHOT_CLOCK"),
                pasted.environment().keySet().stream().sorted().toList());
        EnvironmentFixture.VALUES.clear();
        EnvironmentFixture.environment = pasted.environment();
        EngineTestSupport.run(EnvironmentFixture.class).testEvents().assertStatistics(stats -> stats.failed(1));
        assertEquals(failing, List.copyOf(EnvironmentFixture.VALUES));
    }

    @Test
    void aSeedFromASettingThatNoCommandCanClearIsNamed() {
        EnvironmentFixture.VALUES.clear();
        EnvironmentFixture.environment = Map.of();

        EngineTestSupport.Captured run =
                EngineTestSupport.runCapturingStderr(EnvironmentFixture.class, Map.of("rdg.junit.seed", "13579"));

        run.results().testEvents().assertStatistics(stats -> stats.failed(1));
        assertFalse(run.stderr().contains("env -u"), run.stderr());
        assertTrue(
                run.stderr()
                        .contains(System.lineSeparator()
                                + "random-data-generator: this run took its seed from rdg.junit.seed, and a replay"
                                + " recipe beside a seed is a configuration error. Remove rdg.junit.seed, which is a"
                                + " JUnit configuration parameter, a system property of the test JVM or an entry of"
                                + " junit-platform.properties, before you run a replay command."
                                + System.lineSeparator()),
                run.stderr());
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void aPastedCommandClearsAnEnvironmentSeedThatAConfiguredSeedShadows() throws Exception {
        EnvironmentFixture.VALUES.clear();
        EnvironmentFixture.environment = Map.of("RDG_JUNIT_SEED", "22");
        EngineTestSupport.Captured first =
                EngineTestSupport.runCapturingStderr(EnvironmentFixture.class, Map.of("rdg.junit.seed", "11"));
        first.results().testEvents().assertStatistics(stats -> stats.failed(1));
        List<Integer> failing = List.copyOf(EnvironmentFixture.VALUES);
        assertTrue(first.stderr().contains("this run took its seed from rdg.junit.seed"), first.stderr());
        Matcher gradle = GRADLE_LINE.matcher(first.stderr());
        assertTrue(gradle.find(), first.stderr());
        Matcher maven = MAVEN_LINE.matcher(first.stderr());
        assertTrue(maven.find(), first.stderr());
        assertTrue(maven.group(1).startsWith("env -u RDG_JUNIT_SEED mvn test "), maven.group(1));

        // The developer removed rdg.junit.seed, as the output says; the variable is still in the shell.
        Pasted pasted = paste(gradle.group(1), Map.of("RDG_JUNIT_SEED", "22"));

        assertEquals(
                List.of("RDG_JUNIT_CLASS_RECIPE", "RDG_JUNIT_RECIPE"),
                pasted.environment().keySet().stream().sorted().toList(),
                "the command clears the seed of the environment, which the configured seed shadowed");
        EnvironmentFixture.VALUES.clear();
        EnvironmentFixture.environment = pasted.environment();
        EngineTestSupport.run(EnvironmentFixture.class).testEvents().assertStatistics(stats -> stats.failed(1));
        assertEquals(failing, List.copyOf(EnvironmentFixture.VALUES));
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void aPastedCommandOfAnAnnotatedTestClearsTheEnvironmentSeedThatOverrodeIt() throws Exception {
        AnnotatedEnvironmentFixture.VALUES.clear();
        AnnotatedEnvironmentFixture.environment = Map.of("RDG_JUNIT_SEED", "22");
        EngineTestSupport.Captured first = EngineTestSupport.runCapturingStderr(AnnotatedEnvironmentFixture.class);
        first.results().testEvents().assertStatistics(stats -> stats.failed(1));
        List<Integer> failing = List.copyOf(AnnotatedEnvironmentFixture.VALUES);
        Matcher gradle = GRADLE_LINE.matcher(first.stderr());
        assertTrue(gradle.find(), first.stderr());

        Pasted pasted = paste(gradle.group(1), Map.of("RDG_JUNIT_SEED", "22"));

        assertEquals(
                List.of("RDG_JUNIT_RECIPE"), List.copyOf(pasted.environment().keySet()));
        AnnotatedEnvironmentFixture.VALUES.clear();
        AnnotatedEnvironmentFixture.environment = pasted.environment();
        EngineTestSupport.run(AnnotatedEnvironmentFixture.class)
                .testEvents()
                .assertStatistics(stats -> stats.failed(1));
        assertEquals(failing, List.copyOf(AnnotatedEnvironmentFixture.VALUES));
    }

    @Test
    void theFailureOutputNamesTheShellsOfItsCommands() {
        EngineTestSupport.Captured unpinned = failWithEnvironment(Map.of());

        assertTrue(
                unpinned.stderr().contains(System.lineSeparator() + SHELLS + System.lineSeparator() + "Replay recipe:"),
                unpinned.stderr());
        assertFalse(unpinned.stderr().contains("took its seed from"), unpinned.stderr());
    }

    @Test
    void aClassLevelFailureKeepsTheSeedOfTheEnvironmentForItsTests() {
        ClassLevelEnvironmentFixture.environment = Map.of("RDG_JUNIT_SEED", "13579");

        EngineTestSupport.Captured run = EngineTestSupport.runCapturingStderr(ClassLevelEnvironmentFixture.class);

        run.results().containerEvents().assertStatistics(stats -> stats.failed(1));
        assertTrue(
                run.stderr().contains("Replay with Gradle: RDG_JUNIT_CLASS_RECIPE='"),
                "a class recipe beside a seed is no error, and the tests of the replay keep the seed: " + run.stderr());
        assertTrue(run.stderr().contains("Replay with Maven: mvn test "), run.stderr());
        assertTrue(run.stderr().contains(SHELLS), run.stderr());
    }

    private static EngineTestSupport.Captured failWithEnvironment(Map<String, String> environment) {
        EnvironmentFixture.VALUES.clear();
        EnvironmentFixture.environment = environment;
        EngineTestSupport.Captured run = EngineTestSupport.runCapturingStderr(EnvironmentFixture.class);
        run.results().testEvents().assertStatistics(stats -> stats.failed(1));
        return run;
    }

    /** Runs a printed command through {@code /bin/sh} as if it were pasted where {@code environment} is set. */
    private Pasted paste(String command, Map<String, String> environment) throws IOException, InterruptedException {
        for (String tool : List.of("gradlew", "mvn")) {
            Path script = directory.resolve(tool);
            Files.writeString(script, RECORDER);
            assertTrue(script.toFile().setExecutable(true));
        }
        ProcessBuilder builder = new ProcessBuilder("/bin/sh", "-c", command)
                .directory(directory.toFile())
                .redirectErrorStream(true);
        builder.environment().keySet().removeIf(name -> name.startsWith("RDG_JUNIT_"));
        builder.environment().merge("PATH", directory.toString(), (path, own) -> own + File.pathSeparator + path);
        builder.environment().putAll(environment);
        Process process = builder.start();
        String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertTrue(process.waitFor(30, TimeUnit.SECONDS), "the pasted command must end");
        assertEquals("", output, "the shell must accept the pasted command: " + command);

        Map<String, String> recorded = new HashMap<>();
        for (String line : Files.readAllLines(directory.resolve("environment.txt"))) {
            recorded.put(line.substring(0, line.indexOf('=')), line.substring(line.indexOf('=') + 1));
        }
        return new Pasted(Map.copyOf(recorded), Files.readAllLines(directory.resolve("arguments.txt")));
    }

    private record Pasted(Map<String, String> environment, List<String> arguments) {}

    @Disabled("fixture for RdgExtensionPastedReplayEngineTest")
    static class EnvironmentFixture {

        static final List<Integer> VALUES = new CopyOnWriteArrayList<>();
        static volatile Map<String, String> environment = Map.of();

        @RegisterExtension
        static final RdgExtension EXTENSION = new RdgExtension(name -> environment.get(name));

        @BeforeAll
        static void setUp(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
        }

        @Test
        void boom(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            fail("intentional fixture failure");
        }
    }

    @Disabled("fixture for RdgExtensionPastedReplayEngineTest")
    static class AnnotatedEnvironmentFixture {

        static final List<Integer> VALUES = new CopyOnWriteArrayList<>();
        static volatile Map<String, String> environment = Map.of();

        @RegisterExtension
        static final RdgExtension EXTENSION = new RdgExtension(name -> environment.get(name));

        @Test
        @RdgSeed(5L)
        void boom(RandomDataGenerator fake) {
            VALUES.add(draw(fake));
            fail("intentional fixture failure");
        }
    }

    @Disabled("fixture for RdgExtensionPastedReplayEngineTest")
    static class ClassLevelEnvironmentFixture {

        static volatile Map<String, String> environment = Map.of();

        @RegisterExtension
        static final RdgExtension EXTENSION = new RdgExtension(name -> environment.get(name));

        @BeforeAll
        static void setUp(RandomDataGenerator fake) {
            throw new IllegalStateException("intentional fixture failure");
        }

        @Test
        void never() {}
    }
}
