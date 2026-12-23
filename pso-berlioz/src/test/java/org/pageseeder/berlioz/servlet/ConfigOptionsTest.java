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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.pageseeder.berlioz.servlet.StartupReport.Kind;
import org.pageseeder.berlioz.servlet.StartupReport.Section;

class ConfigOptionsTest {

  private static List<String> report(Map<String, String> properties, Kind kind) {
    // Set unless a test is about it, as Berlioz warns when it is not
    Map<String, String> all = new HashMap<>(properties);
    all.putIfAbsent("berlioz.errors.inline", "true");
    return reportAsIs(all, kind);
  }

  private static List<String> reportAsIs(Map<String, String> properties, Kind kind) {
    StartupReport report = new StartupReport("[BERLIOZ_INIT]", ConsoleLevel.NORMAL, new ConsoleStyle(false), line -> {});
    ConfigOptions.report(report, properties::get);
    return report.entries(Section.CONFIG).stream().filter(e -> e.kind() == kind)
        .map(StartupReport.Entry::message).collect(Collectors.toList());
  }

  @Test
  void defaults_noDetailNoWarning() {
    assertEquals(List.of(), report(Map.of(), Kind.DETAIL));
    assertEquals(List.of(), report(Map.of(), Kind.WARN));
    List<String> verbose = report(Map.of(), Kind.VERBOSE);
    assertTrue(verbose.contains("berlioz.http.cache-control = private, no-cache (default)"), verbose.toString());
    assertTrue(verbose.contains("berlioz.xslt.cache = manual (default)"), verbose.toString());
    // Deprecated options are not listed when they are not set
    assertFalse(verbose.stream().anyMatch(line -> line.startsWith("berlioz.xml.header.version")), verbose.toString());
  }

  @Test
  void deviations_areDetails() {
    Map<String, String> properties = Map.of("berlioz.xslt.cache", "auto", "berlioz.profile", "FALSE");
    assertEquals(List.of("berlioz.xslt.cache = auto"), report(properties, Kind.DETAIL));
    assertTrue(report(properties, Kind.VERBOSE).contains("berlioz.profile = FALSE (config)"));
  }

  @Test
  void deprecatedOptionSet_isAWarning() {
    List<String> warnings = report(Map.of("berlioz.xml.header.version", "1.0"), Kind.WARN);
    assertEquals(List.of("berlioz.xml.header.version is deprecated since 0.14.0 and will be removed in 1.0"), warnings);
  }

  @Test
  void inlineNotSet_isAWarning() {
    assertEquals(List.of("berlioz.errors.inline is not set. The default changes from true to false in 0.15.0."
            + " Set it explicitly to true or false."),
        reportAsIs(Map.of(), Kind.WARN));
  }

  @Test
  void inlineSet_noWarning() {
    assertEquals(List.of(), reportAsIs(Map.of("berlioz.errors.inline", "true"), Kind.WARN));
    assertEquals(List.of(), reportAsIs(Map.of("berlioz.errors.inline", "false"), Kind.WARN));
    assertEquals(List.of("berlioz.errors.inline = false"), reportAsIs(Map.of("berlioz.errors.inline", "false"), Kind.DETAIL));
  }

  @Test
  void generatorCatchOnly_isAWarningWithTheValueToUse() {
    for (String value : List.of("true", "false")) {
      Map<String, String> properties = Map.of("berlioz.errors.generator-catch", value);
      assertEquals(List.of("berlioz.errors.generator-catch is deprecated since 0.14.10 and will be removed in 1.0;"
          + " use berlioz.errors.inline = " + value), reportAsIs(properties, Kind.WARN));
      // The default is not reported: it is not the value used
      assertFalse(reportAsIs(properties, Kind.VERBOSE).stream().anyMatch(line -> line.startsWith("berlioz.errors.inline")));
    }
  }

  @Test
  void generatorCatchAndInline_isAWarning() {
    Map<String, String> properties = Map.of("berlioz.errors.generator-catch", "true", "berlioz.errors.inline", "false");
    assertEquals(List.of("berlioz.errors.generator-catch is ignored because berlioz.errors.inline is set; remove it"),
        reportAsIs(properties, Kind.WARN));
    assertEquals(List.of("berlioz.errors.inline = false"), reportAsIs(properties, Kind.DETAIL));
  }

  @Test
  void errorDetail_isParsedLikeErrorResponses() {
    // An unknown value means minimal: it is not reported as relaxing security
    Map<String, String> unknown = Map.of("berlioz.errors.detail", "bogus");
    assertEquals(List.of(), report(unknown, Kind.INFO));
    assertEquals(List.of("berlioz.errors.detail = bogus"), report(unknown, Kind.DETAIL));
    assertEquals(List.of(), report(Map.of("berlioz.errors.detail", "Minimal"), Kind.INFO));
    // Error responses ignore case
    List<String> info = report(Map.of("berlioz.errors.detail", "Standard"), Kind.INFO);
    assertEquals(1, info.size(), info.toString());
    assertTrue(info.get(0).startsWith("berlioz.errors.detail = Standard:"), info.toString());
  }

  @Test
  void relaxedSecurity_isInformation() {
    Map<String, String> properties = Map.of(
        "berlioz.errors.detail", "full",
        "berlioz.control.key", "s3cret",
        "berlioz.control.network", "lan",
        "berlioz.redirect.trust-forwarded-headers", "true");
    assertEquals(List.of(), report(properties, Kind.WARN));
    List<String> info = report(properties, Kind.INFO);
    // A control key is not reported: it is the intended way to authorize control in production
    assertEquals(3, info.size(), info.toString());
    assertFalse(info.toString().contains("berlioz.control.key"), info.toString());
    assertTrue(info.get(0).startsWith("berlioz.errors.detail = full:"), info.toString());
    assertTrue(info.get(1).startsWith("berlioz.control.network = lan:"), info.toString());
    // Options reported as information are not repeated as details
    List<String> details = report(properties, Kind.DETAIL);
    assertEquals(List.of("berlioz.control.key = (set)"), details);
    // The key is never printed
    List<String> all = new ArrayList<>(info);
    all.addAll(details);
    assertTrue(all.contains("berlioz.control.key = (set)"), all.toString());
    assertFalse(all.toString().contains("s3cret"), all.toString());
  }
}
