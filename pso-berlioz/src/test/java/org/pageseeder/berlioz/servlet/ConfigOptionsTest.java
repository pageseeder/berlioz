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
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.pageseeder.berlioz.servlet.StartupReport.Kind;
import org.pageseeder.berlioz.servlet.StartupReport.Section;

class ConfigOptionsTest {

  private static List<String> report(String mode, Map<String, String> properties, Kind kind) {
    StartupReport report = new StartupReport("[BERLIOZ_INIT]", ConsoleLevel.NORMAL, new ConsoleStyle(false), line -> {});
    ConfigOptions.report(report, mode, properties::get);
    return report.entries(Section.CONFIG).stream().filter(e -> e.kind() == kind)
        .map(StartupReport.Entry::message).collect(Collectors.toList());
  }

  @Test
  void defaults_noDetailNoWarning() {
    assertEquals(List.of(), report("production", Map.of(), Kind.DETAIL));
    assertEquals(List.of(), report("production", Map.of(), Kind.WARN));
    List<String> verbose = report("production", Map.of(), Kind.VERBOSE);
    assertTrue(verbose.contains("berlioz.xslt.cache = manual (default)"), verbose.toString());
    // Deprecated options are not listed when they are not set
    assertFalse(verbose.stream().anyMatch(line -> line.startsWith("berlioz.xml.header.version")), verbose.toString());
  }

  @Test
  void deviations_areDetails() {
    Map<String, String> properties = Map.of("berlioz.xslt.cache", "auto", "berlioz.profile", "FALSE");
    assertEquals(List.of("berlioz.xslt.cache = auto"), report("dev", properties, Kind.DETAIL));
    assertTrue(report("dev", properties, Kind.VERBOSE).contains("berlioz.profile = FALSE (config)"));
  }

  @Test
  void deprecatedOptionSet_isAWarning() {
    List<String> warnings = report("dev", Map.of("berlioz.xml.header.version", "1.0"), Kind.WARN);
    assertEquals(List.of("berlioz.xml.header.version is deprecated since 0.14.0 and will be removed in 1.0"), warnings);
  }

  @Test
  void relaxedSecurity_isAWarning() {
    Map<String, String> properties = Map.of(
        "berlioz.errors.detail", "full",
        "berlioz.control.key", "s3cret",
        "berlioz.control.network", "lan",
        "berlioz.redirect.trust-forwarded-headers", "true");
    List<String> warnings = report("production", properties, Kind.WARN);
    // A control key is not a warning, even outside the dev mode
    assertEquals(3, warnings.size(), warnings.toString());
    assertFalse(warnings.toString().contains("berlioz.control.key"), warnings.toString());
    assertTrue(warnings.get(0).startsWith("berlioz.errors.detail = full:"), warnings.toString());
    // The key is never printed
    List<String> all = new ArrayList<>(warnings);
    all.addAll(report("production", properties, Kind.DETAIL));
    assertTrue(all.contains("berlioz.control.key = (set)"), all.toString());
    assertFalse(all.toString().contains("s3cret"), all.toString());
  }

  @Test
  void controlSettings_inDevMode_areNotWarnings() {
    Map<String, String> properties = Map.of("berlioz.control.key", "dev", "berlioz.control.network", "loopback");
    assertEquals(List.of(), report("dev", properties, Kind.WARN));
  }
}
