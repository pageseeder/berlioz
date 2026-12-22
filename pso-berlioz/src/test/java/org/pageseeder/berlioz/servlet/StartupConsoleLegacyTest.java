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
import static org.pageseeder.berlioz.servlet.StartupConsoleFixtures.capture;
import static org.pageseeder.berlioz.servlet.StartupConsoleFixtures.lines;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Pins the 0.14.7 startup and shutdown text, printed by <code>berlioz.console=legacy</code>
 * until 1.0.
 */
final class StartupConsoleLegacyTest {

  private static final String CONSOLE = "berlioz.console";

  @TempDir
  Path root;

  private String previous;

  @BeforeEach
  void setUp() {
    this.previous = System.getProperty(CONSOLE);
    System.setProperty(CONSOLE, "legacy");
  }

  @AfterEach
  void tearDown() {
    if (this.previous != null) System.setProperty(CONSOLE, this.previous);
    else System.clearProperty(CONSOLE);
    LoggingSetup.clear();
  }

  @Test
  void complete() throws IOException {
    AppInitializer initializer = StartupConsoleFixtures.complete(this.root);

    assertEquals(lines(
        "===============================================================",
        "Starting Berlioz <version>...",
        "Application base: <root>/WEB-INF",
        "Config folder: Using 'config'",
        "AppData: default to Web application /WEB-INF folder",
        "AppData: OK ---------------------------------------------------",
        "Mode: auto-detected modes configuration file.",
        "Mode: 'dev'",
        "Mode: OK ------------------------------------------------------",
        "Overlays: found '1' legacy overlay(s) in WEB-INF/overlays",
        "(!) Overlays: legacy overlay 'search-1.2.zip' is deprecated and will not be unpacked in Berlioz 1.0;"
            + " package it as an overlay JAR",
        "Overlays: unpacking 'search-1.2.zip'",
        "Overlays: 'search-1.2.zip' - 1 files unpacked",
        "Services: found config/services.xml",
        "Services: OK --------------------------------------------------",
        "Logging: no logging configured, looked for:",
        "Logging:   [webinf]/config/logback-dev.xml",
        "Logging:   [webinf]/config/logback.xml",
        "Logging:   [webinf]/config/log4j-dev.properties",
        "Logging:   [webinf]/config/log4j.properties",
        "Logging: DONE -------------------------------------------------",
        "Config: found [webinf]/config/config-dev.xml",
        "Config: found [webinf]/config/config.xml",
        "Config: loaded OK (3 properties found)",
        "Config: HTTP Compression = true",
        "Config: XSLT Caching = manual",
        "Config: XSLT Sensitivity = error",
        "Config: XML Strict Parse = false",
        "Config: XML Header Version = 1.0",
        "Config: OK ----------------------------------------------------",
        "Lifecycle: started Listener",
        "Lifecycle: OK -------------------------------------------------",
        "Done!",
        "==============================================================="),
        capture(this.root, "INIT", initializer::init));

    assertEquals(lines(
        "===============================================================",
        "Stopping Berlioz <version>...",
        "Application Base: <root>/WEB-INF",
        "Lifecycle: Invoking listeners",
        "(!) Unable to stop Lifecycle listener: Listener",
        "Bye now!",
        "==============================================================="),
        capture(this.root, "STOP", initializer::destroy));
  }

  @Test
  void empty() throws IOException {
    AppInitializer initializer = StartupConsoleFixtures.empty(this.root);

    assertEquals(lines(
        "===============================================================",
        "Starting Berlioz <version>...",
        "Application base: <root>/WEB-INF",
        "(!) Unable to setup application config folder",
        "(!) The specified config folder '/WEB-INF/config' does not exist.",
        "AppData: default to Web application /WEB-INF folder",
        "AppData: OK ---------------------------------------------------",
        "(!) Unable to list config files!",
        "Mode: defaulting to default",
        "Mode: 'default'",
        "Mode: OK ------------------------------------------------------",
        "(!) Could not find config/services.xml",
        "Services: FAIL ------------------------------------------------",
        "Logging: no logging configured, looked for:",
        "Logging:   [webinf]/config/logback-default.xml",
        "Logging:   [webinf]/config/logback.xml",
        "Logging:   [webinf]/config/log4j-default.properties",
        "Logging:   [webinf]/config/log4j.properties",
        "Logging: DONE -------------------------------------------------",
        "(!) Could not find config.xml, config.properties, config-default.xml or config-default.properties",
        "Config: FAIL --------------------------------------------------",
        "Lifecycle: OK (No listeners)",
        "Done!",
        "==============================================================="),
        capture(this.root, "INIT", initializer::init));

    assertEquals(lines(
        "===============================================================",
        "Stopping Berlioz <version>...",
        "Application Base: <root>/WEB-INF",
        "Lifecycle: OK (No listener)",
        "Bye now!",
        "==============================================================="),
        capture(this.root, "STOP", initializer::destroy));
  }

  @Test
  void servletParameters() throws IOException {
    AppInitializer initializer = StartupConsoleFixtures.servletParameters(this.root, Map.of());

    assertEquals(lines(
        "===============================================================",
        "Starting Berlioz <version>...",
        "Application base: <root>/WEB-INF",
        "Config folder: Using 'config'",
        "AppData: defined with servlet init-parameter 'appdata'",
        "AppData: created specified appdata folder",
        "AppData: '<root>/data'",
        "AppData: OK ---------------------------------------------------",
        "Mode: defined with servlet init-parameter 'mode'",
        "Mode: 'staging'",
        "Mode: OK ------------------------------------------------------",
        "Services: found config/services.xml",
        "Services: OK --------------------------------------------------",
        "Logging: option defined with servlet init-parameter 'logging'",
        "(!) Logging: invalid 'berlioz.logging' value, expected 'auto' or 'native'; using 'auto'",
        "Logging: no logging configured, looked for:",
        "Logging:   [appdata]/config/logback-staging.xml",
        "Logging:   [webinf]/config/logback-staging.xml",
        "Logging:   [webinf]/config/logback.xml",
        "Logging:   [appdata]/config/log4j-staging.properties",
        "Logging:   [webinf]/config/log4j-staging.properties",
        "Logging:   [webinf]/config/log4j.properties",
        "Logging: DONE -------------------------------------------------",
        "Lifecycle: (!) Unable to find class for listener:",
        "  com.example.Missing",
        "Config: found [webinf]/config/config.xml",
        "Config: loaded OK (1 properties found)",
        "Config: HTTP Compression = true",
        "Config: XSLT Caching = manual",
        "Config: XSLT Sensitivity = error",
        "Config: XML Strict Parse = false",
        "Config: XML Header Version = 1.0",
        "Config: OK ----------------------------------------------------",
        "Lifecycle: started Listener",
        "Lifecycle: OK -------------------------------------------------",
        "Done!",
        "==============================================================="),
        capture(this.root, "INIT", initializer::init));
  }

}
