/*
 * Copyright 2015 Allette Systems (Australia)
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
package org.pageseeder.berlioz;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * Checks for deprecated {@link BerliozOption} values when the configuration is reloaded and
 * emits a single WARN-level log per violation.
 *
 * <p>At startup, the startup console reports deprecated options instead, so these warnings are
 * only logged when the configuration is reloaded.
 *
 * <p>This is the internal precursor to the declarative configuration validation layer planned
 * for Theme 5. Each entry maps an option to the specific raw value that constitutes deprecated
 * usage and the message to emit when that value is found in the loaded configuration.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.8
 * @since 0.14.0
 */
final class OptionDeprecations {

  private static final Logger LOGGER = LoggerFactory.getLogger(OptionDeprecations.class);

  private OptionDeprecations() {}

  /**
   * Checks all known deprecated-value constraints against the loaded configuration and logs a
   * warning for each violation. Called once per configuration reload.
   *
   * @param properties the fully resolved configuration properties
   */
  @SuppressWarnings({"deprecation", "removal"})
  static void checkAll(Map<String, String> properties) {
    check(properties, BerliozOption.HTTP_GET_VIA_POST, "true",
        "Config berlioz.http.get-via-post=true is deprecated since 0.14.0 and will be removed in 1.0."
            + " POST requests will never fall back to GET."
            + " Declare explicit POST-mapped services and remove this property.");

    check(properties, BerliozOption.ERROR_PROBLEM_FORMAT, "false",
        "Config berlioz.errors.problem=false enables deprecated non-Problem-Details <error> XML,"
            + " deprecated since 0.14.0 and will be removed in 1.0."
            + " Migrate XSLT error templates to use <problem> elements, then remove this property.");

    check(properties, BerliozOption.XML_HEADER_VERSION, "0.9",
        "Config berlioz.xml.header.version=0.9 enables the legacy XML header format,"
            + " deprecated since 0.14.0 and will be removed in 1.0."
            + " Migrate XSLT templates to the 1.0 header format and remove this property.");

    checkInline(properties);
  }

  /**
   * Checks the option for generator errors, which is renamed and whose default changes in 1.0.
   */
  @SuppressWarnings("removal")
  private static void checkInline(Map<String, String> properties) {
    boolean specified = properties.containsKey(BerliozOption.ERROR_INLINE.property());
    String former = properties.get(BerliozOption.ERROR_GENERATOR_CATCH.property());
    if (specified && former != null) {
      LOGGER.warn("Config berlioz.errors.generator-catch is ignored because berlioz.errors.inline is set."
          + " Remove this property.");
    } else if (former != null) {
      LOGGER.warn("Config berlioz.errors.generator-catch is deprecated since 0.14.10 and will be removed in 1.0."
          + " Use berlioz.errors.inline={} instead.", Boolean.parseBoolean(former));
    } else if (!specified) {
      LOGGER.warn("Config berlioz.errors.inline is not set: its default is true, and will be false in 1.0."
          + " Set it explicitly to true or false.");
    }
  }

  private static void check(Map<String, String> properties, BerliozOption option,
                             String deprecatedValue, String message) {
    String raw = properties.get(option.property());
    if (deprecatedValue.equalsIgnoreCase(raw)) {
      LOGGER.warn(message);
    }
  }
}
