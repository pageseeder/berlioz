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

import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.UnaryOperator;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.BerliozOption;
import org.pageseeder.berlioz.GlobalSettings;
import org.pageseeder.berlioz.error.DetailLevel;
import org.pageseeder.berlioz.security.ControlNetwork;
import org.pageseeder.berlioz.servlet.StartupReport.Section;
import org.pageseeder.berlioz.util.SafeStrings;

/**
 * Reports the built-in options in the Config section of the startup console.
 *
 * <p>Options that differ from their default are details; every option, with its value and where
 * it came from, is listed at <code>verbose</code>. Deprecated options that are set are warnings.
 * Options that relax a security default are information, whatever the mode: they are
 * deliberate choices, such as for local development, but should remain visible. They are not
 * repeated as details, since the information already gives their value.
 * <code>berlioz.errors.inline</code> is a warning when it is not set, as its default changes in 1.0.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.8
 * @since 0.14.8
 */
final class ConfigOptions {

  private ConfigOptions() {
  }

  /**
   * Reports the options of the loaded global settings.
   *
   * @param report Where to report the options
   */
  static void report(StartupReport report) {
    report(report, GlobalSettings::get);
  }

  /**
   * Reports the options.
   *
   * @param report     Where to report the options
   * @param properties The value of each property, <code>null</code> when it is not set
   */
  static void report(StartupReport report, UnaryOperator<@Nullable String> properties) {
    Set<BerliozOption> relaxed = reportRelaxedSecurity(report, properties);
    boolean inlineReported = reportInline(report, properties);
    for (BerliozOption option : BerliozOption.values()) {
      if (isFormerInline(option) || inlineReported && option == BerliozOption.ERROR_INLINE) continue;
      String raw = properties.apply(option.property());
      String defaultValue = option.defaultTo().toString();
      String value = raw != null ? raw.trim() : defaultValue;
      String line = StartupReport.code(option.property()) + " = " + StartupReport.code(display(option, value));
      if (option.isDeprecated()) {
        if (raw != null) {
          report.warn(Section.CONFIG, StartupReport.code(option.property()) + " is deprecated since " + option.deprecatedSince()
              + " and will be removed in " + option.removal());
        }
      } else if (raw == null) {
        report.verbose(Section.CONFIG, line + " (default)");
      } else if (value.equalsIgnoreCase(defaultValue)) {
        report.verbose(Section.CONFIG, line + " (config)");
      } else if (!relaxed.contains(option)) {
        report.detail(Section.CONFIG, line);
      }
    }
  }

  /**
   * Reports a warning if the application must set <code>berlioz.errors.inline</code>, or remove its
   * former name, before upgrading to 1.0.
   *
   * @return <code>true</code> if the warning gives the value used, so that the option is not
   *         reported again
   */
  @SuppressWarnings("removal") // ERROR_GENERATOR_CATCH removed in 1.0
  static boolean reportInline(StartupReport report, UnaryOperator<@Nullable String> properties) {
    String inline = StartupReport.code(BerliozOption.ERROR_INLINE.property());
    String formerName = StartupReport.code(BerliozOption.ERROR_GENERATOR_CATCH.property());
    boolean specified = properties.apply(BerliozOption.ERROR_INLINE.property()) != null;
    String former = properties.apply(BerliozOption.ERROR_GENERATOR_CATCH.property());
    if (former == null) {
      if (!specified) {
        report.warn(Section.CONFIG, inline + " is not set: its default is " + StartupReport.code("true")
            + ", and will be " + StartupReport.code("false") + " in 1.0; set it explicitly");
      }
      return !specified;
    }
    if (specified) {
      report.warn(Section.CONFIG, formerName + " is ignored because " + inline + " is set; remove it");
      return false;
    }
    report.warn(Section.CONFIG, formerName + " is deprecated since 0.14.10 and will be removed in 1.0; use "
        + inline + " = " + StartupReport.code(Boolean.toString(Boolean.parseBoolean(former))));
    return true;
  }

  @SuppressWarnings("removal")
  private static boolean isFormerInline(BerliozOption option) {
    return option == BerliozOption.ERROR_GENERATOR_CATCH;
  }

  /**
   * Reports each option that relaxes a security default as information.
   *
   * @return the options reported
   */
  private static Set<BerliozOption> reportRelaxedSecurity(StartupReport report, UnaryOperator<@Nullable String> properties) {
    Set<BerliozOption> relaxed = EnumSet.noneOf(BerliozOption.class);
    // Parsed as error responses parse it, so that an unknown value, which means minimal, is not reported
    String detail = properties.apply(BerliozOption.ERROR_DETAIL.property());
    if (detail != null && DetailLevel.parse(detail) != DetailLevel.MINIMAL) {
      relaxed.add(BerliozOption.ERROR_DETAIL);
      report.info(Section.CONFIG, StartupReport.code("berlioz.errors.detail") + " = " + StartupReport.code(SafeStrings.forDiagnostic(detail))
          + ": error responses include exception details");
    }
    // A control key is not reported: a strong key is the intended way to authorize control in production
    String network = value(BerliozOption.CONTROL_NETWORK, properties);
    if (ControlNetwork.parse(network) != ControlNetwork.OFF) {
      relaxed.add(BerliozOption.CONTROL_NETWORK);
      report.info(Section.CONFIG, StartupReport.code("berlioz.control.network") + " = " + StartupReport.code(SafeStrings.forDiagnostic(network))
          + ": control parameters are authorized by client address, unsafe behind a reverse proxy");
    }
    if ("true".equalsIgnoreCase(value(BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS, properties))) {
      relaxed.add(BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS);
      report.info(Section.CONFIG, StartupReport.code("berlioz.redirect.trust-forwarded-headers") + " = "
          + StartupReport.code("true") + ": " + StartupReport.code("X-Forwarded-Host") + " and "
          + StartupReport.code("X-Forwarded-Proto") + " are trusted, so every request must pass through a proxy that overwrites them");
    }
    return relaxed;
  }

  private static String value(BerliozOption option, UnaryOperator<@Nullable String> properties) {
    String raw = properties.apply(option.property());
    return raw != null ? raw.trim().toLowerCase(Locale.ROOT) : option.defaultTo().toString();
  }

  /**
   * Returns the value safe to print: the control key is never printed.
   */
  private static String display(BerliozOption option, String value) {
    if (value.isEmpty()) return "(empty)";
    if (option == BerliozOption.CONTROL_KEY) return "(set)";
    return SafeStrings.forDiagnostic(value);
  }

}
