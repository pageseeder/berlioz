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

import java.util.Locale;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;

/**
 * How much the startup and shutdown console reports, set with <code>berlioz.console</code>
 * before the first line is printed.
 *
 * <p>Warnings and errors are reported at every level.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.8
 * @since 0.14.8
 */
enum ConsoleLevel {

  /** One summary line, then every warning and error. */
  QUIET,

  /** One status line per section with its key facts, warnings and errors (default). */
  NORMAL,

  /** Everything in {@link #NORMAL}, plus the files looked at, every option and stack traces. */
  VERBOSE,

  /**
   * The 0.14.7 text, unchanged.
   *
   * <p>Deprecated since 0.14.8, removed in 1.0. The constant is not annotated because the option
   * value, not this package-private enum, is what applications use.
   */
  LEGACY;

  /**
   * Parses the value of the option.
   *
   * <p>Only <code>quiet</code>, <code>normal</code>, <code>verbose</code> and <code>legacy</code>
   * are accepted, after trimming. Any other value, including an empty one, is reported without
   * being echoed, and {@link #NORMAL} is used.
   *
   * @param value the value of the option from the first source that defines it, if any
   * @param warn  where to report an invalid value
   * @return the level to use
   */
  static ConsoleLevel parse(@Nullable String value, Consumer<String> warn) {
    if (value == null) return NORMAL;
    String trimmed = value.trim();
    for (ConsoleLevel level : values()) {
      if (level.value().equals(trimmed)) return level;
    }
    warn.accept("invalid " + StartupReport.code("berlioz.console")
        + " value, expected " + QUIET.code() + ", " + NORMAL.code() + ", "
        + VERBOSE.code() + " or " + LEGACY.code() + "; using " + NORMAL.code());
    return NORMAL;
  }

  /** @return the value of the option for this level, such as <code>normal</code> */
  String value() {
    return name().toLowerCase(Locale.ROOT);
  }

  private String code() {
    return StartupReport.code(value());
  }
}
