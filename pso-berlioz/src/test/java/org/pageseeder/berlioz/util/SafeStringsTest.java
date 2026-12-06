package org.pageseeder.berlioz.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import org.junit.jupiter.api.Test;

class SafeStringsTest {

  // forLog
  // ---------------------------------------------------------------------------

  @Test
  void forLog_escapesControlAndLineSeparatorCharacters() {
    assertEquals("a\\u000d\\u000aERROR forged\\u2028line\\u2029\\u0085\\u0000b",
        SafeStrings.forLog("a\r\nERROR forged line \u0085\u0000b", 100));
  }

  @Test
  void forLog_keepsOrdinaryText() {
    assertEquals("GET /é/a b.html", SafeStrings.forLog("GET /é/a b.html", 100));
    assertEquals("/path?q=1", SafeStrings.forLog("/path?q=1", 100));
  }

  @Test
  void forLog_truncatesBeforeEscaping() {
    assertEquals("abc...", SafeStrings.forLog("abcdef", 3));
    assertEquals("abc", SafeStrings.forLog("abc", 3));
    assertEquals("ab\\u000a...", SafeStrings.forLog("ab\ncd", 3));
  }

  @Test
  void forLog_null() {
    assertEquals("", SafeStrings.forLog(null, 10));
    assertEquals("", SafeStrings.pathForLog(null));
    assertEquals("", SafeStrings.urlForLog(null));
  }

  @Test
  void pathForLog_limitsLength() {
    String path = SafeStrings.pathForLog("/" + "p".repeat(300));
    assertEquals(SafeStrings.PATH_LOG_LIMIT + "...".length(), path.length());
  }

  @Test
  void pathForLog_redactsPathParameters() {
    String r = Redaction.REDACTED;
    assertEquals("/missing.html;" + r, SafeStrings.pathForLog("/missing.html;jsessionid=ABC123"));
    assertEquals("/a;" + r + "/b;" + r + "/c", SafeStrings.pathForLog("/a;jsessionid=1;x=2/b;v=3/c"));
    assertEquals("/a;" + r + "/b", SafeStrings.pathForLog("/a;/b"));
    assertEquals("/a;" + r + "/", SafeStrings.pathForLog("/a;jsessionid=1/"));
  }

  @Test
  void pathForLog_keepsPathWithoutParameters() {
    assertEquals("/a/b.html", SafeStrings.pathForLog("/a/b.html"));
    assertEquals("/a%3Bb.html", SafeStrings.pathForLog("/a%3Bb.html"));
  }

  @Test
  void pathForLog_redactsBeforeEscapingAndTruncating() {
    assertEquals("/a;" + Redaction.REDACTED + "/b\\u000a", SafeStrings.pathForLog("/a;s=\n/b\n"));
    String path = SafeStrings.pathForLog("/" + "p".repeat(300) + ";jsessionid=ABC123");
    assertEquals("/" + "p".repeat(255) + "...", path);
  }

  // urlForLog
  // ---------------------------------------------------------------------------

  @Test
  void urlForLog_redactsQueryValuesAndUserInfo() {
    assertEquals("/login?next=" + Redaction.REDACTED, SafeStrings.urlForLog("/login?next=%2Fhome"));
    assertEquals("https://user:" + Redaction.REDACTED + "@example.org/",
        SafeStrings.urlForLog("https://user:secret@example.org/"));
  }

  @Test
  void urlForLog_escapesAndLimitsLength() {
    assertEquals("/a\\u000ab", SafeStrings.urlForLog("/a\nb"));
    String url = SafeStrings.urlForLog("/" + "p".repeat(600));
    assertEquals(SafeStrings.URL_LOG_LIMIT + "...".length(), url.length());
  }

  @Test
  void forLog_doesNotSplitSurrogatePairs() {
    String emoji = "😀"; // 😀, two UTF-16 code units
    assertEquals("ab...", SafeStrings.forLog("ab" + emoji, 3), "the pair is dropped rather than split");
    assertEquals("ab" + emoji + "...", SafeStrings.forLog("ab" + emoji + "c", 4));
    assertEquals("ab" + emoji, SafeStrings.forLog("ab" + emoji, 4));
  }

  @Test
  void pathForLog_doesNotSplitSurrogatePairs() {
    String path = SafeStrings.pathForLog("/" + "p".repeat(SafeStrings.PATH_LOG_LIMIT - 2) + "😀/x");
    assertEquals("/" + "p".repeat(SafeStrings.PATH_LOG_LIMIT - 2) + "...", path);
  }

  // forDiagnostic
  // ---------------------------------------------------------------------------

  @Test
  void forDiagnostic_doesNotSplitSurrogatePairs() {
    assertEquals("ab…", SafeStrings.forDiagnostic("ab😀", 3));
    assertEquals("ab😀…", SafeStrings.forDiagnostic("ab😀c", 4));
  }

  @Test
  void forDiagnostic_replacesControlRunsAndTrims() {
    assertEquals("Line 1 Line 2", SafeStrings.forDiagnostic("\n Line 1\r\n\tLine 2 \n"));
  }

  @Test
  void forDiagnostic_redactsCredentials() {
    assertEquals("Cannot open jdbc://admin:" + Redaction.REDACTED + "@db/x?token=" + Redaction.REDACTED,
        SafeStrings.forDiagnostic("Cannot open jdbc://admin:pw@db/x?token=abc"));
  }

  @Test
  void forDiagnostic_truncates() {
    assertEquals("abc…", SafeStrings.forDiagnostic("abcdef", 3));
    String text = SafeStrings.forDiagnostic("x".repeat(1000));
    assertEquals(SafeStrings.DIAGNOSTIC_LIMIT + 1, text.length());
  }

  // forHeader
  // ---------------------------------------------------------------------------

  @Test
  void forHeader_replacesLineBreaks() {
    assertEquals("max-age=0  Set-Cookie: x", SafeStrings.forHeader("max-age=0\r\nSet-Cookie: x"));
  }

  @Test
  void forHeader_returnsSafeValueUnchanged() {
    String value = "no-cache";
    assertSame(value, SafeStrings.forHeader(value));
  }

}
