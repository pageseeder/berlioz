package org.pageseeder.berlioz.util;

import org.jspecify.annotations.Nullable;

/**
 * Utility class making untrusted text safe to write to a log, a diagnostic or an HTTP header.
 *
 * <p>Two policies apply, depending on where the text goes:
 * <ul>
 *   <li>a <b>log line</b> keeps every character, but escapes control and line separator
 *   characters as Java Unicode escapes ({@code \u000a}), so that a value from the client cannot
 *   forge log lines, and is truncated with {@code ...};</li>
 *   <li>a <b>diagnostic</b>, such as the detail of a load failure returned by a generator,
 *   replaces each run of control characters with a space, redacts credentials
 *   ({@link Redaction#redactValue(String)}) and is truncated with {@code …}.</li>
 * </ul>
 *
 * <p>{@link Redaction} decides what is a secret; this class decides how text is written.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.7
 * @since 0.14.7
 */
public final class SafeStrings {

  /**
   * Longest path written to the log by {@link #pathForLog(String)}.
   */
  public static final int PATH_LOG_LIMIT = 256;

  /**
   * Longest URL written to the log by {@link #urlForLog(String)}.
   */
  public static final int URL_LOG_LIMIT = 512;

  /**
   * Longest diagnostic message, the default of {@link #forDiagnostic(String)}.
   */
  public static final int DIAGNOSTIC_LIMIT = 512;

  private SafeStrings() {}

  /**
   * Escapes the control and line separator characters of a value as Java Unicode escapes, so that
   * it cannot forge log lines, and truncates it to {@code max} characters, followed by
   * {@code ...} when it is longer.
   *
   * @param value the value to write to the log
   * @param max   the maximum number of characters of the value kept
   * @return the value safe to log, or an empty string if the value is {@code null}
   */
  public static String forLog(@Nullable String value, int max) {
    if (value == null) return "";
    int length = cutIndex(value, max);
    StringBuilder out = new StringBuilder(length + 8);
    for (int i = 0; i < length; i++) {
      char c = value.charAt(i);
      if (isLineBreaking(c)) {
        out.append(String.format("\\u%04x", (int) c));
      } else {
        out.append(c);
      }
    }
    if (value.length() > max) out.append("...");
    return out.toString();
  }

  /**
   * Returns a path from the client, such as a request URI, safe to write to a log.
   *
   * <p>The path parameters of each segment are redacted, as they may carry a session identifier
   * ({@code /a;jsessionid=1234/b} is logged as {@code /a;[REDACTED]/b}), then the path is escaped
   * as by {@link #forLog(String, int)} and truncated to {@link #PATH_LOG_LIMIT} characters.
   *
   * @param path the path to write to the log
   * @return the path safe to log, or an empty string if the path is {@code null}
   */
  public static String pathForLog(@Nullable String path) {
    if (path == null) return "";
    return forLog(redactPathParameters(path), PATH_LOG_LIMIT);
  }

  /**
   * Returns a URL safe to write to a log. It may be built from request parameters, such as a
   * {@code next} parameter, so the value of every query parameter and any user information
   * are redacted ({@link Redaction#redactUriPattern(String)}), then the URL is escaped as by
   * {@link #forLog(String, int)} and truncated to {@link #URL_LOG_LIMIT} characters.
   *
   * @param url the URL to write to the log
   * @return the URL safe to log, or an empty string if the URL is {@code null}
   */
  public static String urlForLog(@Nullable String url) {
    if (url == null) return "";
    return forLog(Redaction.redactUriPattern(url), URL_LOG_LIMIT);
  }

  /**
   * Returns the text safe to include in a diagnostic: each run of control characters is replaced
   * by a space, the text is trimmed, its credentials are redacted ({@link Redaction#redactValue(String)}),
   * and it is truncated to {@code max} characters, followed by {@code …} when it is longer.
   *
   * @param text the text, such as the message of an exception
   * @param max  the maximum number of characters kept
   * @return the text safe to include in a diagnostic
   */
  public static String forDiagnostic(String text, int max) {
    String safe = Redaction.redactValue(text.replaceAll("\\p{Cntrl}+", " ").trim());
    return safe.length() > max ? safe.substring(0, cutIndex(safe, max)) + "…" : safe;
  }

  /**
   * Returns the text safe to include in a diagnostic, truncated to {@link #DIAGNOSTIC_LIMIT}
   * characters ({@link #forDiagnostic(String, int)}).
   *
   * @param text the text, such as the message of an exception
   * @return the text safe to include in a diagnostic
   */
  public static String forDiagnostic(String text) {
    return forDiagnostic(text, DIAGNOSTIC_LIMIT);
  }

  /**
   * Returns the value safe to use as an HTTP header value: each carriage return and line feed is
   * replaced by a space, so that the value cannot split the response.
   *
   * @param value the header value
   * @return the value without line breaks
   */
  public static String forHeader(String value) {
    if (value.indexOf('\r') < 0 && value.indexOf('\n') < 0) return value;
    return value.replace('\r', ' ').replace('\n', ' ');
  }

  /**
   * Returns where to truncate a value to keep at most {@code max} characters: before the
   * character at {@code max - 1} if it is the first half of a surrogate pair, so that the pair
   * is not split.
   */
  private static int cutIndex(String value, int max) {
    if (value.length() <= max) return value.length();
    return max > 0 && Character.isHighSurrogate(value.charAt(max - 1)) ? max - 1 : max;
  }

  /** @return the path with the parameters of each segment, from {@code ';'} to the next {@code '/'}, redacted */
  private static String redactPathParameters(String path) {
    int semicolon = path.indexOf(';');
    if (semicolon < 0) return path;
    StringBuilder out = new StringBuilder(path.length());
    int from = 0;
    while (semicolon >= 0) {
      out.append(path, from, semicolon + 1).append(Redaction.REDACTED);
      int slash = path.indexOf('/', semicolon);
      if (slash < 0) return out.toString();
      from = slash;
      semicolon = path.indexOf(';', from);
    }
    return out.append(path, from, path.length()).toString();
  }

  /** @return {@code true} for a control character or a Unicode line or paragraph separator */
  private static boolean isLineBreaking(char c) {
    return Character.isISOControl(c) || c == '\u2028' || c == '\u2029';
  }

}
