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

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.util.SafeStrings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Collects and prints what Berlioz reports on the console when it starts or stops.
 *
 * <p>Each line has a kind, so that its style, its symbol, whether it is shown at a level and
 * the problem counts do not depend on its wording. Lines are grouped by section, and each
 * section is printed with its status line first when {@link #flush(Section...)} is called.
 *
 * <p>With <code>berlioz.console=legacy</code>, only the {@link #legacy(String)} lines are printed,
 * as they come. Since the console does not show them, the warnings, errors and information
 * reported once logging is configured are logged instead, such as deprecated options and
 * settings that relax a security default; everything else is ignored.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.8
 * @since 0.14.8
 */
final class StartupReport {

  /** The kind of line. */
  enum Kind {

    /** The section succeeded; the message carries its key facts. */
    OK,

    /** Berlioz continues, but something should be looked at. */
    WARN,

    /** The section failed; the application will not work as configured. */
    FAIL,

    /**
     * A deliberate choice to be aware of, such as a setting that relaxes a security default;
     * shown at every level, but not counted as a problem.
     */
    INFO,

    /** A supporting fact, shown at <code>normal</code> and <code>verbose</code>. */
    DETAIL,

    /** A diagnostic fact, shown at <code>verbose</code> only. */
    VERBOSE
  }

  /** The sections, in the order they are printed at startup. */
  enum Section {
    MODE("Mode"),
    APPDATA("AppData"),
    OVERLAYS("Overlays"),
    SERVICES("Services"),
    LOGGING("Logging"),
    CONFIG("Config"),
    LIFECYCLE("Lifecycle");

    private final String label;

    Section(String label) {
      this.label = label;
    }

    String label() {
      return this.label;
    }
  }

  /**
   * The width of the section column, which is the longest section name and two spaces.
   */
  static final int SECTION_WIDTH = 12;

  /**
   * The most causes reported on the line of an exception.
   */
  private static final int CAUSE_LIMIT = 5;

  /**
   * The most stack frames printed at <code>verbose</code>.
   */
  private static final int FRAME_LIMIT = 20;

  /** A status line, with the details that support it. */
  static final class Entry {

    private final Kind kind;
    private final String message;
    private final @Nullable Throwable error;
    private final List<Entry> details = new ArrayList<>();

    private Entry(Kind kind, String message, @Nullable Throwable error) {
      this.kind = kind;
      this.message = message;
      this.error = error;
    }

    /**
     * Adds a detail shown under this line at <code>normal</code> and <code>verbose</code>.
     *
     * @param detail the detail
     * @return this entry
     */
    Entry detail(String detail) {
      this.details.add(new Entry(Kind.DETAIL, detail, null));
      return this;
    }

    /**
     * Adds a detail shown under this line at <code>verbose</code> only.
     *
     * @param detail the detail
     * @return this entry
     */
    Entry verbose(String detail) {
      this.details.add(new Entry(Kind.VERBOSE, detail, null));
      return this;
    }

    Kind kind() {
      return this.kind;
    }

    /**
     * @return the message, without the markers of its values
     */
    String message() {
      return ConsoleStyle.plain(this.message);
    }
  }

  private final String prefix;
  private final ConsoleLevel level;
  private final ConsoleStyle style;
  private final Consumer<String> out;
  private final Logger logger;
  private final long start = System.nanoTime();
  private final Map<Section, List<Entry>> pending = new EnumMap<>(Section.class);
  private final List<String> problems = new ArrayList<>();
  private int errors;
  private int warnings;
  private boolean logging;

  /**
   * @param prefix The prefix of every line, such as <code>[BERLIOZ_INIT]</code>
   * @param level  The amount of output
   * @param style  How lines are styled
   * @param out    Where lines are printed
   */
  StartupReport(String prefix, ConsoleLevel level, ConsoleStyle style, Consumer<String> out) {
    this(prefix, level, style, out, LoggerFactory.getLogger(AppInitializer.class));
  }

  /**
   * @param prefix The prefix of every line, such as <code>[BERLIOZ_INIT]</code>
   * @param level  The amount of output
   * @param style  How lines are styled
   * @param out    Where lines are printed
   * @param logger Where exceptions, and with <code>legacy</code> problems, are logged once logging is ready
   */
  StartupReport(String prefix, ConsoleLevel level, ConsoleStyle style, Consumer<String> out, Logger logger) {
    this.prefix = prefix;
    this.level = level;
    this.style = style;
    this.out = out;
    this.logger = logger;
  }

  /**
   * @return the level of this report
   */
  ConsoleLevel level() {
    return this.level;
  }

  /**
   * @return the number of errors reported
   */
  int errors() {
    return this.errors;
  }

  /**
   * @return the number of warnings reported
   */
  int warnings() {
    return this.warnings;
  }

  /**
   * @return the number of milliseconds since this report was created
   */
  long elapsed() {
    return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - this.start);
  }

  /**
   * Indicates that logging is configured: from now on, exceptions are also logged.
   */
  void loggingReady() {
    this.logging = true;
  }

  /**
   * Prints a line of the 0.14.7 console, only with <code>berlioz.console=legacy</code>.
   *
   * @param message the line as printed in 0.14.7
   */
  void legacy(String message) {
    if (this.level == ConsoleLevel.LEGACY) {
      this.out.accept(this.style.line(this.prefix, message));
    }
  }

  /**
   * Prints a line that is not part of a section, such as the root of the application, at
   * <code>normal</code> and <code>verbose</code>.
   *
   * <p>The label has no status marker, and is aligned with the section labels.
   *
   * @param label   the label, such as <code>Root</code>
   * @param message the message
   */
  void header(String label, String message) {
    if (this.level == ConsoleLevel.NORMAL || this.level == ConsoleLevel.VERBOSE) {
      StringBuilder line = new StringBuilder(this.style.prefix(this.prefix)).append(' ');
      for (int i = 0; i <= this.style.markerWidth(); i++) line.append(' ');
      line.append(label).append(pad(label)).append(this.style.values(message));
      this.out.accept(line.toString());
    }
  }

  /**
   * Prints the first line, at <code>normal</code> and <code>verbose</code>: the title stands
   * out in the banner color, the facts that follow do not.
   *
   * @param title The title, such as <code>Starting Berlioz 0.14.8</code>
   * @param facts What follows the title, such as the versions of Java and the servlet container
   */
  void banner(String title, String facts) {
    if (this.level == ConsoleLevel.NORMAL || this.level == ConsoleLevel.VERBOSE) {
      this.out.accept(this.style.prefix(this.prefix) + ' ' + this.style.banner(title) + facts);
    }
  }

  /**
   * Reports that a section succeeded.
   *
   * @param section the section
   * @param summary the key facts of the section
   * @return the entry, to add details
   */
  Entry ok(Section section, String summary) {
    return add(section, new Entry(Kind.OK, summary, null));
  }

  /**
   * Reports a warning: Berlioz continues, but something should be looked at.
   *
   * @param section the section
   * @param message the warning
   * @return the entry, to add details
   */
  Entry warn(Section section, String message) {
    return warn(section, message, null);
  }

  /**
   * Reports a warning caused by an exception.
   *
   * @param section the section
   * @param message the warning
   * @param error   the exception, if any
   * @return the entry, to add details
   */
  Entry warn(Section section, String message, @Nullable Throwable error) {
    this.warnings++;
    return add(section, new Entry(Kind.WARN, message, error));
  }

  /**
   * Reports an error: the application will not work as configured.
   *
   * @param section the section
   * @param message the error
   * @return the entry, to add details
   */
  Entry fail(Section section, String message) {
    return fail(section, message, null);
  }

  /**
   * Reports an error caused by an exception.
   *
   * @param section the section
   * @param message the error
   * @param error   the exception, if any
   * @return the entry, to add details
   */
  Entry fail(Section section, String message, @Nullable Throwable error) {
    this.errors++;
    return add(section, new Entry(Kind.FAIL, message, error));
  }

  /**
   * Reports a deliberate choice to be aware of, such as a setting that relaxes a security
   * default. It is shown at every level, like a warning, but is not counted as one.
   *
   * @param section the section
   * @param message the information
   * @return the entry, to add details
   */
  Entry info(Section section, String message) {
    return add(section, new Entry(Kind.INFO, message, null));
  }

  /**
   * Reports a supporting fact of the section, shown at <code>normal</code> and <code>verbose</code>.
   *
   * @param section the section
   * @param message the fact
   */
  void detail(Section section, String message) {
    add(section, new Entry(Kind.DETAIL, message, null));
  }

  /**
   * Reports a diagnostic fact of the section, shown at <code>verbose</code> only.
   *
   * @param section the section
   * @param message the fact
   */
  void verbose(Section section, String message) {
    add(section, new Entry(Kind.VERBOSE, message, null));
  }

  /**
   * Returns the lines reported for a section and not yet printed.
   *
   * @param section the section
   * @return the entries in the order they were reported
   */
  List<Entry> entries(Section section) {
    return Collections.unmodifiableList(this.pending.getOrDefault(section, List.of()));
  }

  /**
   * Prints the sections, in the order given, and forgets them.
   *
   * <p>At <code>quiet</code>, warnings, errors and information are kept until {@link #finish(String, String)}.
   *
   * @param sections the sections that are complete
   */
  void flush(Section... sections) {
    for (Section section : sections) {
      List<Entry> entries = this.pending.remove(section);
      if (entries == null || this.level == ConsoleLevel.LEGACY) continue;
      List<String> lines = render(section, entries);
      if (this.level == ConsoleLevel.QUIET) this.problems.addAll(lines);
      else lines.forEach(this.out);
    }
  }

  /**
   * Prints the last line, with the outcome and the number of problems.
   *
   * <p>At <code>quiet</code>, prints the summary line, then every warning, error and information.
   *
   * @param last    The last line at <code>normal</code> and <code>verbose</code>, such as <code>Started in 12 ms</code>
   * @param summary The summary line at <code>quiet</code>
   */
  void finish(String last, String summary) {
    finish(last, summary, false);
  }

  private void finish(String last, String summary, boolean aborted) {
    flush(Section.values());
    if (this.level == ConsoleLevel.LEGACY) return;
    boolean quiet = this.level == ConsoleLevel.QUIET;
    String text = ConsoleStyle.plain(quiet ? summary : last);
    String line = this.style.outcome(text, this.errors, this.warnings, aborted);
    this.out.accept(this.style.prefix(this.prefix) + ' ' + line);
    if (quiet) this.problems.forEach(this.out);
  }

  /**
   * Prints what is left of the report when the phase ends with an exception, then a last line
   * with the exception, counted as an error.
   *
   * <p>Nothing is printed with <code>legacy</code>, whose lines are printed as they come.
   *
   * @param last    The last line at <code>normal</code> and <code>verbose</code>, such as <code>Failed to start after 12 ms</code>
   * @param summary The summary line at <code>quiet</code>
   * @param error   The exception that ended the phase
   */
  void abort(String last, String summary, Throwable error) {
    this.errors++;
    String cause = ": " + oneLine(error);
    finish(last + cause, summary + cause, true);
  }


  /**
   * Marks a value in a message, such as a mode, a property name or its value, so that it is
   * shown in a distinct color when colors are on.
   *
   * <p>Absolute and labelled paths are not marked, to keep long lines readable.
   *
   * @param value the value
   * @return the value between markers, removed when the line is printed
   */
  static String code(Object value) {
    return ConsoleStyle.VALUE_START + String.valueOf(value) + ConsoleStyle.VALUE_END;
  }

  /**
   * Returns <code>1 listener</code> or <code>2 listeners</code>.
   *
   * @param count the count
   * @param noun  the singular noun
   * @return the count and the noun, plural unless the count is 1
   */
  static String plural(int count, String noun) {
    return count + " " + noun + (count == 1 ? "" : "s");
  }

  /**
   * Returns an exception on one line: its type and message, then the type and message of each cause.
   *
   * @param error the exception
   * @return the exception on one line, safe to print
   */
  static String oneLine(Throwable error) {
    StringBuilder line = new StringBuilder(describe(error));
    Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
    seen.add(error);
    Throwable cause = error.getCause();
    for (int i = 0; cause != null && i < CAUSE_LIMIT && seen.add(cause); i++) {
      line.append("; caused by ").append(describe(cause));
      cause = cause.getCause();
    }
    return line.toString();
  }

  private static String describe(Throwable error) {
    String message = error.getMessage();
    String type = error.getClass().getName();
    return message != null ? type + ": " + SafeStrings.forDiagnostic(message) : type;
  }

  private Entry add(Section section, Entry entry) {
    this.pending.computeIfAbsent(section, s -> new ArrayList<>()).add(entry);
    if (!this.logging) return entry;
    if (entry.error != null) {
      this.logger.error("{}: {}", section.label(), entry.message(), entry.error);
    } else if (this.level == ConsoleLevel.LEGACY) {
      // The legacy console does not show the problems and information of the report
      if (entry.kind == Kind.FAIL) this.logger.error("{}: {}", section.label(), entry.message());
      else if (entry.kind == Kind.WARN || entry.kind == Kind.INFO) this.logger.warn("{}: {}", section.label(), entry.message());
    }
    return entry;
  }

  /**
   * Renders a section: its status line first (the first OK line, or else the first problem),
   * the details of the section, then its other warnings, errors and information.
   */
  private List<String> render(Section section, List<Entry> entries) {
    boolean quiet = this.level == ConsoleLevel.QUIET;
    Entry primary = primary(entries);
    List<String> lines = new ArrayList<>();
    if (primary != null && !(quiet && primary.kind == Kind.OK)) {
      status(section, primary, lines);
    }
    if (!quiet) {
      for (Entry entry : entries) {
        if (entry.kind == Kind.DETAIL || entry.kind == Kind.VERBOSE) detail(entry, lines);
      }
    }
    for (Entry entry : entries) {
      if (entry != primary && isStatus(entry)) status(section, entry, lines);
    }
    return lines;
  }

  /**
   * @return the entry shown on the section's status line: the first OK line, or else the first problem
   */
  private static @Nullable Entry primary(List<Entry> entries) {
    for (Entry entry : entries) {
      if (entry.kind == Kind.OK) return entry;
    }
    for (Entry entry : entries) {
      if (isStatus(entry)) return entry;
    }
    return null;
  }

  /**
   * @return whether the entry is printed as a status line after the details: a warning, an error or information
   */
  private static boolean isStatus(Entry entry) {
    return entry.kind == Kind.WARN || entry.kind == Kind.FAIL || entry.kind == Kind.INFO;
  }

  private void status(Section section, Entry entry, List<String> lines) {
    StringBuilder line = new StringBuilder();
    line.append(this.style.prefix(this.prefix)).append(' ').append(this.style.status(entry.kind, section.label()));
    line.append(pad(section.label())).append(this.style.values(entry.message));
    if (entry.error != null) {
      line.append(": ").append(oneLine(entry.error));
      if (this.logging) line.append(" (see logs)");
    }
    lines.add(line.toString());
    for (Entry detail : entry.details) detail(detail, lines);
    if (entry.error != null && this.level == ConsoleLevel.VERBOSE) {
      StackTraceElement[] frames = entry.error.getStackTrace();
      for (int i = 0; i < frames.length && i < FRAME_LIMIT; i++) {
        lines.add(indent() + "    at " + frames[i]);
      }
      if (frames.length > FRAME_LIMIT) lines.add(indent() + "    ... " + (frames.length - FRAME_LIMIT) + " more");
    }
  }

  private void detail(Entry entry, List<String> lines) {
    if (entry.kind == Kind.VERBOSE && this.level != ConsoleLevel.VERBOSE) return;
    lines.add(indent() + this.style.values(entry.message));
  }

  private String indent() {
    StringBuilder indent = new StringBuilder(this.style.prefix(this.prefix)).append(' ');
    for (int i = 0; i < this.style.markerWidth() + 1 + SECTION_WIDTH; i++) indent.append(' ');
    return indent.toString();
  }

  /**
   * @return the spaces after the label up to the message column
   */
  private static String pad(String label) {
    StringBuilder padding = new StringBuilder();
    for (int i = label.length(); i < SECTION_WIDTH; i++) padding.append(' ');
    return padding.toString();
  }

}
