package org.pageseeder.berlioz.servlet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ConsoleStyleTest {

  private static final String PREFIX = "[BERLIOZ_INIT]";
  private static final String GRAY_PREFIX = "\u001B[90m[BERLIOZ_INIT]\u001B[0m ";

  private final ConsoleStyle on = new ConsoleStyle(true);
  private final ConsoleStyle off = new ConsoleStyle(false);

  @Test
  void isEnabled_onlyWhenAlwaysAndNoColorUnset() {
    assertTrue(ConsoleStyle.isEnabled("always", null));
    assertTrue(ConsoleStyle.isEnabled("always", ""));
    assertFalse(ConsoleStyle.isEnabled("always", "1"));
    assertFalse(ConsoleStyle.isEnabled("never", null));
    assertFalse(ConsoleStyle.isEnabled("auto", null));
    assertFalse(ConsoleStyle.isEnabled("ALWAYS", null));
    assertFalse(ConsoleStyle.isEnabled(null, null));
  }

  @Test
  void line_off_isPlain() {
    assertEquals("[BERLIOZ_INIT] (!) Unable to list config files!", this.off.line(PREFIX, "(!) Unable to list config files!"));
    assertEquals("[BERLIOZ_INIT] Mode: OK ---", this.off.line(PREFIX, "Mode: OK ---"));
    assertEquals("[BERLIOZ_INIT] ====", this.off.line(PREFIX, "===="));
  }

  @Test
  void line_rule_isDim() {
    assertEquals("\u001B[90m[BERLIOZ_INIT] =====\u001B[0m", this.on.line(PREFIX, "====="));
  }

  @Test
  void line_warning_isYellow() {
    assertEquals(GRAY_PREFIX + "\u001B[93m(!) Unable to list config files!\u001B[0m", this.on.line(PREFIX, "(!) Unable to list config files!"));
    assertEquals(GRAY_PREFIX + "\u001B[93mLifecycle: (!) Unable to access lifecycle listener:\u001B[0m",
        this.on.line(PREFIX, "Lifecycle: (!) Unable to access lifecycle listener:"));
  }

  @Test
  void line_ok_isGreen() {
    for (String message : new String[]{"Mode: OK -------", "Lifecycle: OK (No listener)", "Done!", "Bye now!"}) {
      assertEquals(GRAY_PREFIX + "\u001B[92m" + message + "\u001B[0m", this.on.line(PREFIX, message), message);
    }
  }

  @Test
  void line_fail_isRed() {
    assertEquals(GRAY_PREFIX + "\u001B[31mConfig: FAIL -----\u001B[0m", this.on.line(PREFIX, "Config: FAIL -----"));
  }

  @Test
  void line_other_onlyPrefixIsDim() {
    assertEquals(GRAY_PREFIX + "Config: loaded OK (12 properties found)", this.on.line(PREFIX, "Config: loaded OK (12 properties found)"));
    assertEquals(GRAY_PREFIX + "Logging: DONE -----", this.on.line(PREFIX, "Logging: DONE -----"));
  }

  @Test
  void consolePattern_followsStyle() {
    assertEquals(LogbackSetup.CONSOLE_PATTERN, LogbackSetup.consolePattern(this.off));
    assertEquals(LogbackSetup.CONSOLE_PATTERN_COLOR, LogbackSetup.consolePattern(this.on));
  }

  @Test
  void canEncodeSymbols_followsStdoutCharset() {
    java.nio.charset.Charset ascii = java.nio.charset.StandardCharsets.US_ASCII;
    java.nio.charset.Charset utf8 = java.nio.charset.StandardCharsets.UTF_8;
    assertTrue(ConsoleStyle.canEncodeSymbols("UTF-8", null, ascii));
    assertTrue(ConsoleStyle.canEncodeSymbols(null, "UTF-8", ascii));
    assertTrue(ConsoleStyle.canEncodeSymbols(null, null, utf8));
    assertFalse(ConsoleStyle.canEncodeSymbols("US-ASCII", "UTF-8", utf8));
    assertFalse(ConsoleStyle.canEncodeSymbols("ISO-8859-1", null, utf8));
    assertFalse(ConsoleStyle.canEncodeSymbols(null, null, ascii));
    assertFalse(ConsoleStyle.canEncodeSymbols("no such charset", null, utf8));
    assertFalse(ConsoleStyle.canEncodeSymbols("x-unknown-charset", null, utf8));
  }

  @Test
  void symbols_onlyWithColors() {
    assertFalse(new ConsoleStyle(false, true).symbols());
    assertTrue(new ConsoleStyle(true, true).symbols());
    assertFalse(new ConsoleStyle(true).symbols());
  }

  @Test
  void marker_wordsWithoutSymbols() {
    assertEquals("OK   Mode", this.off.status(StartupReport.Kind.OK, "Mode"));
    assertEquals("WARN Mode", this.off.status(StartupReport.Kind.WARN, "Mode"));
    assertEquals("FAIL Mode", this.off.status(StartupReport.Kind.FAIL, "Mode"));
    assertEquals("INFO Mode", this.off.status(StartupReport.Kind.INFO, "Mode"));
    assertEquals("\u001B[92mOK   Mode\u001B[0m", this.on.status(StartupReport.Kind.OK, "Mode"));
    ConsoleStyle symbols = new ConsoleStyle(true, true);
    assertEquals("\u001B[93m! Mode\u001B[0m", symbols.status(StartupReport.Kind.WARN, "Mode"));
    assertEquals("\u001B[38;5;75m\u00BB Mode\u001B[0m", symbols.status(StartupReport.Kind.INFO, "Mode"));
    assertEquals(", ", this.on.separator());
    assertEquals(" \u00B7 ", symbols.separator());
  }

  @Test
  void banner_isBoldPink() {
    assertEquals("Starting Berlioz 1.0", this.off.banner("Starting Berlioz 1.0"));
    assertEquals("\u001B[1;38;5;205mStarting Berlioz 1.0\u001B[0m", this.on.banner("Starting Berlioz 1.0"));
  }

  @Test
  void values_areLavender_orPlainWithoutColors() {
    String message = StartupReport.code("berlioz.mode") + " = " + StartupReport.code("dev") + " (config)";
    assertEquals("berlioz.mode = dev (config)", this.off.values(message));
    assertEquals("berlioz.mode = dev (config)", ConsoleStyle.plain(message));
    assertEquals("\u001B[38;5;147mberlioz.mode\u001B[0m = \u001B[38;5;147mdev\u001B[0m (config)", this.on.values(message));
    assertEquals("no value", this.on.values("no value"));
  }

  @Test
  void values_unbalancedMarkers_neverLeaveColorOn() {
    assertEquals("\u001B[38;5;147mopen\u001B[0m", this.on.values("\u0001open"));
    assertEquals("\u001B[38;5;147mtwice\u001B[0m", this.on.values("\u0001\u0001twice"));
    assertEquals("closed", this.on.values("closed\u0002"));
  }

}
