package org.pageseeder.berlioz.servlet;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.DispatcherType;
import javax.servlet.RequestDispatcher;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletRequestWrapper;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The request that failed, as seen while its error is rendered: it exposes only the parameters of
 * the query string.
 *
 * <p>Reading the parameters of a request makes the container read its form body. The body of a
 * request that failed may not be readable, such as when the client still waits for
 * {@code 100 Continue} or when the form is over the size limit of the container, and the container
 * would then replace the status of the original error.
 *
 * <p>When the container dispatches the error, the parameters are therefore parsed from the query
 * string. Otherwise, the error is rendered within the request that failed, and the parameters are
 * those of that request, so that the changes made by an application filter are kept. They are still
 * limited to the names in the query string, and there are none if they cannot be read. If the query
 * string has parameters, this may read a form body that was not read yet.
 *
 * <p>The parameters are read once, when the request is wrapped, so that every method returns the
 * same values even if a filter changes only some of them.
 *
 * <p>When the location of the error page has its own query string, its parameters come first,
 * followed by those of the request that failed, the order used by servlet containers.
 *
 * <p>When parsed here, the query string is decoded as UTF-8, and parameters that cannot be decoded
 * are left out, as are those after the first 1,000: the limits of the container do not apply.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.9
 * @since 0.14.9
 */
final class ErrorRequest extends HttpServletRequestWrapper {

  private static final Logger LOGGER = LoggerFactory.getLogger(ErrorRequest.class);

  /** Bounds the parameters parsed, including repeated and malformed ones; the others are left out. */
  private static final int MAX_PARAMETERS = 1_000;

  private final Map<String, String[]> parameters;

  private ErrorRequest(HttpServletRequest req) {
    super(req);
    Map<String, String[]> query = parse(req.getQueryString(), getOriginalQuery(req));
    // The parameters of the request must not be read when the container dispatches the error
    this.parameters = req.getDispatcherType() == DispatcherType.ERROR ? query : readParameters(req, query);
  }

  /**
   * Indicates whether the request is being used to render an error.
   */
  static boolean isError(HttpServletRequest req) {
    return req.getAttribute(RequestDispatcher.ERROR_STATUS_CODE) != null;
  }

  /**
   * Returns a view of the request without the parameters of its body if it is being used to render
   * an error; the same request otherwise.
   */
  static HttpServletRequest wrapIfError(HttpServletRequest req) {
    return isError(req) ? new ErrorRequest(req) : req;
  }

  @Override
  public @Nullable String getParameter(String name) {
    String[] values = this.parameters.get(name);
    return values != null ? values[0] : null;
  }

  @Override
  public Map<String, String[]> getParameterMap() {
    return Collections.unmodifiableMap(this.parameters);
  }

  @Override
  public Enumeration<String> getParameterNames() {
    return Collections.enumeration(this.parameters.keySet());
  }

  @Override
  public String @Nullable [] getParameterValues(String name) {
    String[] values = this.parameters.get(name);
    return values != null ? values.clone() : null;
  }

  /**
   * Returns the query string of the request that failed if the location of the error page replaced
   * it with its own; {@code null} otherwise, as it is then the query string of the request.
   */
  private static @Nullable String getOriginalQuery(HttpServletRequest req) {
    Object original = req.getAttribute(RequestDispatcher.FORWARD_QUERY_STRING);
    return original instanceof String && !original.equals(req.getQueryString()) ? (String) original : null;
  }

  /**
   * Returns the parameters of the request that are also in its query string.
   *
   * <p>The values of the query string come before those of the body, so any value beyond the number
   * of values in the query string is left out.
   */
  private static Map<String, String[]> readParameters(HttpServletRequest req, Map<String, String[]> query) {
    if (query.isEmpty()) return query;
    Map<String, String[]> parameters = new LinkedHashMap<>();
    try {
      Map<String, String[]> submitted = req.getParameterMap();
      query.forEach((name, expected) -> {
        String[] values = submitted.get(name);
        String first = req.getParameter(name);
        // Left out if a filter removed it from either
        if (values == null || values.length == 0 || first == null) return;
        String[] kept = Arrays.copyOf(values, Math.min(values.length, expected.length));
        // A filter may only override getParameter: its value is used unless it is the original one
        if (!first.equals(expected[0])) kept[0] = first;
        parameters.put(name, kept);
      });
    } catch (RuntimeException ex) {
      // The exception depends on the container. The query string is not used instead, as it would
      // ignore the changes made by a filter, and the original error must still be rendered.
      LOGGER.debug("Unable to read the parameters of the request that failed", ex);
      return Map.of();
    }
    return parameters;
  }

  private static Map<String, String[]> parse(@Nullable String query, @Nullable String original) {
    Map<String, List<String>> values = new LinkedHashMap<>();
    int remaining = addParameters(values, query, MAX_PARAMETERS);
    addParameters(values, original, remaining);
    Map<String, String[]> parameters = new LinkedHashMap<>();
    values.forEach((name, list) -> parameters.put(name, list.toArray(new String[0])));
    return parameters;
  }

  /**
   * Adds the parameters of the query string, up to the limit.
   *
   * @return the number of parameters that can still be added
   */
  private static int addParameters(Map<String, List<String>> values, @Nullable String query, int limit) {
    if (query == null) return limit;
    int remaining = limit;
    int start = 0;
    while (start < query.length() && remaining > 0) {
      int end = query.indexOf('&', start);
      if (end < 0) end = query.length();
      if (end > start) {
        addParameter(values, query.substring(start, end));
        remaining--;
      }
      start = end + 1;
    }
    return remaining;
  }

  private static void addParameter(Map<String, List<String>> values, String pair) {
    int equals = pair.indexOf('=');
    try {
      String name = URLDecoder.decode(equals < 0 ? pair : pair.substring(0, equals), StandardCharsets.UTF_8);
      String value = equals < 0 ? "" : URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8);
      values.computeIfAbsent(name, n -> new ArrayList<>()).add(value);
    } catch (IllegalArgumentException ex) {
      // Malformed percent escape: left out, as the error must still be rendered
    }
  }

}
