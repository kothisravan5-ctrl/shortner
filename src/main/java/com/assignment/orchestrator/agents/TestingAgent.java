package com.assignment.orchestrator.agents;

import com.assignment.orchestrator.ExecutionContext;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Testing stage. This does NOT simulate test results -- it launches the
 * real JUnit 5 Platform Console Launcher (vendored at
 * lib/junit-platform-console-standalone-*.jar) as a subprocess against
 * the compiled classes in out/ and out-test/, and parses its real
 * summary line, so "allPassed" reflects the actual state of the
 * repository at orchestration time. That result then feeds the release
 * policy gate (tests-must-pass in Policies.java).
 */
public final class TestingAgent {

    private static final Pattern SUMMARY = Pattern.compile(
            "\\[\\s*(\\d+) tests successful\\s*\\].*?\\[\\s*(\\d+) tests failed\\s*\\]", Pattern.DOTALL);

    private TestingAgent() {
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> run(ExecutionContext ctx) {
        List<String> testClasses = (List<String>) ctx.metadata.getOrDefault(
                "test_targets", List.of());

        Path repoRoot = Path.of(System.getProperty("user.dir"));
        Path consoleJar = findConsoleLauncherJar(repoRoot);

        List<String> command = new java.util.ArrayList<>(List.of(
                "java", "-jar", consoleJar.toString(), "execute",
                "--class-path", "out" + File.pathSeparator + "out-test" + File.pathSeparator
                        + classpathOfLibDir(repoRoot),
                "--disable-banner", "--details=summary"));
        for (String cls : testClasses) {
            command.add("--select-class");
            command.add(cls);
        }

        try {
            ProcessBuilder pb = new ProcessBuilder(command);
            pb.redirectErrorStream(true);
            pb.directory(repoRoot.toFile());
            Process proc = pb.start();

            StringBuilder output = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    output.append(line).append("\n");
                }
            }
            boolean finished = proc.waitFor(120, TimeUnit.SECONDS);
            if (!finished) {
                proc.destroyForcibly();
                throw new IllegalStateException("test run timed out after 120s");
            }
            int exitCode = proc.exitValue();
            String outputStr = output.toString();

            Matcher m = SUMMARY.matcher(outputStr);
            int successful = -1;
            int failed = -1;
            if (m.find()) {
                successful = Integer.parseInt(m.group(1));
                failed = Integer.parseInt(m.group(2));
            }
            boolean allPassed = exitCode == 0 && failed == 0 && successful > 0;
            String summary = successful >= 0
                    ? successful + " tests successful, " + failed + " tests failed"
                    : "could not parse test summary (exit code " + exitCode + ")";

            ctx.record("testing", "suite_executed", summary,
                    Map.of("targets", testClasses, "return_code", exitCode));

            Map<String, Object> out = new LinkedHashMap<>();
            out.put("all_passed", allPassed);
            out.put("return_code", exitCode);
            out.put("summary", summary);
            out.put("targets", testClasses);
            return out;
        } catch (IOException | InterruptedException e) {
            throw new RuntimeException("failed to run JUnit 5 console launcher subprocess", e);
        }
    }

    private static Path findConsoleLauncherJar(Path repoRoot) {
        Path libDir = repoRoot.resolve("lib");
        try {
            return Files.list(libDir)
                    .filter(p -> p.getFileName().toString().startsWith("junit-platform-console-standalone"))
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException(
                            "junit-platform-console-standalone jar not found under " + libDir));
        } catch (IOException e) {
            throw new RuntimeException("failed to list " + libDir, e);
        }
    }

    private static String classpathOfLibDir(Path repoRoot) {
        Path libDir = repoRoot.resolve("lib");
        try {
            return Files.list(libDir)
                    .filter(p -> p.toString().endsWith(".jar"))
                    .map(Path::toString)
                    .reduce((a, b) -> a + File.pathSeparator + b)
                    .orElse("");
        } catch (IOException e) {
            throw new RuntimeException("failed to list " + libDir, e);
        }
    }
}
