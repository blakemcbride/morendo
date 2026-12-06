package org.morendo.shell;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.morendo.Morendo;
import org.morendo.rete.Rete;

import java.io.File;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The shell with its input from a pipe, in a JVM of its own. */
public class ShellTest {

    @TempDir Path home;

    private static String location(Class<?> c) {
        java.net.URL url = c.getProtectionDomain().getCodeSource().getLocation();
        return Path.of(java.net.URI.create(url.toString())).toString();
    }

    /** What the shell prints for the input, without the banner and the prompts. */
    private String shell(String input) throws Exception {
        String classPath =
                Stream.of(
                                Morendo.class,
                                Rete.class,
                                org.morendo.gui.JamochaGui.class,
                                org.jline.reader.LineReader.class,
                                org.apache.logging.log4j.Logger.class,
                                org.apache.logging.log4j.core.LoggerContext.class)
                        .map(ShellTest::location)
                        .distinct()
                        .collect(Collectors.joining(File.pathSeparator));
        File output = this.home.resolve("output").toFile();
        Process process =
                new ProcessBuilder(
                                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                                "-Xmx256m",
                                "-Duser.home=" + this.home,
                                "-cp",
                                classPath,
                                Morendo.class.getName(),
                                "-shell")
                        .redirectErrorStream(true)
                        .redirectOutput(output)
                        .start();
        try (OutputStream in = process.getOutputStream()) {
            in.write(input.getBytes(StandardCharsets.UTF_8));
        }
        try {
            assertTrue(process.waitFor(60, TimeUnit.SECONDS), "the shell did not end");
        } finally {
            process.destroyForcibly();
        }
        String text = java.nio.file.Files.readString(output.toPath());
        return text.substring(text.indexOf("Morendo> "))
                .replaceAll("Morendo> |\\.\\.\\. ", "")
                .lines()
                .filter(line -> !line.isBlank())
                .collect(Collectors.joining("|"));
    }

    // ---- Bugs-03 7.6

    @Test
    public void inputThatEndsInsideAnExpressionIsReported() throws Exception {
        assertEquals(
                "a|[ERROR] the input ended inside an expression: (printout t \"b\" crlf",
                shell("(printout t \"a\" crlf)\n(printout t \"b\"\n  crlf\n"));
        // comments and empty lines are no expression
        assertEquals("a", shell("(printout t \"a\" crlf)\n;; the end (\n\n"));
    }

    @Test
    public void aLastLineWithoutALineEndIsExecuted() throws Exception {
        assertEquals("a|b", shell("(printout t \"a\" crlf)\n(printout t \"b\" crlf)"));
    }
}
