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
package org.pageseeder.berlioz.error;

/**
 * Controls how much diagnostic information is included in error responses.
 *
 * <p>Each level makes a promise about what the response can contain:
 * <ul>
 *   <li>{@link #MINIMAL} — what was written for the client: the status, type, title, detail and
 *       extension members of the problem, including the message of an {@link HttpException}.
 *       Nothing is taken from an unexpected exception. Use it in production.</li>
 *   <li>{@link #STANDARD} — what failed: adds the diagnostic members of the problem, and the class,
 *       message and source location of the exception. Not suitable for public sites.</li>
 *   <li>{@link #FULL} — how it failed: adds the stack trace and the causes. Development only.</li>
 * </ul>
 *
 * <p>A level never hides an extension member. Use {@link ProblemDetails#diagnostic(String, String)}
 * for a value that clients must not see in production.
 *
 * <p>The string representation (lower-case enum name) is the value used in
 * {@code berlioz.errors.detail} configuration.</p>
 *
 * @author Christophe Lauret
 *
 * @version 0.14.10
 * @since 0.13.5
 */
public enum DetailLevel {

  MINIMAL, STANDARD, FULL;

  /**
   * Parses the config string value, returning {@link #MINIMAL} for any unrecognised value.
   *
   * @param value the raw config string (e.g. {@code "minimal"}, {@code "standard"}, {@code "full"})
   * @return the matching level, or {@link #MINIMAL} if the value is not recognised
   */
  public static DetailLevel parse(String value) {
    switch (value.toLowerCase()) {
      case "standard": return STANDARD;
      case "full":     return FULL;
      default:         return MINIMAL;
    }
  }

}
