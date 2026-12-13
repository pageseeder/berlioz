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

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ConsoleLevelTest {

  @Test
  void parse_knownValues() {
    List<String> warnings = new ArrayList<>();
    assertEquals(ConsoleLevel.NORMAL, ConsoleLevel.parse(null, warnings::add));
    assertEquals(ConsoleLevel.QUIET, ConsoleLevel.parse("quiet", warnings::add));
    assertEquals(ConsoleLevel.NORMAL, ConsoleLevel.parse(" normal ", warnings::add));
    assertEquals(ConsoleLevel.VERBOSE, ConsoleLevel.parse("verbose", warnings::add));
    assertEquals(ConsoleLevel.LEGACY, ConsoleLevel.parse("legacy", warnings::add));
    assertTrue(warnings.isEmpty(), warnings.toString());
  }

  @Test
  void parse_unknownValue_isNormalAndNotEchoed() {
    List<String> warnings = new ArrayList<>();
    assertEquals(ConsoleLevel.NORMAL, ConsoleLevel.parse("VERBOSE\u001b[31m", warnings::add));
    assertEquals(ConsoleLevel.NORMAL, ConsoleLevel.parse("", warnings::add));
    assertEquals(2, warnings.size());
    assertFalse(warnings.get(0).contains("VERBOSE"), warnings.get(0));
  }

  @Test
  void systemProperty_isRead(@TempDir Path root) {
    String previous = System.getProperty("berlioz.console");
    try {
      System.setProperty("berlioz.console", "quiet");
      AppInitializer.Setting setting = AppInitializer.newInstance(root.toFile(), List.of()).setting(AppInitializer.Option.CONSOLE);
      assertEquals("quiet", setting.value());
      assertEquals("system property berlioz.console", ConsoleStyle.plain(setting.origin()));
      assertEquals("", setting.legacy());
    } finally {
      if (previous != null) System.setProperty("berlioz.console", previous);
      else System.clearProperty("berlioz.console");
    }
  }
}
