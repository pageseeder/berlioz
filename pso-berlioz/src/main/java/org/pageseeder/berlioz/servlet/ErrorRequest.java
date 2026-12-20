package org.pageseeder.berlioz.servlet;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.RequestDispatcher;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletRequestWrapper;

import org.jspecify.annotations.Nullable;

/**
 * The request that failed, as seen while its error is rendered: it exposes only the parameters of
 * the query string.
 *
 * <p>Reading the parameters of a request makes the container read its form body. The body of a
 * request that failed may not be readable, such as when the client still waits for
 * {@code 100 Continue} or when the form is over the size limit of the container, and the container
 * would then replace the status of the original error.
 *
 * <p>The parameters are therefore always parsed from the query string, and those of the wrapped
 * request are never read, whether Berlioz or the container handles the error.
 *
 * <p>A filter that sanitizes parameters must also sanitize the value returned by
 * {@link HttpServletRequest#getQueryString()} and the {@link RequestDispatcher#FORWARD_QUERY_STRING}
 * attribute when present. Merging filtered request parameters could expose form fields because the
 * Servlet API does not distinguish them from query parameters. See {@code docs/decisions/0021}.
 *
 * <p>When the location of the error page has its own query string, its parameters come first,
 * followed by those of the request that failed, the order used by servlet containers.
 *
 * <p>Decoding skips parameters with malformed percent escapes and replaces invalid UTF-8 byte
 * sequences with the Unicode replacement character. Only the first 1,000 parameters across both
 * query strings are considered, including repeated and malformed ones.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.9
 * @since 0.14.9
 */
final class ErrorRequest extends HttpServletRequestWrapper {

  /** Bounds the parameters parsed, including repeated and malformed ones; the others are left out. */
  private static final int MAX_PARAMETERS = 1_000;

  private final Map<String, String[]> parameters;

  private ErrorRequest(HttpServletRequest req) {
    super(req);
    this.parameters = parse(req.getQueryString(), getOriginalQuery(req));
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
   * Returns the original query string if present and different from the current one,
   * or {@code null} otherwise.
   */
  private static @Nullable String getOriginalQuery(HttpServletRequest req) {
    Object original = req.getAttribute(RequestDispatcher.FORWARD_QUERY_STRING);
    return original instanceof String && !original.equals(req.getQueryString()) ? (String) original : null;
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
