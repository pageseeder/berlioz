/*
 * Copyright 2015 Allette Systems (Australia)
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
package org.pageseeder.berlioz;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Test class for the global settings
 *
 * @author Christophe Lauret
 *
 * @version 0.10.3
 * @since 0.10.3
 */
@SuppressWarnings({"deprecated", "java:S1874"})
final class GlobalSettingsTest {

  @BeforeEach
  void setup() {
    File webinf = new File("src/test/resources/org/pageseeder/berlioz");
    System.out.println(webinf.getAbsolutePath());
    InitEnvironment env = InitEnvironment.create(webinf).mode("default");
    GlobalSettings.setup(env);
  }

  /**
   * <string sample="hello" empty=""/>
   */
  @Test
  void testGet_String() {
    // Value is "hello" -> "hello"
    Assertions.assertEquals("hello", GlobalSettings.get("test.string.sample"));
    Assertions.assertEquals("hello", GlobalSettings.get("test.string.sample", "byebye"));
    // Value is empty ("") -> ""
    Assertions.assertEquals("", GlobalSettings.get("test.string.empty"));
    Assertions.assertEquals("", GlobalSettings.get("test.string.empty", "fallback-1"));
    // Value is undefined (null) -> default
    Assertions.assertNull(GlobalSettings.get("test.string.undefined"));
    Assertions.assertEquals("fallback-2", GlobalSettings.get("test.string.undefined", "fallback-2"));
  }

  @Test
  void testGet_Boolean_TrueAndFalse() {
    Assertions.assertEquals("true", GlobalSettings.get("test.boolean.true"));
    Assertions.assertTrue(GlobalSettings.get("test.boolean.true", true));
    Assertions.assertTrue(GlobalSettings.get("test.boolean.true", false));
    Assertions.assertEquals("false", GlobalSettings.get("test.boolean.false"));
    Assertions.assertFalse(GlobalSettings.get("test.boolean.false", true));
    Assertions.assertFalse(GlobalSettings.get("test.boolean.false", false));
  }

  @Test
  void testGet_Boolean_Invalid() {
    Assertions.assertTrue(GlobalSettings.get("test.boolean.invalid", true));
    Assertions.assertFalse(GlobalSettings.get("test.boolean.invalid", false));
    Assertions.assertEquals("True", GlobalSettings.get("test.boolean.invalid-true"));
    Assertions.assertTrue(GlobalSettings.get("test.boolean.invalid-true", true));
    Assertions.assertFalse(GlobalSettings.get("test.boolean.invalid-true", false));
    Assertions.assertEquals("FALSE", GlobalSettings.get("test.boolean.invalid-false"));
    Assertions.assertTrue(GlobalSettings.get("test.boolean.invalid-false", true));
    Assertions.assertFalse(GlobalSettings.get("test.boolean.invalid-false", false));
    Assertions.assertEquals("yes", GlobalSettings.get("test.boolean.invalid-yes"));
    Assertions.assertTrue(GlobalSettings.get("test.boolean.invalid-yes", true));
    Assertions.assertFalse(GlobalSettings.get("test.boolean.invalid-yes", false));
    Assertions.assertEquals("no", GlobalSettings.get("test.boolean.invalid-no"));
    Assertions.assertTrue(GlobalSettings.get("test.boolean.invalid-no", true));
    Assertions.assertFalse(GlobalSettings.get("test.boolean.invalid-no", false));
  }

  @Test
  void testGet_Boolean_EmptyAndUndefined() {
    Assertions.assertEquals("", GlobalSettings.get("test.boolean.empty"));
    Assertions.assertTrue(GlobalSettings.get("test.boolean.empty", true));
    Assertions.assertFalse(GlobalSettings.get("test.boolean.empty", false));
    Assertions.assertNull(GlobalSettings.get("test.boolean.undefined"));
    Assertions.assertTrue(GlobalSettings.get("test.boolean.undefined", true));
    Assertions.assertFalse(GlobalSettings.get("test.boolean.undefined", false));
  }

  /**
   * <int valid="123" toolarge="129999999999999999999999" invalid="not_an_int" empty=""/>
   */
  @Test
  void testGet_Int() {
    // Value is a number
    Assertions.assertEquals("123", GlobalSettings.get("test.int.valid"));
    Assertions.assertEquals(123, GlobalSettings.get("test.int.valid", 777));
    // Value is larger than MAX_INTEGER
    Assertions.assertEquals(777, GlobalSettings.get("test.int.toolarge", 777));
    // Value is not an integer
    Assertions.assertEquals(777, GlobalSettings.get("test.int.invalid", 777));
    // Value is empty
    Assertions.assertEquals("", GlobalSettings.get("test.int.empty"));
    Assertions.assertEquals(777, GlobalSettings.get("test.int.empty", 777));
    Assertions.assertEquals(777, GlobalSettings.get("test.int.empty", 777));
    // Value is undefined (null)
    Assertions.assertNull(GlobalSettings.get("test.int.undefined"));
    Assertions.assertEquals(777, GlobalSettings.get("test.int.undefined", 777));
    Assertions.assertEquals(777, GlobalSettings.get("test.int.undefined", 777));
  }

  @Test
  void testResolveValue_SystemProperty() {
    System.setProperty("BERLIOZ_TEST_PROP", "from-sysprop");
    try {
      Assertions.assertEquals("from-sysprop", GlobalSettings.resolveValue("${BERLIOZ_TEST_PROP}"));
      Assertions.assertEquals("from-sysprop", GlobalSettings.resolveValue("${BERLIOZ_TEST_PROP:fallback}"));
      Assertions.assertEquals("prefix-from-sysprop-suffix", GlobalSettings.resolveValue("prefix-${BERLIOZ_TEST_PROP}-suffix"));
    } finally {
      System.clearProperty("BERLIOZ_TEST_PROP");
    }
  }

  @Test
  void testResolveValue_EnvironmentVariable() {
    // PATH is available on all platforms
    String path = System.getenv("PATH");
    Assertions.assertNotNull(path);
    Assertions.assertEquals(path, GlobalSettings.resolveValue("${PATH}"));
    Assertions.assertEquals(path, GlobalSettings.resolveValue("${PATH:fallback}"));
  }

  @Test
  void testResolveValue_DefaultValue() {
    Assertions.assertEquals("my-default", GlobalSettings.resolveValue("${BERLIOZ_UNDEFINED_VAR_12345:my-default}"));
    Assertions.assertEquals("", GlobalSettings.resolveValue("${BERLIOZ_UNDEFINED_VAR_12345:}"));
  }

  @Test
  void testResolveValue_UnresolvedKeptAsIs() {
    Assertions.assertEquals("${BERLIOZ_UNDEFINED_VAR_12345}", GlobalSettings.resolveValue("${BERLIOZ_UNDEFINED_VAR_12345}"));
  }

  @Test
  void testResolveValue_NoTokens() {
    Assertions.assertEquals("plain-value", GlobalSettings.resolveValue("plain-value"));
    Assertions.assertEquals("", GlobalSettings.resolveValue(""));
  }

  @Test
  void testResolveValue_MultipleTokens() {
    System.setProperty("BERLIOZ_TEST_A", "alpha");
    System.setProperty("BERLIOZ_TEST_B", "beta");
    try {
      Assertions.assertEquals("alpha-beta", GlobalSettings.resolveValue("${BERLIOZ_TEST_A}-${BERLIOZ_TEST_B}"));
      Assertions.assertEquals("alpha-fallback", GlobalSettings.resolveValue("${BERLIOZ_TEST_A}-${BERLIOZ_UNDEFINED_VAR_12345:fallback}"));
    } finally {
      System.clearProperty("BERLIOZ_TEST_A");
      System.clearProperty("BERLIOZ_TEST_B");
    }
  }

  @Test
  void testResolveValue_SystemPropertyOverridesEnv() {
    // PATH exists as env var; setting it as system property should take precedence
    System.setProperty("PATH", "sysprop-path");
    try {
      Assertions.assertEquals("sysprop-path", GlobalSettings.resolveValue("${PATH}"));
    } finally {
      System.clearProperty("PATH");
    }
  }

  @Test
  void testLoad_Variables() {
    System.setProperty("BERLIOZ_TEST_DB_URL", "jdbc:postgresql://prod/mydb");
    System.setProperty("BERLIOZ_TEST_DB_PASSWORD", "secret123");
    System.setProperty("BERLIOZ_TEST_ENDPOINT", "https://api.example.com");
    try {
      GlobalSettings.setMode("variables");
      GlobalSettings.load();
      // System property overrides default
      Assertions.assertEquals("jdbc:postgresql://prod/mydb", GlobalSettings.get("database.url"));
      // System property used directly (no default)
      Assertions.assertEquals("secret123", GlobalSettings.get("database.password"));
      // Default used when system property not set
      Assertions.assertEquals("30", GlobalSettings.get("database.timeout"));
      // Token embedded in larger value
      Assertions.assertEquals("test-dev-app", GlobalSettings.get("app.name"));
      // System property used directly
      Assertions.assertEquals("https://api.example.com", GlobalSettings.get("service.endpoint"));
    } finally {
      System.clearProperty("BERLIOZ_TEST_DB_URL");
      System.clearProperty("BERLIOZ_TEST_DB_PASSWORD");
      System.clearProperty("BERLIOZ_TEST_ENDPOINT");
    }
  }

  @Test
  void testLoad_VariablesWithDefaults() {
    // Don't set any system properties; defaults should be used
    GlobalSettings.setMode("variables");
    GlobalSettings.load();
    Assertions.assertEquals("jdbc:postgresql://localhost/default", GlobalSettings.get("database.url"));
    Assertions.assertEquals("30", GlobalSettings.get("database.timeout"));
    Assertions.assertEquals("test-dev-app", GlobalSettings.get("app.name"));
    // No default, unresolved; token kept as-is
    Assertions.assertEquals("${BERLIOZ_TEST_DB_PASSWORD}", GlobalSettings.get("database.password"));
    Assertions.assertEquals("${BERLIOZ_TEST_ENDPOINT}", GlobalSettings.get("service.endpoint"));
  }

  @Test
  void testLoad_PropertyFileVariablesWithDefaults() {
    GlobalSettings.setMode("propsvariables");
    GlobalSettings.load();
    Assertions.assertEquals("jdbc:postgresql://localhost/default", GlobalSettings.get("database.url"));
    Assertions.assertEquals("30", GlobalSettings.get("database.timeout"));
    Assertions.assertEquals("test-dev-app", GlobalSettings.get("app.name"));
    Assertions.assertEquals("${BERLIOZ_TEST_DB_PASSWORD}", GlobalSettings.get("database.password"));
    Assertions.assertEquals("${BERLIOZ_TEST_ENDPOINT}", GlobalSettings.get("service.endpoint"));
  }

  @Test
  void testReload_VariablesPickUpNewValues() {
    GlobalSettings.setMode("variables");

    // First load; use defaults
    GlobalSettings.load();
    Assertions.assertEquals("jdbc:postgresql://localhost/default", GlobalSettings.get("database.url"));

    // Set system property and reload
    System.setProperty("BERLIOZ_TEST_DB_URL", "jdbc:postgresql://staging/mydb");
    try {
      GlobalSettings.load();
      Assertions.assertEquals("jdbc:postgresql://staging/mydb", GlobalSettings.get("database.url"));
    } finally {
      System.clearProperty("BERLIOZ_TEST_DB_URL");
    }

    // Reload again; back to default
    GlobalSettings.load();
    Assertions.assertEquals("jdbc:postgresql://localhost/default", GlobalSettings.get("database.url"));
  }

  @Test
  void testLoad_DeprecatedValueLoggedOnReloadOnly(@TempDir File webinf) throws IOException {
    File config = new File(webinf, "config");
    Assertions.assertTrue(config.mkdirs());
    Files.writeString(new File(config, "config.properties").toPath(), "berlioz.xml.header.version=0.9\n");
    GlobalSettings.setup(InitEnvironment.create(webinf).mode("default"));
    // The startup console reports deprecated options on the first load
    Assertions.assertFalse(captureStderr(GlobalSettings::load).contains("berlioz.xml.header.version"));
    Assertions.assertTrue(captureStderr(GlobalSettings::load).contains("berlioz.xml.header.version"));
  }

  private static String captureStderr(Runnable action) {
    PrintStream original = System.err;
    ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    System.setErr(new PrintStream(buffer, true, StandardCharsets.UTF_8));
    try {
      action.run();
    } finally {
      System.setErr(original);
    }
    return buffer.toString(StandardCharsets.UTF_8);
  }

  @Test
  @SuppressWarnings("removal")
  void testErrorInline_formerNameIsFallback(@TempDir File webinf) throws IOException {
    assertErrorInline(webinf, "", true);
    assertErrorInline(webinf, "generator-catch=\"true\"", true);
    assertErrorInline(webinf, "generator-catch=\"false\"", false);
    assertErrorInline(webinf, "inline=\"false\"", false);
    assertErrorInline(webinf, "inline=\"false\" generator-catch=\"true\"", false);
    assertErrorInline(webinf, "inline=\"true\" generator-catch=\"false\"", true);
  }

  @SuppressWarnings("removal")
  private static void assertErrorInline(File webinf, String attributes, boolean expected) throws IOException {
    File config = new File(webinf, "config");
    Files.createDirectories(config.toPath());
    Files.writeString(config.toPath().resolve("config.xml"),
        "<global><berlioz><errors handle=\"true\" " + attributes + "/></berlioz></global>");
    GlobalSettings.setup(webinf);
    Assertions.assertTrue(GlobalSettings.load());
    for (BerliozOption option : new BerliozOption[]{BerliozOption.ERROR_INLINE, BerliozOption.ERROR_GENERATOR_CATCH}) {
      Assertions.assertEquals(expected, GlobalSettings.has(option), option + " with " + attributes);
      Assertions.assertEquals(Boolean.toString(expected), GlobalSettings.get(option), option + " with " + attributes);
    }
  }

  @Test
  void testSetMode() {
    Assertions.assertEquals("default", GlobalSettings.getMode());
    GlobalSettings.setMode("test");
    Assertions.assertEquals("test", GlobalSettings.getMode());
    GlobalSettings.setMode("default");
    Assertions.assertEquals("default", GlobalSettings.getMode());
  }

  @Test
  void testSetMode_Null() {
    Assertions.assertThrows(NullPointerException.class, () -> GlobalSettings.setMode(null));
  }

  @Test
  void testLoad_Override() {
    GlobalSettings.setMode("undefined"); // Loads without the override
    GlobalSettings.load();
    Assertions.assertEquals("true", GlobalSettings.get("berlioz.xslt.cache"));
    Assertions.assertEquals("default", GlobalSettings.get("app.location"));
    Assertions.assertEquals("true", GlobalSettings.get("app.cache"));
    Assertions.assertNull(GlobalSettings.get("app.name"));

    GlobalSettings.setMode("override1"); // Loads with the override (xml)
    GlobalSettings.load();
    Assertions.assertEquals("false", GlobalSettings.get("berlioz.xslt.cache"));
    Assertions.assertEquals("app1", GlobalSettings.get("app.name"));
    Assertions.assertEquals("default", GlobalSettings.get("app.location"));
    Assertions.assertEquals("false", GlobalSettings.get("app.cache"));

    GlobalSettings.setMode("override2"); // Loads with the override (properties)
    GlobalSettings.load();
    Assertions.assertEquals("false", GlobalSettings.get("berlioz.xslt.cache"));
    Assertions.assertEquals("app2", GlobalSettings.get("app.name"));
    Assertions.assertEquals("default", GlobalSettings.get("app.location"));
    Assertions.assertEquals("false", GlobalSettings.get("app.cache"));

  }

  @Test
  void testLoad_Errors() {
    GlobalSettings.setMode("empty");
    Assertions.assertFalse(GlobalSettings.load());
    Assertions.assertEquals(0, GlobalSettings.countProperties());

    GlobalSettings.setMode("invalid");
    Assertions.assertFalse(GlobalSettings.load());
    Assertions.assertEquals(0, GlobalSettings.countProperties());
  }

  @Test
  void testReload_ErrorsKeepLastValidConfiguration() {
    Assertions.assertTrue(GlobalSettings.load());
    int count = GlobalSettings.countProperties();
    Assertions.assertNotEquals(0, count);

    GlobalSettings.setMode("empty");
    Assertions.assertFalse(GlobalSettings.load());
    Assertions.assertEquals(count, GlobalSettings.countProperties());

    GlobalSettings.setMode("invalid");
    Assertions.assertFalse(GlobalSettings.load());
    Assertions.assertEquals(count, GlobalSettings.countProperties());
  }

  @Test
  void testLoadDiagnostics() {
    Assertions.assertEquals(ConfigLoadDiagnostics.PENDING, GlobalSettings.getLoadDiagnostics().status());

    Assertions.assertTrue(GlobalSettings.load());
    ConfigLoadDiagnostics ready = GlobalSettings.getLoadDiagnostics();
    Assertions.assertEquals(ConfigLoadDiagnostics.READY, ready.status());
    Assertions.assertNotNull(ready.loaded());
    Assertions.assertNull(ready.failed());
    Assertions.assertNull(ready.failure());

    GlobalSettings.setMode("invalid");
    Assertions.assertFalse(GlobalSettings.load());
    ConfigLoadDiagnostics failed = GlobalSettings.getLoadDiagnostics();
    Assertions.assertEquals(ConfigLoadDiagnostics.RELOAD_FAILED, failed.status());
    Assertions.assertEquals(ready.loaded(), failed.loaded());
    Assertions.assertNotNull(failed.failed());
    ConfigLoadDiagnostics.Failure failure = failed.failure();
    Assertions.assertNotNull(failure);
    Assertions.assertEquals("config-invalid.xml", failure.source());
    Assertions.assertEquals("Unable to load the configuration file", failure.message());

    GlobalSettings.setMode("default");
    Assertions.assertTrue(GlobalSettings.load());
    Assertions.assertEquals(ConfigLoadDiagnostics.READY, GlobalSettings.getLoadDiagnostics().status());
    Assertions.assertNull(GlobalSettings.getLoadDiagnostics().failure());
  }

  @Test
  void testLoadDiagnostics_FolderPlaceholders(@TempDir File appdata) {
    File webinf = new File("src/test/resources/org/pageseeder/berlioz");
    GlobalSettings.setup(InitEnvironment.create(webinf).appData(appdata).mode("default"));
    Assertions.assertEquals("Cannot read [webinf]/config/config.xml or [appdata]/config/config.xml",
        GlobalSettings.safeDetail("Cannot read " + webinf.getAbsolutePath() + "/config/config.xml or "
            + appdata.getAbsolutePath() + "/config/config.xml"));
  }

  @Test
  void testLoadDiagnostics_StartupFailure() {
    GlobalSettings.setMode("invalid");
    Assertions.assertFalse(GlobalSettings.load());
    ConfigLoadDiagnostics failed = GlobalSettings.getLoadDiagnostics();
    Assertions.assertEquals(ConfigLoadDiagnostics.STARTUP_FAILED, failed.status());
    Assertions.assertNull(failed.loaded());
    Assertions.assertNotNull(failed.failure());

    // Setting up again resets the diagnostics
    GlobalSettings.setup(InitEnvironment.create(new File("src/test/resources/org/pageseeder/berlioz")));
    Assertions.assertEquals(ConfigLoadDiagnostics.PENDING, GlobalSettings.getLoadDiagnostics().status());
  }

  @Test
  void testLoad_Listeners() {
    final class NotifiableConfigListener implements ConfigListener {
      public int notifications = 0;
      @Override public void load() {
        this.notifications++;
      }
    }

    // Listener that behaves properly
    final NotifiableConfigListener good = new NotifiableConfigListener();

    // Listener that throws an exception
    final ConfigListener bad = new ConfigListener() {
      final RuntimeException ignore = new RuntimeException("You can ignore this exception.");
      @Override public void load() {
        this.ignore.setStackTrace(new StackTraceElement[]{});
        throw this.ignore;
      }
    };

    // Register good listener and check that it received notification
    GlobalSettings.registerListener(good);
    Assertions.assertTrue(GlobalSettings.load());
    Assertions.assertEquals(1, good.notifications);

    // Register bad listener and check that the good listener received notification and no exception is thrown
    GlobalSettings.registerListener(bad);
    Assertions.assertTrue(GlobalSettings.load());
    Assertions.assertEquals(2, good.notifications);

    // Check that listener is not notified if load fails
    GlobalSettings.setMode("empty");
    Assertions.assertFalse(GlobalSettings.load());
    Assertions.assertEquals(2,  good.notifications);
    GlobalSettings.removeAllListeners();
  }
}
