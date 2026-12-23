package org.pageseeder.berlioz;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OptionDeprecationsTest {

  @Test
  void testCheckAll_deprecatedValue_warnsOnce() {
    String output = captureStderr(() ->
        OptionDeprecations.checkAll(Map.of("berlioz.xml.header.version", "0.9")));
    assertEquals(1, countOccurrences(output, "berlioz.xml.header.version=0.9"));
  }

  @Test
  void testCheckAll_controlNetworkLoopback_noWarning() {
    // A deliberate development setting, not a deprecated one: the startup console reports it
    String output = captureStderr(() ->
        OptionDeprecations.checkAll(Map.of(BerliozOption.CONTROL_NETWORK.property(), "loopback")));
    assertFalse(output.contains(BerliozOption.CONTROL_NETWORK.property()));
  }

  @Test
  void testCheckAll_inline() {
    assertEquals("", inlineWarnings(Map.of("berlioz.errors.inline", "false")));
    assertEquals("", inlineWarnings(Map.of("berlioz.errors.inline", "true")));
    assertTrue(inlineWarnings(Map.of()).contains(
        "berlioz.errors.inline is not set. The default changes from true to false in 0.15.0."));
    assertTrue(inlineWarnings(Map.of("berlioz.errors.generator-catch", "true")).contains("Use berlioz.errors.inline=true instead"));
    assertTrue(inlineWarnings(Map.of("berlioz.errors.generator-catch", "false")).contains("Use berlioz.errors.inline=false instead"));
    assertTrue(inlineWarnings(Map.of("berlioz.errors.generator-catch", "true", "berlioz.errors.inline", "false"))
        .contains("berlioz.errors.generator-catch is ignored"));
  }

  private static String inlineWarnings(Map<String, String> properties) {
    return captureStderr(() -> OptionDeprecations.checkAll(properties));
  }

  private static int countOccurrences(String haystack, String needle) {
    Matcher matcher = Pattern.compile(Pattern.quote(needle)).matcher(haystack);
    int count = 0;
    while (matcher.find()) count++;
    return count;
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
}
