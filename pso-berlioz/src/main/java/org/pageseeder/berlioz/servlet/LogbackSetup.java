/*
 * Copyright 2026 Allette Systems (Australia)
 * http://www.allette.com.au
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.pageseeder.berlioz.servlet;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.util.SafeStrings;
import org.slf4j.ILoggerFactory;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.joran.JoranConfigurator;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.ConsoleAppender;
import ch.qos.logback.core.joran.spi.JoranException;
import ch.qos.logback.core.status.Status;

/**
 * Configures logback from the first logging file that loads.
 *
 * <p>This is the only class of Berlioz that refers to logback, which is an optional dependency:
 * callers must check that SLF4J is bound to logback, without loading any logback class, before
 * using it (see {@link #LOGGER_CONTEXT_CLASS}).
 *
 * <p>Only logback APIs whose signatures are the same from logback 1.3 onward are used.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.8
 * @since 0.14.6
 */
final class LogbackSetup {

  /**
   * The class name of the logback logger context, to compare with the SLF4J logger factory.
   */
  static final String LOGGER_CONTEXT_CLASS = "ch.qos.logback.classic.LoggerContext";

  /**
   * The pattern of the console appender used when no configuration file loads.
   */
  static final String CONSOLE_PATTERN = "%d{HH:mm:ss.SSS} [%thread] %-5level %logger{36} - %msg%n";

  /**
   * The pattern of the console appender used when no configuration file loads and
   * <code>berlioz.color</code> is <code>always</code>.
   */
  static final String CONSOLE_PATTERN_COLOR = "%d{HH:mm:ss.SSS} [%thread] %highlight(%-5level) %gray(%logger{36}) - %msg%n";

  /**
   * The name of the logger used to report problems with the logging configuration.
   */
  private static final String LOGGER_NAME = AppInitializer.class.getName();

  /**
   * The prefix of the messages reporting problems with the logging configuration to the console.
   */
  private static final String CONSOLE_PREFIX = "(!) Logging: ";

  /** What happened to a candidate configuration file. */
  enum Outcome {

    /** The file does not exist. */
    ABSENT,

    /** The file was loaded without errors. */
    LOADED,

    /** The file was loaded, but logback reported errors: the configuration may be incomplete or not applied. */
    LOADED_WITH_ERRORS,

    /** The file could not be loaded. */
    FAILED;

    /** @return the name of the outcome in diagnostics, such as <code>loaded-with-errors</code> */
    String label() {
      return name().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
    }
  }

  /** The outcome of a candidate configuration file. */
  static final class Attempt {

    private final File file;
    private final Outcome outcome;
    private final List<String> problems;
    private final @Nullable String failure;

    Attempt(File file, Outcome outcome, List<String> problems) {
      this(file, outcome, problems, null);
    }

    Attempt(File file, Outcome outcome, List<String> problems, @Nullable String failure) {
      this.file = file;
      this.outcome = outcome;
      this.problems = Collections.unmodifiableList(problems);
      this.failure = failure;
    }

    File file() {
      return this.file;
    }

    Outcome outcome() {
      return this.outcome;
    }

    /** @return the warnings and errors reported while loading the file */
    List<String> problems() {
      return this.problems;
    }

    /** @return why the file could not be loaded, if it failed */
    @Nullable String failure() {
      return this.failure;
    }
  }

  /** The result of the logback configuration. */
  static final class Result {

    private final List<Attempt> attempts;
    private final @Nullable File loaded;
    private final boolean consoleDefault;

    Result(List<Attempt> attempts, @Nullable File loaded, boolean consoleDefault) {
      this.attempts = Collections.unmodifiableList(attempts);
      this.loaded = loaded;
      this.consoleDefault = consoleDefault;
    }

    /** @return each candidate in the order tried */
    List<Attempt> attempts() {
      return this.attempts;
    }

    /** @return the file in use, if any */
    @Nullable File loaded() {
      return this.loaded;
    }

    /** @return whether no file could be loaded, so that logback logs to the console */
    boolean consoleDefault() {
      return this.consoleDefault;
    }

    /** @return whether logback is configured, from a file or with the console default */
    boolean isConfigured() {
      return this.loaded != null || this.consoleDefault;
    }
  }

  private LogbackSetup() {
  }

  /**
   * Configures logback from the first candidate file that loads.
   *
   * @param factory    The SLF4J logger factory, which must be a logback logger context.
   * @param candidates The configuration files in the order to try.
   * @param label      Names a file in the messages, with the folder it is in.
   * @param console    Where to report what is done.
   *
   * @return what happened to each candidate
   */
  static Result configure(ILoggerFactory factory, List<File> candidates, Function<File, String> label,
      Consumer<String> console) {
    return configure((LoggerContext) factory, candidates, label, console);
  }

  /**
   * Configures logback from the first candidate file that loads.
   *
   * <p>A file that exists is loaded after resetting the context. If it fails to load, the next
   * candidate is tried, and the failure is logged once a later file loads. A file that loads with
   * errors is kept, as logback does, and its errors are reported. If every file that exists fails,
   * the context, which was reset, is configured to log to the console at INFO level.
   *
   * <p>If no candidate exists, the context is left untouched.
   *
   * @param context    The logback logger context.
   * @param candidates The configuration files in the order to try.
   * @param label      Names a file in the messages, with the folder it is in.
   * @param console    Where to report what is done.
   *
   * @return what happened to each candidate
   */
  static Result configure(LoggerContext context, List<File> candidates, Function<File, String> label,
      Consumer<String> console) {
    List<Attempt> attempts = new ArrayList<>();
    List<File> failed = new ArrayList<>();
    for (File file : candidates) {
      if (!file.exists()) {
        attempts.add(new Attempt(file, Outcome.ABSENT, Collections.emptyList()));
        continue;
      }
      console.accept("Logging: found " + label.apply(file) + " [logback config file]");
      Attempt attempt = load(context, file, label.apply(file), console);
      attempts.add(attempt);
      if (attempt.outcome() != Outcome.FAILED) {
        reportFallback(context, label.apply(file), names(failed, label), console);
        return new Result(attempts, file, false);
      }
      failed.add(file);
    }
    if (failed.isEmpty()) return new Result(attempts, null, false);
    configureConsole(context);
    console.accept(CONSOLE_PREFIX + "no logback configuration file could be loaded, logging to the console at INFO level");
    String failedNames = names(failed, label);
    context.getLogger(LOGGER_NAME).warn("No logback configuration file could be loaded ({}), logging to the console at INFO level", failedNames);
    return new Result(attempts, null, true);
  }

  private static Attempt load(LoggerContext context, File file, String name, Consumer<String> console) {
    context.reset();
    // Statuses are kept across resets: only report those added by this file
    Set<Status> previous = Collections.newSetFromMap(new IdentityHashMap<>());
    previous.addAll(context.getStatusManager().getCopyOfStatusList());
    JoranException failure = null;
    try {
      JoranConfigurator configurator = new JoranConfigurator();
      configurator.setContext(context);
      configurator.doConfigure(file);
    } catch (JoranException ex) {
      failure = ex;
    }
    List<String> problems = new ArrayList<>();
    int highest = Status.INFO;
    for (Status status : context.getStatusManager().getCopyOfStatusList()) {
      if (status.getLevel() >= Status.WARN && !previous.contains(status)) {
        problems.add(SafeStrings.forDiagnostic(toString(status)));
        highest = Math.max(highest, status.getLevel());
      }
    }
    Outcome outcome;
    if (failure != null) {
      outcome = Outcome.FAILED;
    } else if (highest >= Status.ERROR) {
      outcome = Outcome.LOADED_WITH_ERRORS;
    } else {
      outcome = Outcome.LOADED;
    }
    String description = failure != null ? SafeStrings.forDiagnostic(describe(failure)) : null;
    report(name, outcome, problems, description, context, console);
    return new Attempt(file, outcome, problems, description);
  }

  private static void report(String name, Outcome outcome, List<String> problems, @Nullable String failure,
      LoggerContext context, Consumer<String> console) {
    if (outcome == Outcome.FAILED) {
      console.accept(CONSOLE_PREFIX + name + " could not be loaded: " + failure);
    } else if (outcome == Outcome.LOADED_WITH_ERRORS) {
      console.accept(CONSOLE_PREFIX + name + " loaded with errors, the logging configuration may be incomplete or not applied");
    }
    for (String problem : problems) {
      console.accept(CONSOLE_PREFIX + problem);
    }
    if (outcome == Outcome.LOADED) {
      console.accept("Logging: logback config file OK");
      console.accept("Logging: OK ---------------------------------------------------");
    } else if (outcome == Outcome.LOADED_WITH_ERRORS) {
      context.getLogger(LOGGER_NAME).warn("Logging configuration {} loaded with errors: {}", name, problems);
      console.accept("Logging: DONE (with errors) -----------------------------------");
    }
  }

  private static void reportFallback(LoggerContext context, String loadedName, String failedNames, Consumer<String> console) {
    if (failedNames.isEmpty()) return;
    console.accept(CONSOLE_PREFIX + "using " + loadedName + " because " + failedNames + " could not be loaded");
    context.getLogger(LOGGER_NAME).warn("Logging configuration {} is used because {} could not be loaded", loadedName, failedNames);
  }

  static String consolePattern(ConsoleStyle style) {
    return style.enabled() ? CONSOLE_PATTERN_COLOR : CONSOLE_PATTERN;
  }

  private static void configureConsole(LoggerContext context) {
    context.reset();
    PatternLayoutEncoder encoder = new PatternLayoutEncoder();
    encoder.setContext(context);
    encoder.setPattern(consolePattern(ConsoleStyle.DEFAULT));
    encoder.start();
    ConsoleAppender<ILoggingEvent> appender = new ConsoleAppender<>();
    appender.setContext(context);
    appender.setName("console");
    appender.setEncoder(encoder);
    appender.start();
    Logger root = context.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
    root.setLevel(Level.INFO);
    root.addAppender(appender);
  }

  private static String names(List<File> files, Function<File, String> label) {
    List<String> names = new ArrayList<>(files.size());
    for (File file : files) {
      names.add(label.apply(file));
    }
    return String.join(", ", names);
  }

  private static String describe(JoranException failure) {
    Throwable cause = failure.getCause();
    String text = failure.toString();
    return cause != null && !text.contains(String.valueOf(cause.getMessage())) ? text + " [" + cause + "]" : text;
  }

  private static String toString(Status status) {
    String level = status.getLevel() >= Status.ERROR ? "ERROR" : "WARN";
    Throwable cause = status.getThrowable();
    return level + " " + status.getMessage() + (cause != null ? " [" + cause + "]" : "");
  }

}
