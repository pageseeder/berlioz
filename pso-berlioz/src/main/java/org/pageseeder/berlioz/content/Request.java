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
package org.pageseeder.berlioz.content;

import java.util.Collection;
import java.util.List;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpSession;

import org.jspecify.annotations.Nullable;

/**
 * An incoming request, providing access to its parameters, attributes, cookies, session, location
 * and environment.
 *
 * <p>Generators read the request through this interface and return a {@link Response} to set the
 * status, headers or redirect. Only the attributes of the request can be modified. Legacy
 * {@link ContentGenerator} implementations use {@link ContentRequest} instead, which can also set
 * the status and redirect.
 *
 * <p>The collection-returning methods ({@link #parameterNames()}, {@link #parameterValues(String)},
 * {@link #cookies()}) replace the legacy array and {@code Enumeration} variants on
 * {@link ContentRequest}.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.10
 * @since 0.13.1
 */
public interface Request {

  /**
   * Returns the path used for service lookup, also available as {@code getLocation().info().path()}.
   * For a prefix mapping this is the path info when present. Otherwise it is the servlet path
   * without its last extension. Use {@link Location#path()} for the complete request URI path.
   *
   * @return the Berlioz path, never {@code null}
   */
  String getBerliozPath();

  /**
   * Returns the first of the {@linkplain #parameterValues(String) effective values},
   * or {@code null} if absent or the first value is empty.
   *
   * @param name the parameter name
   * @return the value, or {@code null}
   */
  @Nullable String getParameter(String name);

  /**
   * Returns the named parameter value, or {@code def} if absent or empty.
   *
   * @param name the parameter name
   * @param def  the fallback value
   * @return the value, or {@code def}
   */
  String getParameter(String name, String def);

  /**
   * Returns a builder for typed, validating access to the named parameter.
   *
   * <pre>{@code
   * int page       = request.parameter("page").asInt().clamp(1, 10000).defaultValue(1);
   * LocalDate from = request.parameter("from").asLocalDate().optional();
   * String sort    = request.parameter("sort").oneOf("name","date","title").required();
   * }</pre>
   *
   * @param name the parameter name
   * @return a builder for the named parameter
   */
  default ParameterBuilder parameter(String name) {
    return new ParameterBuilder(name, getParameter(name));
  }

  /**
   * Resolves a request parameter using the given spec.
   *
   * <p>The spec encodes the parameter name, type conversion, constraints, and terminal behavior.
   * Define specs as {@code public static final} fields and share them across generators:
   *
   * <pre>{@code
   * interface AppParameters {
   *   ParameterSpec<Integer> PAGE   = ParameterSpec.of("page",   b -> b.asInt().clamp(1, 10000).defaultValue(1));
   *   ParameterSpec<Status>  STATUS = ParameterSpec.of("status", b -> b.asEnum(Status.class).optional(Status.ACTIVE));
   * }
   *
   * int    page   = req.parameter(AppParameters.PAGE);
   * Status status = req.parameter(AppParameters.STATUS);
   * }</pre>
   *
   * @param <T>  the resolved type
   * @param spec the parameter spec
   * @return the resolved value; {@code null} only if the spec can resolve to {@code null}
   * @throws org.pageseeder.berlioz.error.InvalidParameterException if the spec's resolver throws (e.g., a required parameter is absent)
   */
  default <T extends @Nullable Object> T parameter(ParameterSpec<T> spec) {
    return spec.resolve(parameter(spec.name()));
  }

  /**
   * Returns the names of all parameters in this request.
   *
   * @return an unordered, non-null collection of parameter names; empty if none
   */
  Collection<String> parameterNames();

  /**
   * Returns the effective values of the named parameter for this generator, in order.
   *
   * <p>Query string values precede form body values. A resolved URI variable replaces
   * all submitted values of the same name. A parameter configured on this generator
   * replaces all values of its name for this generator alone. Its placeholders use
   * the first values available after URI resolution and before generator configuration.
   *
   * <p>Empty values are included, unlike {@link #getParameter(String)} and
   * {@link #parameter(String)}, which use the first value only and treat it as absent when empty.
   *
   * @param name the parameter name
   * @return a non-null list of values, empty if the parameter is absent
   */
  List<String> parameterValues(String name);

  /**
   * Returns the named request attribute, or {@code null} if not set.
   *
   * @param name the attribute name
   * @return the attribute value, or {@code null}
   */
  @Nullable Object getAttribute(String name);

  /**
   * Sets the named request attribute.
   *
   * @param name the attribute name
   * @param o    the value
   */
  void setAttribute(String name, Object o);

  /**
   * Returns the cookies sent with this request.
   *
   * @return a non-null, unmodifiable list of cookies; empty if none were sent
   */
  List<Cookie> cookies();

  /**
   * Returns the HTTP session, or {@code null} if none exists.
   *
   * @return the session, or {@code null}
   */
  @Nullable HttpSession getSession();

  /**
   * Returns the environment of this request.
   *
   * @return the environment, never {@code null}
   */
  Environment getEnvironment();

  /**
   * Returns location information for this request.
   *
   * @return the location, never {@code null}
   */
  Location getLocation();

}
