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
import java.util.function.Function;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.BerliozOption;
import org.pageseeder.berlioz.GlobalSettings;
import org.pageseeder.berlioz.security.ControlNetwork;
import org.pageseeder.berlioz.servlet.StartupReport.Section;
import org.pageseeder.berlioz.util.SafeStrings;

/**
 * Reports the built-in options in the Config section of the startup console.
 *
 * <p>Options that differ from their default are details; every option, with its value and where
 * it came from, is listed at <code>verbose</code>. Options that relax a security default and
 * deprecated options that are set are warnings.
 *
 * @since 0.14.8
 */
final class ConfigOptions {

  private static final String DEV = "dev";

  private ConfigOptions() {
  }

  /**
   * Reports the options of the loaded global settings.
   *
   * @param report Where to report the options
   * @param mode   The Berlioz mode
   */
  static void report(StartupReport report, String mode) {
    report(report, mode, GlobalSettings::get);
  }

  /**
   * Reports the options.
   *
   * @param report     Where to report the options
   * @param mode       The Berlioz mode
   * @param properties The value of each property, <code>null</code> when it is not set
   */
  static void report(StartupReport report, String mode, Function<String, @Nullable String> properties) {
    for (BerliozOption option : BerliozOption.values()) {
      String raw = properties.apply(option.property());
      String defaultValue = option.defaultTo().toString();
      String value = raw != null ? raw.trim() : defaultValue;
      String line = option.property() + " = " + display(option, value);
      if (option.isDeprecated()) {
        if (raw != null) {
          report.warn(Section.CONFIG, option.property() + " is deprecated since " + option.deprecatedSince()
              + " and will be removed in " + option.removal());
        }
      } else if (raw == null) {
        report.verbose(Section.CONFIG, line + " (default)");
      } else if (value.equalsIgnoreCase(defaultValue)) {
        report.verbose(Section.CONFIG, line + " (config)");
      } else {
        report.detail(Section.CONFIG, line);
      }
    }
    reportRelaxedSecurity(report, mode, properties);
  }

  /**
   * Warns about each option that relaxes a security default.
   */
  private static void reportRelaxedSecurity(StartupReport report, String mode, Function<String, @Nullable String> properties) {
    String detail = value(BerliozOption.ERROR_DETAIL, properties);
    if (!"minimal".equals(detail)) {
      report.warn(Section.CONFIG, "berlioz.errors.detail = " + SafeStrings.forDiagnostic(detail)
          + ": error responses include exception details");
    }
    boolean dev = DEV.equals(mode);
    if (!dev && !value(BerliozOption.CONTROL_KEY, properties).isEmpty()) {
      report.warn(Section.CONFIG, "berlioz.control.key is set: requests with the key can use control parameters"
          + " outside the dev mode");
    }
    String network = value(BerliozOption.CONTROL_NETWORK, properties);
    if (!dev && ControlNetwork.parse(network) != ControlNetwork.OFF) {
      report.warn(Section.CONFIG, "berlioz.control.network = " + SafeStrings.forDiagnostic(network)
          + ": control parameters are authorized by client address outside the dev mode");
    }
    if ("true".equalsIgnoreCase(value(BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS, properties))) {
      report.warn(Section.CONFIG, "berlioz.redirect.trust-forwarded-headers = true: redirects trust"
          + " X-Forwarded-Host and X-Forwarded-Proto");
    }
  }

  private static String value(BerliozOption option, Function<String, @Nullable String> properties) {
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
