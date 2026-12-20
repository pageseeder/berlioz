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
package org.pageseeder.berlioz.servlet;

import java.text.ParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.content.ContentRequest;
import org.pageseeder.berlioz.content.Environment;
import org.pageseeder.berlioz.content.Location;
import org.pageseeder.berlioz.furi.URIResolveResult;
import org.pageseeder.berlioz.http.QueryBodyParameters;
import org.pageseeder.berlioz.util.ISO8601;
import org.pageseeder.berlioz.util.Redaction;
import org.pageseeder.berlioz.util.SafeStrings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Wraps a {@link javax.servlet.ServletRequest} instance and provide methods
 * to access the parameters and attributes consistently.
 *
 * @author Christophe Lauret
 * @author Tu Tak Tran
 *
 * @version 0.14.9
 * @since 0.7
 */
public abstract class HttpRequestWrapper implements ContentRequest {

  /**
   * Displays debug information.
   */
  private static final Logger LOGGER = LoggerFactory.getLogger(HttpRequestWrapper.class);

  /**
   * Longest message written to the log when a parameter cannot be parsed.
   */
  private static final int MAX_LOGGED_MESSAGE_LENGTH = 128;

  /**
   * The wrapped {@link javax.servlet.ServletRequest}.
   */
  private final HttpServletRequest req;

  /**
   * The wrapped {@link javax.servlet.ServletResponse}.
   */
  private final HttpServletResponse res;

  /**
   * The environment.
   */
  private final Environment env;

  /**
   * The location of the resource requested.
   */
  private final Location location;

  /**
   * Maps parameter names to all their values, in order.
   */
  private final Map<String, List<String>> parameters;

  // Constructors
  // ----------------------------------------------------------------------------------------------

  /**
   * Creates a new wrapper around the specified HTTP servlet request.
   *
   * @param core       The core HTTP information.
   * @param parameters The list of parameters.
   *
   * @throws NullPointerException If the request is <code>null</code>.
   */
  HttpRequestWrapper(CoreHttpRequest core, Map<String, List<String>> parameters) {
    Objects.requireNonNull(core, "Cannot construct wrapper around null request.");
    this.req = core.request();
    this.res = core.response();
    this.env = core.environment();
    this.location = core.location();
    this.parameters = parameters;
  }

// generic parameter methods ----------------------------------------------------------------------

  @Override
  public final String getBerliozPath() {
    return this.location.info().path();
  }

  @Override
  public final @Nullable String getParameter(String name) {
    List<String> values = this.parameters.get(name);
    String value = values != null && !values.isEmpty() ? values.get(0) : this.req.getParameter(name);
    return ("".equals(value))? null : value;
  }

  @Override
  public final String getParameter(String name, String def) {
    String value = getParameter(name);
    return (value == null || value.isEmpty())? def : value;
  }

  @Override
  public final Collection<String> parameterNames() {
    return Collections.unmodifiableSet(this.parameters.keySet());
  }

  @Override
  public final List<String> parameterValues(String name) {
    List<String> values = this.parameters.get(name);
    if (values != null) return Collections.unmodifiableList(values);
    String[] submitted = this.req.getParameterValues(name);
    return submitted != null ? Arrays.asList(submitted) : Collections.emptyList();
  }

  @Override
  public final List<Cookie> cookies() {
    Cookie[] arr = this.req.getCookies();
    return arr != null ? List.of(arr) : Collections.emptyList();
  }

  /**
   * {@inheritDoc}
   * @deprecated Use {@link #parameterValues(String)} instead.
   */
  @Override
  @Deprecated(since = "0.13.1")
  @SuppressWarnings("java:S1133")
  public final String @Nullable [] getParameterValues(String name) {
    List<String> values = this.parameters.get(name);
    return values != null ? values.toArray(new String[0]) : this.req.getParameterValues(name);
  }

  /**
   * {@inheritDoc}
   * @deprecated Use {@link #parameterNames()} instead.
   */
  @Override
  @Deprecated(since = "0.13.1")
  @SuppressWarnings("java:S1133")
  public final Enumeration<String> getParameterNames() {
    return Collections.enumeration(this.parameters.keySet());
  }

  @Override
  public final Environment getEnvironment() {
    return this.env;
  }

// specific methods ---------------------------------------------------------------------

  @Override
  public final int getIntParameter(String name, int def) {
    String value = getParameter(name);
    if (value == null || value.isEmpty()) return def;
    try {
      return Integer.parseInt(value);
    } catch (NumberFormatException ex) {
      LOGGER.info("Unable to parse {} parameter: {}", name, parseFailureForLog(name, ex));
      return def;
    }
  }

  @Override
  public final long getLongParameter(String name, long def) {
    String value = getParameter(name);
    if (value == null || value.isEmpty()) return def;
    try {
      return Long.parseLong(value);
    } catch (NumberFormatException ex) {
      LOGGER.info("Unable to parse {} parameter: {}", name, parseFailureForLog(name, ex));
      return def;
    }
  }

  /**
   * {@inheritDoc}
   * @deprecated Use {@code parameter(name).asLocalDate()} instead.
   */
  @Override
  @Deprecated(since = "0.13.1")
  @SuppressWarnings("java:S1133")
  public final @Nullable Date getDateParameter(String name) {
    String value = this.getParameter(name);
    if (value == null) return null;
    try {
      return ISO8601.parseAuto(value);
    } catch (ParseException ex) {
      LOGGER.info("Unable to parse {} parameter as a date: {}", name, parseFailureForLog(name, ex));
      return null;
    }
  }

  public final @Nullable String getPathInfo() {
    return this.req.getPathInfo();
  }

  /**
   * {@inheritDoc}
   * @deprecated Use {@link #cookies()} instead.
   */
  @Override
  @Deprecated(since = "0.13.1")
  @SuppressWarnings("java:S1133")
  public final Cookie @Nullable [] getCookies() {
    return this.req.getCookies();
  }

// attributes -------------------------------------------------------------------------------------

  @Override
  public final @Nullable Object getAttribute(String name) {
    return this.req.getAttribute(name);
  }

  @Override
  public final void setAttribute(String name, Object o) {
    this.req.setAttribute(name, o);
  }

  /**
   * Returns the wrapped HTTP servlet request.
   *
   * <p>This effectively enables the content generator to bypass the clean and simple
   * methods of the content request, use wisely...
   *
   * @return The wrapped HTTP servlet request.
   */
  public final HttpServletRequest getHttpRequest() {
    return this.req;
  }

  /**
   * Returns the attached HTTP servlet response.
   *
   * <p>This effectively enables the content generator to make use of the HTTP servlet
   * response, use wisely...
   *
   * @return The attached HTTP servlet response.
   */
  public final HttpServletResponse getHttpResponse() {
    return this.res;
  }

  @Override
  public final Location getLocation() {
    return this.location;
  }

  /**
   * Utility method that determines whether this request contains multipart content.
   *
   * @return <code>true</code> if the request is multipart;
   *         <code>false</code> otherwise.
   */
  public final boolean isMultipartContent() {
    if (!"post".equalsIgnoreCase(this.req.getMethod())) return false;
    String contentType = this.req.getContentType();
    if (contentType == null) return false;
    return contentType.toLowerCase().startsWith("multipart/");
  }

  /**
   * Returns the session of the wrapped HTTP servlet request.
   *
   * @return The session of the HTTP servlet request.
   */
  @Override
  public final @Nullable HttpSession getSession() {
    return this.req.getSession(false);
  }

  // utility methods
  // ----------------------------------------------------------------------------------------------

  /**
   * Returns the Berlioz path from an HTTP Servlet request.
   *
   * <p>The Berlioz path corresponds to:
   * <ul>
   *   <li>the <code>pathInfo</code> when the Berlioz Servlet is mapped using a prefix servlet
   *   (for example <code>/html/*</code>);</li>
   *   <li>the <code>servletPath</code> when the Berlioz Servlet is mapped using a suffix servlet
   *   (for example <code>*.html</code>);</li>
   * </ul>
   *
   * <p>Use this method in preference to the {@link #getPathInfo()} which only works if Berlioz is
   * mapped to prefixes.
   *
   * @param req The HTTP servlet request.
   * @return the corresponding Berlioz Path.
   */
  public static String getBerliozPath(HttpServletRequest req) {
    // Try to get the path info (when mapped to '/prefix/*')
    String pathInfo = req.getPathInfo();
    if (pathInfo != null) return pathInfo;
    // Otherwise assume that it is mapped to '*.suffix'
    String path = req.getServletPath();
    int dot = path.lastIndexOf('.');
    return dot == -1 ? path : path.substring(0, dot);
  }

  // protected and private methods
  // ----------------------------------------------------------------------------------------------

  /**
   * Configure this request wrapper for the specified service match.
   *
   * <p>Every value of a repeated parameter is kept, in order: those of the URL query string come
   * before those of the body, including {@link QueryBodyParameters QUERY body parameters}, so the
   * first value is that of the query string. A URI template path variable replaces all the values
   * submitted with the same name. Neither the URL query string nor HTTP itself define what should happen when a
   * name appears in more than one of these sources — this ordering is a Berlioz policy choice, not
   * a requirement of any standard; see {@link QueryBodyParameters} for the QUERY-body case
   * specifically.
   *
   * <p>While an error is rendered, only the query string is used and the body is not read, see
   * {@link ErrorRequest}.
   *
   * @param req     The HTTP servlet request.
   * @param results The results of the URI resolution.
   *
   * @return A map of the parameters for the specified request and results
   */
  protected static Map<String, List<String>> toParameters(HttpServletRequest req, URIResolveResult results) {
    // Read the QUERY method body parameters first, as a malformed request is reported there; a no-op
    // for methods other than QUERY, non-form bodies, and engines that already expose them through
    // getParameterMap()
    Map<String, List<String>> body = ErrorRequest.isError(req) ? Map.of() : QueryBodyParameters.parseAll(req);
    Map<String, List<String>> parameters = new LinkedHashMap<>();
    // Load all HTTP parameters
    for (Entry<String, String[]> entry : req.getParameterMap().entrySet()) {
      parameters.put(entry.getKey(), Arrays.asList(entry.getValue()));
    }
    // Add the QUERY method body parameters after those of the query string; the values are only
    // copied when a name is in both
    body.forEach((name, values) -> parameters.merge(name, values, (first, last) -> {
      List<String> all = new ArrayList<>(first);
      all.addAll(last);
      return all;
    }));
    // Load all URL parameters (takes precedence over HTTP parameters)
    for (String name : results.names()) {
      Object o = results.get(name);
      if (o != null) {
        parameters.put(name, List.of(o.toString()));
      }
    }
    return parameters;
  }

  /**
   * Returns the message of the exception thrown when a parameter cannot be parsed, safe to write
   * to a log. The message includes the value from the client, such as {@code For input string: "x"},
   * so it is redacted if the name of the parameter is sensitive, its control characters are escaped
   * and its length is limited.
   */
  static String parseFailureForLog(String name, Exception ex) {
    return SafeStrings.forLog(Redaction.redact(name, String.valueOf(ex.getMessage())), MAX_LOGGED_MESSAGE_LENGTH);
  }

}
