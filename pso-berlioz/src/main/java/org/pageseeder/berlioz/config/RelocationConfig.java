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
package org.pageseeder.berlioz.config;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.furi.URIPattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xml.sax.Attributes;

import java.io.File;
import java.io.InputStream;
import java.util.*;

/**
 * Holds the mapping for the relocation filter
 *
 * <p>The relocation mapping can be specified as below:
 *
 * <pre>{@code
 * <?xml version="1.0" encoding="utf-8"?>
 * <relocation-mapping>
 *   <relocation from="/"             to="/html/home"/>
 *   <relocation from="/index.html"   to="/html/home"/>
 *   <relocation from="/html"         to="/html/home"/>
 *   <relocation from="/xml"          to="/xml/home"/>
 *   <relocation from="/{+path}.psml" to="/html/{+path}"/>
 * </relocation-mapping>
 * }</pre>
 *
 * @author Christophe Lauret
 *
 * @version 0.14.6
 * @since 0.12.4
 */
public final class RelocationConfig {

  /**
   * Displays debug information.
   */
  private static final Logger LOGGER = LoggerFactory.getLogger(RelocationConfig.class);

  /**
   * Maps URI patterns to relocate to the URI pattern target.
   */
  private final List<MovedLocationPattern> mapping;

  /**
   * The rules ignored when loading.
   */
  private final List<IgnoredRule> ignored;

  /**
   * Creates an empty relocation configuration with no patterns.
   */
  public RelocationConfig() {
    this(Collections.emptyList());
  }

  /**
   * Creates a relocation configuration with the given list of patterns.
   *
   * @param mapping The relocation patterns; must not be {@code null}.
   */
  public RelocationConfig(List<MovedLocationPattern> mapping) {
    this(mapping, Collections.emptyList());
  }

  private RelocationConfig(List<MovedLocationPattern> mapping, List<IgnoredRule> ignored) {
    this.mapping = mapping;
    this.ignored = ignored;
  }

  /**
   * Returns the target path for the given path, or {@code null} if no pattern matches.
   *
   * @param from The incoming request path.
   * @return The resolved target path, or {@code null} if none matches.
   */
  public @Nullable String relocate(String from) {
    for (MovedLocationPattern pattern : this.mapping) {
      if (pattern.match(from)) return pattern.getTarget(from);
    }
    return null;
  }

  /**
   * Loads the relocation configuration from a file.
   *
   * @param file The XML file to load.
   * @return A new {@code RelocationConfig} populated from the file.
   * @throws ConfigException If the file cannot be read or is invalid.
   */
  public static RelocationConfig newInstance(File file) throws ConfigException {
    return ConfigLoader.parse(new Handler(), file);
  }

  /**
   * Loads the relocation configuration from an input stream.
   *
   * @param in The XML input stream to parse.
   * @return A new {@code RelocationConfig} populated from the stream.
   * @throws ConfigException If the stream cannot be read or is invalid.
   */
  public static RelocationConfig newInstance(InputStream in) throws ConfigException {
    return ConfigLoader.parse(new Handler(), in);
  }

  /**
   * Returns the rules ignored when the file was loaded, in file order.
   *
   * @return An unmodifiable list, empty if no rule was ignored.
   * @since 0.14.6
   */
  public List<IgnoredRule> ignored() {
    return Collections.unmodifiableList(this.ignored);
  }

  /**
   * Returns the relocation patterns of this configuration, in file order.
   *
   * @return An unmodifiable list of patterns.
   * @since 0.14.6
   */
  public List<MovedLocationPattern> patterns() {
    return Collections.unmodifiableList(this.mapping);
  }

  /**
   * Returns the number of relocation patterns in this configuration.
   *
   * @return The pattern count.
   */
  public int size() {
    return this.mapping.size();
  }

  /**
   * Returns {@code true} if this configuration contains no relocation patterns.
   *
   * @return {@code true} if empty.
   */
  public boolean isEmpty() {
    return this.mapping.isEmpty();
  }

  /**
   * Handles the XML for the URI pattern mapping configuration.
   */
  private static class Handler extends ConfigLoader.ConfigHandler<RelocationConfig> {

    private List<MovedLocationPattern> patterns = new ArrayList<>();

    private List<IgnoredRule> ignored = new ArrayList<>();

    private int position = 0;

    /** Used to detect duplicates */
    private final Set<String> matchingPatterns = new HashSet<>();

    public String getSchema() {
      return "relocation-mapping-1.0";
    }

    @Override
    public void startDocument() {
      this.patterns = new ArrayList<>();
      this.ignored = new ArrayList<>();
      this.position = 0;
      this.matchingPatterns.clear();
    }

    @Override
    public void startElement(String uri, String localName, String qName, Attributes atts) {
      if ("relocation".equals(localName)) {
        this.position++;
        URIPattern from = toPattern(atts.getValue("from"));
        URIPattern to = toPattern(atts.getValue("to"));
        if (from == null || to == null) {
          IgnoredRule ignore = IgnoredRule.check(this.position, atts.getValue("from"), from, atts.getValue("to"), to);
          if (ignore != null) this.ignored.add(ignore);
          return;
        }
        if (!this.matchingPatterns.add(from.toString())) {
          LOGGER.warn("URI pattern: {} is mapped twice", from);
        }
        this.patterns.add(new MovedLocationPattern(from, to));
      }
    }

    /**
     * Parse the specified URI Pattern.
     *
     * @param pattern The URI pattern as a string.
     * @return the <code>URIPattern</code> instance or <code>null</code>.
     */
    private static @Nullable URIPattern toPattern(@Nullable String pattern) {
      if (pattern == null) return null;
      try {
        return new URIPattern(pattern);
      } catch (IllegalArgumentException ex) {
        LOGGER.warn("Unparseable URI pattern: {} - ignored mapping", pattern);
        return null;
      }
    }

    @Override
    RelocationConfig getConfig() {
      return new RelocationConfig(this.patterns, this.ignored);
    }
  }

}
