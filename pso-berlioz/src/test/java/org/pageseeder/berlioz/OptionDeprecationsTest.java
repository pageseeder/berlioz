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
