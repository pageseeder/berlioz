/*
 * Copyright 2026 Allette Systems (Australia)
 * http://www.allette.com.au
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.pageseeder.berlioz.servlet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.pageseeder.berlioz.servlet.StartupConsoleFixtures.capture;
import static org.pageseeder.berlioz.servlet.StartupConsoleFixtures.lines;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pageseeder.berlioz.LifecycleListener;
import org.pageseeder.berlioz.ListenerOutput;

/**
 * Pins the startup and shutdown console at the <code>normal</code>, <code>quiet</code> and
 * <code>verbose</code> levels, without colors.
 */
final class StartupConsoleTest {

  private static final String CONSOLE = "berlioz.console";

  @TempDir
  Path root;

  private String previous;

  @BeforeEach
  void setUp() {
    this.previous = System.getProperty(CONSOLE);
    System.clearProperty(CONSOLE);
  }

  @AfterEach
  void tearDown() {
    if (this.previous != null) System.setProperty(CONSOLE, this.previous);
    else System.clearProperty(CONSOLE);
    LoggingSetup.clear();
  }

  @Test
  void normal_complete() throws IOException {
    AppInitializer initializer = StartupConsoleFixtures.complete(this.root);

    assertEquals(lines(
        "Starting Berlioz <version>, Java <java>",
        "     Root        <root>",
        "OK   Mode        dev (auto-detected from config-dev.xml)",
        "OK   AppData     [webinf] (default)",
        "OK   Overlays    none",
        "WARN Overlays    legacy overlay WEB-INF/overlays/search-1.2.zip is deprecated; package it as an overlay JAR",
        "OK   Services    [webinf]/config/services.xml",
        "OK   Logging     no configuration file, simple uses its own configuration",
        "OK   Config      [webinf]/config/config-dev.xml, [webinf]/config/config.xml (3 properties)",
        "OK   Lifecycle   1 listener started",
        "Started in <n> ms with 1 warning"),
        capture(this.root, "INIT", initializer::init));

    assertEquals(lines(
        "Stopping Berlioz <version>, Java <java>",
        "     Root        <root>",
        "FAIL Lifecycle   Listener failed to stop: java.lang.IllegalStateException: cannot stop (see logs)",
        "Stopped in <n> ms with 1 error"),
        capture(this.root, "STOP", initializer::destroy));
  }

  @Test
  void normal_empty() throws IOException {
    AppInitializer initializer = StartupConsoleFixtures.empty(this.root);

    assertEquals(lines(
        "Starting Berlioz <version>, Java <java>",
        "     Root        <root>",
        "OK   Mode        default (default)",
        "OK   AppData     [webinf] (default)",
        "OK   Overlays    none",
        "FAIL Services    no service configuration: [webinf]/config/services.xml not found and no overlay provides one",
        "OK   Logging     no configuration file, simple uses its own configuration",
        "FAIL Config      config folder [webinf]/config does not exist",
        "WARN Config      no config.xml, config.properties, config-default.xml or config-default.properties;"
            + " using the defaults",
        "WARN Config      berlioz.errors.inline is not set. The default changes from true to false in 0.15.0."
            + " Set it explicitly to true or false.",
        "OK   Lifecycle   no listeners",
        "Started in <n> ms with 2 errors and 2 warnings"),
        capture(this.root, "INIT", initializer::init));

    assertEquals(lines(
        "Stopping Berlioz <version>, Java <java>",
        "     Root        <root>",
        "OK   Lifecycle   no listeners",
        "Stopped successfully in <n> ms"),
        capture(this.root, "STOP", initializer::destroy));
  }

  @Test
  void normal_servletParameters() throws IOException {
    AppInitializer initializer = StartupConsoleFixtures.servletParameters(this.root, Map.of());

    assertEquals(lines(
        "Starting Berlioz <version>, Java <java>, TestServer/1.0",
        "     Root        <root>",
        "OK   Mode        staging (servlet init-parameter mode)",
        "OK   AppData     <root>/data (servlet init-parameter appdata)",
        "OK   Overlays    none",
        "OK   Services    [webinf]/config/services.xml",
        "OK   Logging     no configuration file, simple uses its own configuration",
        "WARN Logging     invalid berlioz.logging value, expected auto or native; using auto",
        "OK   Config      [webinf]/config/config.xml (1 property)",
        "OK   Lifecycle   1 listener started",
        "FAIL Lifecycle   cannot create listener com.example.Missing: class not found",
        "Started in <n> ms with 1 error and 1 warning"),
        capture(this.root, "INIT", initializer::init));
  }

  @Test
  void quiet_complete() throws IOException {
    System.setProperty(CONSOLE, "quiet");
    AppInitializer initializer = StartupConsoleFixtures.complete(this.root);

    assertEquals(lines(
        "Berlioz <version> started in <n> ms (mode dev) with 1 warning",
        "WARN Overlays    legacy overlay WEB-INF/overlays/search-1.2.zip is deprecated; package it as an overlay JAR"),
        capture(this.root, "INIT", initializer::init));

    assertEquals(lines(
        "Berlioz <version> stopped in <n> ms with 1 error",
        "FAIL Lifecycle   Listener failed to stop: java.lang.IllegalStateException: cannot stop (see logs)"),
        capture(this.root, "STOP", initializer::destroy));
  }

  @Test
  void quiet_withoutProblems_isOneLine() throws IOException {
    System.setProperty(CONSOLE, "quiet");
    AppInitializer initializer = StartupConsoleFixtures.empty(this.root);
    capture(this.root, "INIT", initializer::init);

    assertEquals(lines("Berlioz <version> stopped successfully in <n> ms"), capture(this.root, "STOP", initializer::destroy));
  }

  @Test
  void invalidConfigFolder_isNotPrintedRaw_andDefaultIsUsed() throws IOException {
    AppInitializer initializer = StartupConsoleFixtures.servletParameters(this.root,
        Map.of("config", "x\u001b[31m\nforged"));

    String console = capture(this.root, "INIT", initializer::init);

    assertTrue(console.contains("FAIL Config      invalid config folder name x [31m forged,"
        + " expected letters, digits and underscores; using config"), console);
    assertTrue(console.contains("OK   Services    [webinf]/config/services.xml"), console);
    assertTrue(console.chars().noneMatch(c -> c == 0x1b), console);
  }

  @Test
  void configFolderOutsideWebInf_defaultIsUsed() throws IOException {
    AppInitializer initializer = StartupConsoleFixtures.servletParameters(this.root, Map.of("config", "linked"));
    Path outside = java.nio.file.Files.createDirectories(this.root.resolve("outside"));
    java.nio.file.Files.writeString(outside.resolve("services.xml"), "<service-config version=\"1.0\"/>");
    try {
      java.nio.file.Files.createSymbolicLink(this.root.resolve("WEB-INF/linked"), outside);
    } catch (UnsupportedOperationException | IOException ex) {
      org.junit.jupiter.api.Assumptions.abort("Symbolic links are not supported: " + ex);
    }

    String console = capture(this.root, "INIT", initializer::init);

    assertTrue(console.contains("FAIL Config      config folder [webinf]/linked resolves outside WEB-INF;"
        + " using config"), console);
    assertTrue(console.contains("OK   Services    [webinf]/config/services.xml"), console);
  }

  @Test
  void appDataNotADirectory_webInfIsUsed() throws IOException {
    Path file = java.nio.file.Files.writeString(this.root.resolve("data.txt"), "");
    AppInitializer initializer = StartupConsoleFixtures.servletParameters(this.root, Map.of("appdata", file.toString()));

    String console = capture(this.root, "INIT", initializer::init);

    assertTrue(console.contains("FAIL AppData     cannot use the application data folder from servlet init-parameter appdata:"
        + " <root>/data.txt is not a directory; using [webinf]"), console);
  }

  @Test
  void everyListenerIsStarted_andStoppedInReverseOrder() throws IOException {
    java.nio.file.Files.createDirectories(this.root.resolve("WEB-INF"));
    Second.calls.clear();
    AppInitializer initializer = AppInitializer.newInstance(this.root.toFile(),
        new ArrayList<>(List.of(new Failing(), new Second(), new Third())));

    String init = capture(this.root, "INIT", initializer::init);
    String stop = capture(this.root, "STOP", initializer::destroy);

    assertTrue(init.contains(lines(
        "OK   Lifecycle   2 listeners started",
        "FAIL Lifecycle   Failing failed to start")), init);
    assertTrue(init.contains("Started in <n> ms with 3 errors and 2 warnings"), init);
    assertTrue(stop.contains("OK   Lifecycle   3 listeners stopped"), stop);
    List<String> calls = new ArrayList<>(Second.calls);
    assertEquals(List.of("start Second", "start Third", "stop Third", "stop Second"), calls);
  }

  @Test
  void listenerOutput_normal_isReportedInLifecycleSection() throws IOException {
    AppInitializer initializer = talking();

    String init = capture(this.root, "INIT", initializer::init);
    String stop = capture(this.root, "STOP", initializer::destroy);

    String lifecycle = lines(
        "OK   Lifecycle   1 listener started",
        "                 Opening Flint indexes",
        "WARN Lifecycle   Talking: index docs needs rebuilding",
        "Started in <n> ms with 2 errors and 3 warnings");
    assertTrue(init.contains(lifecycle), init);
    // Printed to standard output: as is, before the section
    assertTrue(init.indexOf("Printed as is\n") < init.indexOf(lifecycle), init);
    assertTrue(stop.contains(lines(
        "OK   Lifecycle   1 listener stopped",
        "                 Closing Flint indexes",
        "Stopped successfully in <n> ms")), stop);
  }

  @Test
  void listenerOutput_quiet_showsOnlyWarnings() throws IOException {
    System.setProperty(CONSOLE, "quiet");
    AppInitializer initializer = talking();

    String init = capture(this.root, "INIT", initializer::init);

    assertTrue(init.contains("WARN Lifecycle   Talking: index docs needs rebuilding\n"), init);
    assertFalse(init.contains("Opening Flint indexes"), init);
  }

  @Test
  void listenerOutput_verbose_followsTheOrderOfTheListeners() throws IOException {
    System.setProperty(CONSOLE, "verbose");
    AppInitializer initializer = talking();

    String init = capture(this.root, "INIT", initializer::init);

    assertTrue(init.contains(lines(
        "OK   Lifecycle   1 listener started",
        "                 Opening Flint indexes",
        "                 started Talking",
        "WARN Lifecycle   Talking: index docs needs rebuilding")), init);
  }

  @Test
  void listenerOutput_legacy_isPrintedWithThePrefix() throws IOException {
    System.setProperty(CONSOLE, "legacy");
    AppInitializer initializer = talking();

    String init = capture(this.root, "INIT", initializer::init);

    assertTrue(init.contains(lines(
        "Opening Flint indexes",
        "(!) index docs needs rebuilding",
        "Printed as is",
        "Lifecycle: started Talking")), init);
  }

  @Test
  void listenerOutput_controlCharacters_areReplaced() throws IOException {
    java.nio.file.Files.createDirectories(this.root.resolve("WEB-INF"));
    LifecycleListener listener = new LifecycleListener() {
      @Override public boolean start() {
        ListenerOutput.info("Opening \u001B[31mred\u0001 index");
        return true;
      }
      @Override public boolean stop() { return true; }
    };
    AppInitializer initializer = AppInitializer.newInstance(this.root.toFile(), new ArrayList<>(List.of(listener)));

    String init = capture(this.root, "INIT", initializer::init);

    assertTrue(init.contains("                 Opening  [31mred  index\n"), init);
  }

  @Test
  void standardOutput_isNotReplaced() throws IOException {
    AppInitializer initializer = talking();

    capture(this.root, "INIT", () -> {
      java.io.PrintStream before = System.out;
      initializer.init();
      assertSame(System.out, before);
      initializer.destroy();
      assertSame(System.out, before);
    });
  }

  private AppInitializer talking() throws IOException {
    java.nio.file.Files.createDirectories(this.root.resolve("WEB-INF"));
    return AppInitializer.newInstance(this.root.toFile(), new ArrayList<>(List.of(new Talking())));
  }

  /** A listener that reports its progress, and prints a line in the format of 0.14.7. */
  public static final class Talking implements LifecycleListener {
    @Override public boolean start() {
      ListenerOutput.info("Opening Flint indexes");
      ListenerOutput.warn("index docs needs rebuilding");
      System.out.println("[BERLIOZ_INIT] Printed as is");
      return true;
    }
    @Override public boolean stop() {
      ListenerOutput.info("Closing Flint indexes");
      return true;
    }
  }

  /** A listener that fails to start. */
  public static final class Failing implements LifecycleListener {
    @Override public boolean start() { return false; }
    @Override public boolean stop() { return true; }
  }

  /** A listener that starts, and records the calls of both listeners that start. */
  public static final class Second implements LifecycleListener {
    static final List<String> calls = new ArrayList<>();
    @Override public boolean start() { calls.add("start Second"); return true; }
    @Override public boolean stop() { calls.add("stop Second"); return true; }
  }

  /** A listener that starts. */
  public static final class Third implements LifecycleListener {
    @Override public boolean start() { Second.calls.add("start Third"); return true; }
    @Override public boolean stop() { Second.calls.add("stop Third"); return true; }
  }

  @Test
  void verbose_servletParameters() throws IOException {
    AppInitializer initializer = StartupConsoleFixtures.servletParameters(this.root, Map.of("console", "verbose"));

    assertEquals(lines(
        "Starting Berlioz <version>, Java <java>, TestServer/1.0",
        "     Root        <root>",
        "OK   Mode        staging (servlet init-parameter mode)",
        "OK   AppData     <root>/data (servlet init-parameter appdata)",
        "                 created",
        "OK   Overlays    none",
        "OK   Services    [webinf]/config/services.xml",
        "OK   Logging     no configuration file, simple uses its own configuration",
        "                 looked at [appdata]/config/logback-staging.xml (absent)",
        "                 looked at [webinf]/config/logback-staging.xml (absent)",
        "                 looked at [webinf]/config/logback.xml (absent)",
        "                 looked at [appdata]/config/log4j-staging.properties (absent)",
        "                 looked at [webinf]/config/log4j-staging.properties (absent)",
        "                 looked at [webinf]/config/log4j.properties (absent)",
        "WARN Logging     invalid berlioz.logging value, expected auto or native; using auto",
        "OK   Config      [webinf]/config/config.xml (1 property)",
        "                 berlioz.http.compression = true (default)",
        "                 berlioz.http.cache-control = private, no-cache (default)",
        "                 berlioz.http.server-timing = false (default)",
        "                 berlioz.http.service-header = false (default)",
        "                 berlioz.errors.handle = true (default)",
        "                 berlioz.errors.inline = true (config)",
        "                 berlioz.errors.stylesheet = (empty) (default)",
        "                 berlioz.errors.detail = minimal (default)",
        "                 berlioz.profile = false (default)",
        "                 berlioz.xslt.cache = manual (default)",
        "                 berlioz.xslt.sensitivity = error (default)",
        "                 berlioz.xml.parse-strict = false (default)",
        "                 berlioz.control.key = (empty) (default)",
        "                 berlioz.control.network = off (default)",
        "                 berlioz.nonce.attribute = berlioz-nonce (default)",
        "                 berlioz.nonce.enable = false (default)",
        "                 berlioz.redirect.allowed-hosts = (empty) (default)",
        "                 berlioz.redirect.trust-forwarded-headers = false (default)",
        "OK   Lifecycle   1 listener started",
        "                 started Listener",
        "FAIL Lifecycle   cannot create listener com.example.Missing: class not found",
        "Started in <n> ms with 1 error and 1 warning"),
        capture(this.root, "INIT", initializer::init));
  }

  @Test
  void verbose_stackTraces() throws IOException {
    System.setProperty(CONSOLE, "verbose");
    AppInitializer initializer = StartupConsoleFixtures.complete(this.root);
    capture(this.root, "INIT", initializer::init);

    String stop = capture(this.root, "STOP", initializer::destroy);
    assertTrue(stop.contains("FAIL Lifecycle   Listener failed to stop: java.lang.IllegalStateException: cannot stop (see logs)\n"
        + "                     at org.pageseeder.berlioz.servlet.StartupConsoleFixtures$Listener.stop("), stop);
    assertTrue(stop.matches("(?s).*\n                     \\.\\.\\. \\d+ more\n.*"), stop);
  }

  @Test
  void unexpectedException_reportIsPrinted_andExceptionRethrown() throws IOException {
    System.setProperty(CONSOLE, "quiet");
    AppInitializer initializer = StartupConsoleFixtures.servletParameters(this.root,
        Map.of("lifecycle-listener", BrokenListener.class.getName()));
    Error[] thrown = new Error[1];

    String init = capture(this.root, "INIT", () -> thrown[0] = assertThrows(ExceptionInInitializerError.class, initializer::init));
    assertTrue(thrown[0].getCause() instanceof IllegalStateException, String.valueOf(thrown[0]));
    // At quiet, the warnings kept until the end are printed after the summary
    assertEquals(lines(
        "Berlioz <version> failed to start after <n> ms: java.lang.ExceptionInInitializerError;"
            + " caused by java.lang.IllegalStateException: broken listener with 1 error and 1 warning",
        "WARN Logging     invalid berlioz.logging value, expected auto or native; using auto"),
        init.replaceAll("after \\d+ ms", "after <n> ms"));
  }

  /** A listener whose class cannot be initialized. */
  public static final class BrokenListener implements LifecycleListener {

    private static final boolean BROKEN = broken();

    private static boolean broken() {
      throw new IllegalStateException("broken listener");
    }

    @Override
    public boolean start() {
      return BROKEN;
    }

    @Override
    public boolean stop() {
      return true;
    }
  }

  @Test
  void invalidLevel_isAWarning() throws IOException {
    AppInitializer initializer = StartupConsoleFixtures.servletParameters(this.root, Map.of("console", "loud"));

    String init = capture(this.root, "INIT", initializer::init);
    assertTrue(init.contains("OK   Mode        staging (servlet init-parameter mode)\n"
        + "WARN Mode        invalid berlioz.console value, expected quiet, normal, verbose or legacy; using normal\n"), init);
    assertTrue(init.endsWith("Started in <n> ms with 1 error and 2 warnings\n"), init);
  }

}
