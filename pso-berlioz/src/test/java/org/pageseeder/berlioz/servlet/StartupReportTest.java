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

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.pageseeder.berlioz.servlet.StartupReport.Section;
import org.slf4j.Logger;

class StartupReportTest {

  private static final String P = "[BERLIOZ_INIT]";
  private static final String GRAY_P = "\u001B[90m[BERLIOZ_INIT]\u001B[0m";

  private final List<String> out = new ArrayList<>();

  private StartupReport report(ConsoleLevel level, ConsoleStyle style) {
    return new StartupReport(P, level, style, this.out::add);
  }

  private static void sample(StartupReport report) {
    report.warn(Section.CONFIG, "berlioz.errors.detail = full: error responses include exception details");
    report.detail(Section.CONFIG, "berlioz.xslt.cache = auto");
    report.verbose(Section.CONFIG, "berlioz.profile = false (default)");
    report.ok(Section.CONFIG, "[webinf]/config/config-dev.xml (14 properties)");
  }

  @Test
  void normal_statusFirst_thenDetails_thenProblems() {
    StartupReport report = report(ConsoleLevel.NORMAL, new ConsoleStyle(false));
    sample(report);
    report.flush(Section.CONFIG);
    report.finish("Started in 1 ms", "summary");
    assertEquals(List.of(
        P + " OK   Config      [webinf]/config/config-dev.xml (14 properties)",
        P + "                  berlioz.xslt.cache = auto",
        P + " WARN Config      berlioz.errors.detail = full: error responses include exception details",
        P + " Started in 1 ms with 1 warning"), this.out);
  }

  @Test
  void info_isAStatusLine_notCountedAsAProblem() {
    StartupReport report = report(ConsoleLevel.NORMAL, new ConsoleStyle(false));
    report.info(Section.CONFIG, "berlioz.control.network = loopback: control parameters are authorized by client address");
    report.ok(Section.CONFIG, "[webinf]/config/config-local.xml (3 properties)");
    report.flush(Section.CONFIG);
    report.finish("Started in 1 ms", "summary");
    assertEquals(0, report.warnings());
    assertEquals(List.of(
        P + " OK   Config      [webinf]/config/config-local.xml (3 properties)",
        P + " INFO Config      berlioz.control.network = loopback: control parameters are authorized by client address",
        P + " Started in 1 ms"), this.out);
  }

  @Test
  void quiet_keepsInfo() {
    StartupReport report = report(ConsoleLevel.QUIET, new ConsoleStyle(false));
    report.ok(Section.CONFIG, "[webinf]/config/config-local.xml (3 properties)");
    report.info(Section.CONFIG, "berlioz.errors.detail = full: error responses include exception details");
    report.finish("Started", "Berlioz started");
    assertEquals(List.of(
        P + " Berlioz started",
        P + " INFO Config      berlioz.errors.detail = full: error responses include exception details"), this.out);
  }

  @Test
  void verbose_includesVerboseDetails() {
    StartupReport report = report(ConsoleLevel.VERBOSE, new ConsoleStyle(false));
    sample(report);
    report.flush(Section.CONFIG);
    assertEquals(P + "                  berlioz.profile = false (default)", this.out.get(2));
  }

  @Test
  void quiet_summaryThenProblems() {
    StartupReport report = report(ConsoleLevel.QUIET, new ConsoleStyle(false));
    report.header("Root", "/work/app");
    report.ok(Section.MODE, "dev");
    sample(report);
    report.fail(Section.SERVICES, "no service configuration").detail("kept at quiet").verbose("not at quiet");
    report.flush(Section.MODE, Section.SERVICES);
    assertEquals(List.of(), this.out);
    report.finish("Started", "Berlioz started");
    assertEquals(List.of(
        P + " Berlioz started with 1 error and 1 warning",
        P + " FAIL Services    no service configuration",
        P + "                  kept at quiet",
        P + " WARN Config      berlioz.errors.detail = full: error responses include exception details"), this.out);
  }

  @Test
  void header_isAlignedWithSectionLabels() {
    report(ConsoleLevel.NORMAL, new ConsoleStyle(false)).header("Root", "/work/app");
    report(ConsoleLevel.NORMAL, new ConsoleStyle(true, true)).header("Root", "/work/app");
    assertEquals(List.of(
        P + "      Root        /work/app",
        GRAY_P + "   Root        /work/app"), this.out);
  }

  @Test
  void legacy_onlyLegacyLines() {
    StartupReport report = report(ConsoleLevel.LEGACY, new ConsoleStyle(false));
    report.legacy("Mode: OK ---");
    report.header("Root", "/work/app");
    sample(report);
    report.finish("Started", "summary");
    assertEquals(List.of(P + " Mode: OK ---"), this.out);
  }

  /**
   * Returns a logger that records the level and the arguments of each message.
   */
  private static Logger recorder(List<String> logged) {
    return (Logger) Proxy.newProxyInstance(Logger.class.getClassLoader(), new Class<?>[] {Logger.class}, (proxy, m, args) -> {
      if (("warn".equals(m.getName()) || "error".equals(m.getName())) && args != null && args.length == 3) {
        logged.add(m.getName() + " " + args[1] + ": " + args[2]);
      }
      return m.getReturnType() == void.class ? null : ServletTestSupport.defaultValue(m.getReturnType());
    });
  }

  @Test
  void legacy_logsProblemsAndInformation_onceLoggingIsReady() {
    List<String> logged = new ArrayList<>();
    StartupReport report = new StartupReport(P, ConsoleLevel.LEGACY, new ConsoleStyle(false), this.out::add, recorder(logged));
    report.warn(Section.LOGGING, "before logging");
    report.loggingReady();
    report.info(Section.CONFIG, "berlioz.control.network = lan: unsafe");
    report.warn(Section.CONFIG, "berlioz.xml.header.version is deprecated");
    report.fail(Section.LIFECYCLE, "Listener failed to start");
    report.ok(Section.CONFIG, "config.xml");
    report.detail(Section.CONFIG, "berlioz.xslt.cache = auto");
    report.finish("Started", "summary");
    assertEquals(List.of(), this.out);
    assertEquals(List.of(
        "warn Config: berlioz.control.network = lan: unsafe",
        "warn Config: berlioz.xml.header.version is deprecated",
        "error Lifecycle: Listener failed to start"), logged);
  }

  @Test
  void otherLevels_doNotLogProblemsWithoutException() {
    List<String> logged = new ArrayList<>();
    StartupReport report = new StartupReport(P, ConsoleLevel.NORMAL, new ConsoleStyle(false), this.out::add, recorder(logged));
    report.loggingReady();
    report.warn(Section.CONFIG, "berlioz.xml.header.version is deprecated");
    assertEquals(List.of(), logged);
  }

  @Test
  void abort_printsPendingSections_thenException() {
    StartupReport report = report(ConsoleLevel.NORMAL, new ConsoleStyle(false));
    report.warn(Section.LOGGING, "pending warning");
    report.abort("Failed to start after 1 ms", "summary", new IllegalStateException("broken"));
    assertEquals(List.of(
        P + " WARN Logging     pending warning",
        P + " Failed to start after 1 ms: java.lang.IllegalStateException: broken with 1 error and 1 warning"), this.out);
  }

  @Test
  void abort_quiet_printsSummaryThenProblems() {
    StartupReport report = report(ConsoleLevel.QUIET, new ConsoleStyle(false));
    report.warn(Section.LOGGING, "pending warning");
    report.flush(Section.LOGGING);
    report.abort("last", "Berlioz failed to start", new IllegalStateException("broken"));
    assertEquals(List.of(
        P + " Berlioz failed to start: java.lang.IllegalStateException: broken with 1 error and 1 warning",
        P + " WARN Logging     pending warning"), this.out);
  }

  @Test
  void abort_legacy_printsNothing() {
    StartupReport report = report(ConsoleLevel.LEGACY, new ConsoleStyle(false));
    report.abort("last", "summary", new IllegalStateException("broken"));
    assertEquals(List.of(), this.out);
  }

  @Test
  void otherLevels_ignoreLegacyLines() {
    StartupReport report = report(ConsoleLevel.NORMAL, new ConsoleStyle(false));
    report.legacy("Mode: OK ---");
    assertEquals(List.of(), this.out);
  }

  @Test
  void colorsAndSymbols_statusAndSectionAreColored() {
    StartupReport report = report(ConsoleLevel.NORMAL, new ConsoleStyle(true, true));
    report.header("Root", "/work/app");
    sample(report);
    report.fail(Section.LIFECYCLE, "Listener failed to start");
    report.finish("Started in 1 ms", "summary");
    assertEquals(List.of(
        GRAY_P + "   Root        /work/app",
        GRAY_P + " \u001B[92m✓ Config\u001B[0m      [webinf]/config/config-dev.xml (14 properties)",
        GRAY_P + "               berlioz.xslt.cache = auto",
        GRAY_P + " \u001B[93m! Config\u001B[0m      berlioz.errors.detail = full: error responses include exception details",
        GRAY_P + " \u001B[31m✗ Lifecycle\u001B[0m   Listener failed to start",
        GRAY_P + " \u001B[1;38;5;205mStarted in 1 ms\u001B[0m with \u001B[31m1 error\u001B[0m and \u001B[93m1 warning\u001B[0m"), this.out);
  }

  @Test
  void lastLine_isPink_problemsAreColored() {
    report(ConsoleLevel.NORMAL, new ConsoleStyle(true, true)).finish("Started", "summary");
    StartupReport warned = report(ConsoleLevel.NORMAL, new ConsoleStyle(true, true));
    warned.warn(Section.MODE, "careful");
    warned.warn(Section.CONFIG, "careful");
    warned.finish("Started", "summary");
    assertEquals(GRAY_P + " \u001B[1;38;5;205mStarted\u001B[0m", this.out.get(0));
    assertEquals(GRAY_P + " \u001B[1;38;5;205mStarted\u001B[0m with \u001B[93m2 warnings\u001B[0m", this.out.get(3));
  }

  @Test
  void lastLine_aborted_isRed() {
    StartupReport report = report(ConsoleLevel.NORMAL, new ConsoleStyle(true, true));
    report.abort("Failed to start after 1 ms", "summary", new IllegalStateException("broken"));
    assertEquals(GRAY_P + " \u001B[31mFailed to start after 1 ms: java.lang.IllegalStateException: broken with 1 error\u001B[0m",
        this.out.get(this.out.size() - 1));
  }

  @Test
  void withoutPrimary_firstProblemComesFirst() {
    StartupReport report = report(ConsoleLevel.NORMAL, new ConsoleStyle(false));
    report.fail(Section.LOGGING, "cannot load a.xml");
    report.detail(Section.LOGGING, "logging to the console");
    report.warn(Section.LOGGING, "b.xml ignored");
    report.flush(Section.LOGGING);
    assertEquals(List.of(
        P + " FAIL Logging     cannot load a.xml",
        P + "                  logging to the console",
        P + " WARN Logging     b.xml ignored"), this.out);
  }

  @Test
  void exception_oneLineAtNormal() {
    StartupReport report = report(ConsoleLevel.NORMAL, new ConsoleStyle(false));
    report.fail(Section.LIFECYCLE, "X failed to start", new IllegalStateException("outer", new java.io.IOException("inner")));
    report.flush(Section.LIFECYCLE);
    assertEquals(List.of(P + " FAIL Lifecycle   X failed to start: java.lang.IllegalStateException: outer;"
        + " caused by java.io.IOException: inner"), this.out);
  }

  @Test
  void oneLine_isSafeAndBounded() {
    Exception a = new Exception("line\nbreak\u001b[31m with https://user:s3cret@example.org");
    Exception b = new RuntimeException((String) null, a);
    a.initCause(b);
    String line = StartupReport.oneLine(b);
    assertEquals("java.lang.RuntimeException; caused by java.lang.Exception: line break [31m with https://user:[REDACTED]@example.org", line);
    assertFalse(line.contains("\n"));
  }

  @Test
  void plural() {
    assertEquals("1 listener", StartupReport.plural(1, "listener"));
    assertEquals("0 listeners", StartupReport.plural(0, "listener"));
    assertEquals("2 listeners", StartupReport.plural(2, "listener"));
  }
  @Test
  void banner_titleStandsOut_factsDoNot() {
    report(ConsoleLevel.NORMAL, new ConsoleStyle(true, true)).banner("Starting Berlioz 1.0", " \u00B7 Java 17");
    report(ConsoleLevel.NORMAL, new ConsoleStyle(false)).banner("Starting Berlioz 1.0", ", Java 17");
    report(ConsoleLevel.QUIET, new ConsoleStyle(false)).banner("Starting Berlioz 1.0", ", Java 17");
    assertEquals(List.of(
        GRAY_P + " \u001B[1;38;5;205mStarting Berlioz 1.0\u001B[0m \u00B7 Java 17",
        P + " Starting Berlioz 1.0, Java 17"), this.out);
  }

  @Test
  void values_areLavenderInStatusAndDetails_plainOtherwise() {
    StartupReport colored = report(ConsoleLevel.NORMAL, new ConsoleStyle(true, true));
    colored.ok(Section.MODE, StartupReport.code("dev") + " (berlioz.mode)").detail(StartupReport.code("x") + " = 1");
    colored.flush(Section.MODE);
    StartupReport plain = report(ConsoleLevel.NORMAL, new ConsoleStyle(false));
    StartupReport.Entry entry = plain.ok(Section.MODE, StartupReport.code("dev") + " (berlioz.mode)");
    plain.flush(Section.MODE);
    assertEquals(List.of(
        GRAY_P + " \u001B[92m\u2713 Mode\u001B[0m        \u001B[38;5;147mdev\u001B[0m (berlioz.mode)",
        GRAY_P + "               \u001B[38;5;147mx\u001B[0m = 1",
        P + " OK   Mode        dev (berlioz.mode)"), this.out);
    assertEquals("dev (berlioz.mode)", entry.message());
  }

}
