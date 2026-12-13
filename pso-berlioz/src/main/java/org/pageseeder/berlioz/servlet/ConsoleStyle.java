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

import java.nio.charset.Charset;
import java.nio.charset.IllegalCharsetNameException;
import java.nio.charset.UnsupportedCharsetException;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;

/**
 * Styles the lines of the startup and shutdown banner with ANSI colors when the
 * <code>berlioz.color</code> system property is <code>always</code>.
 *
 * <p>Berlioz cannot tell whether its console shows colors, so the process that starts the
 * JVM decides, such as the berlioz-dev Gradle plugin. A missing or unknown value means
 * <code>never</code>, and a non-empty <code>NO_COLOR</code> environment variable turns
 * colors off.
 *
 * <p>Green is the bright variant, easier to read on dark backgrounds than the standard one.
 * The banner (<code>Starting Berlioz</code>, <code>Stopping Berlioz</code>) and the last line
 * (<code>Started</code>, <code>Stopped</code>) are bold pink, the number of errors and warnings
 * on the last line are red and yellow, and
 * values marked with {@link StartupReport#code(Object)} are lavender; both use the 256-color
 * palette, so that they do not depend on how the terminal theme maps magenta. <code>INFO</code>
 * statuses are sky blue from the same palette, as the bright cyan of some themes is hard to
 * tell from green. These shades are meant for dark backgrounds and have less contrast on light ones.
 *
 * <p>When colors are on and standard output can encode them, status markers are the symbols
 * <code>✓</code>, <code>!</code>, <code>✗</code> and <code>»</code> instead of <code>OK</code>,
 * <code>WARN</code>, <code>FAIL</code> and <code>INFO</code>.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.8
 * @since 0.14.8
 */
final class ConsoleStyle {

  /**
   * The name of the system property that turns colors on.
   */
  static final String COLOR_PROPERTY = "berlioz.color";

  /**
   * Starts a value in a message; control characters cannot come from sanitized input.
   */
  static final char VALUE_START = '\u0001';

  /**
   * Ends a value in a message.
   */
  static final char VALUE_END = '\u0002';

  private static final String RESET = "\u001B[0m";
  private static final String GRAY = "\u001B[90m";
  private static final String RED = "\u001B[31m";
  private static final String GREEN = "\u001B[92m";
  private static final String YELLOW = "\u001B[93m";
  private static final String BLUE = "\u001B[38;5;75m";
  private static final String PINK = "\u001B[1;38;5;205m";
  private static final String LAVENDER = "\u001B[38;5;147m";

  private static final String SYMBOLS = "\u2713\u2717\u00BB\u00B7";

  private static final Pattern RULE = Pattern.compile("=+");
  private static final Pattern OK = Pattern.compile("[A-Za-z]+: OK -+|Lifecycle: OK .*|Done!|Bye now!");
  private static final Pattern FAIL = Pattern.compile("[A-Za-z]+: FAIL -+");
  private static final Pattern WARNING = Pattern.compile("([A-Za-z]+: )?\\(!\\).*");

  /**
   * The style for this JVM, from the system property and environment, read once.
   */
  static final ConsoleStyle DEFAULT = defaultStyle();

  private final boolean enabled;

  private final boolean useSymbols;

  ConsoleStyle(boolean enabled) {
    this(enabled, false);
  }

  /**
   * @param enabled Whether colors are on
   * @param symbols Whether status markers are symbols, only when colors are on
   */
  ConsoleStyle(boolean enabled, boolean symbols) {
    this.enabled = enabled;
    this.useSymbols = enabled && symbols;
  }

  private static ConsoleStyle defaultStyle() {
    boolean enabled = isEnabled(System.getProperty(COLOR_PROPERTY), System.getenv("NO_COLOR"));
    return new ConsoleStyle(enabled, enabled && canEncodeSymbols(System.getProperty("stdout.encoding"),
        System.getProperty("sun.stdout.encoding"), Charset.defaultCharset()));
  }

  /**
   * @return <code>true</code> when lines are styled.
   */
  boolean enabled() {
    return this.enabled;
  }

  /**
   * @return <code>true</code> when status markers are symbols.
   */
  boolean symbols() {
    return this.useSymbols;
  }

  /**
   * Returns whether standard output can encode the symbols.
   *
   * @param stdout    The value of the <code>stdout.encoding</code> system property (Java 19+)
   * @param sunStdout The value of the <code>sun.stdout.encoding</code> system property
   * @param fallback  The charset to use when neither property is set
   *
   * @return <code>true</code> only if the charset is known and can encode the symbols
   */
  static boolean canEncodeSymbols(@Nullable String stdout, @Nullable String sunStdout, Charset fallback) {
    String name = stdout != null ? stdout : sunStdout;
    try {
      Charset charset = name != null ? Charset.forName(name) : fallback;
      return charset.canEncode() && charset.newEncoder().canEncode(SYMBOLS);
    } catch (IllegalCharsetNameException | UnsupportedCharsetException ex) {
      return false;
    }
  }

  /**
   * Returns whether colors are on.
   *
   * @param color   The value of the <code>berlioz.color</code> system property
   * @param noColor The value of the <code>NO_COLOR</code> environment variable
   *
   * @return <code>true</code> only when the property is <code>always</code> and <code>NO_COLOR</code> is unset or empty
   */
  static boolean isEnabled(@Nullable String color, @Nullable String noColor) {
    return "always".equals(color) && (noColor == null || noColor.isEmpty());
  }

  /**
   * Returns a banner line of the legacy console, styled by its content when colors are on.
   *
   * <p>Only used by <code>berlioz.console=legacy</code>, removed in 1.0.
   *
   * @param prefix  The prefix of the line, such as <code>[BERLIOZ_INIT]</code>
   * @param message The message
   *
   * @return The prefix and message separated by a space, with ANSI escape codes if enabled
   */
  String line(String prefix, String message) {
    if (!this.enabled) return prefix + ' ' + message;
    if (RULE.matcher(message).matches()) return GRAY + prefix + ' ' + message + RESET;
    String color = colorOf(message);
    if (color == null) return GRAY + prefix + RESET + ' ' + message;
    return GRAY + prefix + RESET + ' ' + color + message + RESET;
  }

  /**
   * Returns the prefix of a line, gray when colors are on.
   *
   * @param prefix The prefix, such as <code>[BERLIOZ_INIT]</code>
   * @return the prefix, with ANSI escape codes if enabled
   */
  String prefix(String prefix) {
    return this.enabled ? GRAY + prefix + RESET : prefix;
  }

  /**
   * Returns the title of the banner, bold pink when colors are on.
   *
   * @param title The title, such as <code>Starting Berlioz 0.14.8</code>
   * @return the title, with ANSI escape codes if enabled
   */
  String banner(String title) {
    return color(PINK, title);
  }

  /**
   * Returns the message with its marked values in lavender when colors are on, or without
   * the markers otherwise.
   *
   * <p>A value left open is closed at the end of the message, so that the color never
   * runs into the next line.
   *
   * @param message The message, with values marked by {@link StartupReport#code(Object)}
   * @return the message, with ANSI escape codes if enabled
   */
  String values(String message) {
    if (!this.enabled) return plain(message);
    StringBuilder out = new StringBuilder(message.length() + 16);
    boolean open = false;
    for (int i = 0; i < message.length(); i++) {
      char c = message.charAt(i);
      if (c == VALUE_START || c == VALUE_END) {
        if (open != (c == VALUE_START)) out.append(open ? RESET : LAVENDER);
        open = c == VALUE_START;
      } else {
        out.append(c);
      }
    }
    if (open) out.append(RESET);
    return out.toString();
  }

  /**
   * Returns the message without the markers of its values.
   *
   * @param message The message, with values marked by {@link StartupReport#code(Object)}
   * @return the message without markers
   */
  static String plain(String message) {
    if (message.indexOf(VALUE_START) < 0 && message.indexOf(VALUE_END) < 0) return message;
    StringBuilder out = new StringBuilder(message.length());
    for (int i = 0; i < message.length(); i++) {
      char c = message.charAt(i);
      if (c != VALUE_START && c != VALUE_END) out.append(c);
    }
    return out.toString();
  }

  /**
   * Returns the status of a line: the marker and the section label, in green, yellow, red or
   * blue when colors are on.
   *
   * <p>The markers are <code>OK  </code>, <code>WARN</code>, <code>FAIL</code> and
   * <code>INFO</code>, or <code>✓</code>, <code>!</code>, <code>✗</code> and <code>»</code>
   * with symbols.
   *
   * @param kind  The kind of status line: OK, WARN, FAIL or INFO
   * @param label The section label
   * @return the marker and label separated by a space, with ANSI escape codes if enabled
   */
  String status(StartupReport.Kind kind, String label) {
    switch (kind) {
      case OK: return color(GREEN, (this.useSymbols ? "\u2713" : "OK  ") + ' ' + label);
      case WARN: return color(YELLOW, (this.useSymbols ? "!" : "WARN") + ' ' + label);
      case FAIL: return color(RED, (this.useSymbols ? "\u2717" : "FAIL") + ' ' + label);
      case INFO: return color(BLUE, (this.useSymbols ? "\u00BB" : "INFO") + ' ' + label);
      default: throw new IllegalArgumentException("Not a status: " + kind);
    }
  }

  /**
   * @return the number of characters taken by a status marker
   */
  int markerWidth() {
    return this.useSymbols ? 1 : 4;
  }

  /**
   * Returns the last line of the report: the text in bold pink, like the title, followed by
   * the number of errors in red and of warnings in yellow when colors are on.
   *
   * <p>When the phase was stopped by an exception, the whole line is red.
   *
   * @param text     The text, such as <code>Started in 12 ms</code>
   * @param errors   The number of errors
   * @param warnings The number of warnings
   * @param aborted  Whether the phase was stopped by an exception
   * @return the text, such as <code>Started in 12 ms with 1 error and 2 warnings</code>, with ANSI escape codes if enabled
   */
  String outcome(String text, int errors, int warnings, boolean aborted) {
    if (aborted) return color(RED, text + problems(errors, warnings, false));
    return color(PINK, text) + problems(errors, warnings, this.enabled);
  }

  private String problems(int errors, int warnings, boolean colored) {
    if (errors == 0 && warnings == 0) return "";
    StringBuilder count = new StringBuilder(" with ");
    String error = StartupReport.plural(errors, "error");
    String warning = StartupReport.plural(warnings, "warning");
    if (errors > 0) count.append(colored ? RED + error + RESET : error);
    if (errors > 0 && warnings > 0) count.append(" and ");
    if (warnings > 0) count.append(colored ? YELLOW + warning + RESET : warning);
    return count.toString();
  }

  /**
   * @return the separator of the facts on the first line: a middle dot with symbols, a comma otherwise
   */
  String separator() {
    return this.useSymbols ? " \u00B7 " : ", ";
  }

  private String color(String color, String text) {
    return this.enabled ? color + text + RESET : text;
  }

  private static @Nullable String colorOf(String message) {
    if (FAIL.matcher(message).matches()) return RED;
    if (WARNING.matcher(message).matches()) return YELLOW;
    if (OK.matcher(message).matches()) return GREEN;
    return null;
  }

}
