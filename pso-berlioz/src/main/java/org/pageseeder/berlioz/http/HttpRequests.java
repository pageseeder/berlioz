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
package org.pageseeder.berlioz.http;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.ServiceLoader;

import javax.servlet.http.HttpServletRequest;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.BerliozOption;
import org.pageseeder.berlioz.GlobalSettings;

/**
 * Utility methods for working with HTTP servlet requests.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.7
 * @since 0.13.0
 */
public final class HttpRequests {

  private HttpRequests() {}

  private static final String HTTP = "http";
  private static final String HTTPS = "https";

  /**
   * Indicates whether the client accepts GZip compression.
   *
   * @param req The HTTP servlet request.
   *
   * @return <code>true</code> if the 'Accept-Encoding' header contains "gzip";
   *         <code>false</code> otherwise.
   */
  public static boolean acceptsGZipCompression(HttpServletRequest req) {
    String encoding = req.getHeader(HttpHeaders.ACCEPT_ENCODING);
    return HttpAcceptHeader.accepts(encoding, "gzip");
  }

  /**
   * Returns {@code true} only for URLs that are safe to use as redirect targets.
   *
   * <p>A URL is considered safe when it is one of:
   * <ul>
   *   <li>A relative path with no host authority (e.g. {@code /some/path}, {@code ../other})</li>
   *   <li>An absolute {@code http} or {@code https} URL whose host matches the effective request
   *       host, subject to the scheme and port rules below</li>
   *   <li>An absolute {@code http} or {@code https} URL whose host is listed in
   *       {@code berlioz.redirect.allowed-hosts}</li>
   *   <li>An absolute {@code http} or {@code https} URL accepted by a registered
   *       {@link RedirectPolicy}</li>
   * </ul>
   *
   * <p>Any other scheme, such as {@code javascript:}, {@code data:}, {@code ftp:} or a custom
   * application scheme, is rejected, as is an absolute URL without a host.
   *
   * <p>An HTTPS-to-HTTP downgrade is rejected for the request's own host and for the hosts in
   * {@code berlioz.redirect.allowed-hosts}; only a {@link RedirectPolicy} can permit one, for
   * example to send a native application to its loopback redirect URI
   * ({@code http://127.0.0.1:{port}/…}, RFC 8252).
   *
   * <p>Port matching for same-host redirects: the target's port, or its scheme's default port
   * when omitted, must match the request's port, with one exception: an HTTP-to-HTTPS scheme
   * upgrade is always permitted even when the ports differ (e.g. {@code http://host:8080}
   * redirecting to {@code https://host:8443}).
   *
   * <p>By default the effective origin is always {@code req.getServerName()}/
   * {@code getScheme()}/{@code getServerPort()}: {@code X-Forwarded-Host} and
   * {@code X-Forwarded-Proto} are attacker-controllable request headers and are ignored for
   * this decision. When {@link BerliozOption#REDIRECT_TRUST_FORWARDED_HEADERS} is explicitly
   * enabled, the effective origin is derived from those headers instead, for deployments
   * behind a reverse proxy that cannot honour them at the container level — see that option's
   * Javadoc for the trust model and the preferred container-level alternative.
   *
   * <p>Protocol-relative URLs ({@code //host/path}) are treated as absolute, with the scheme
   * of the request. URLs with three or more leading slashes (e.g. {@code ///host/path}) are
   * rejected outright: Java's {@link URI} parser reports no authority for them, but browsers
   * resolve them as a network-path reference to an arbitrary host.
   *
   * <p>This method does not log: callers report the URLs they reject.
   *
   * @param url the redirect URL to validate (may be {@code null})
   * @param req the current request, used to determine the expected origin
   * @return {@code true} if the URL is safe to redirect to
   */
  public static boolean isSafeRedirectURL(@Nullable String url, HttpServletRequest req) {
    if (url == null) return false;
    // Reject CRLF to prevent HTTP response splitting
    if (url.indexOf('\r') >= 0 || url.indexOf('\n') >= 0) return false;
    try {
      URI uri = new URI(url);
      // Relative URL with no authority is safe, unless it starts with two or more
      // slashes: browsers resolve such network-path references as absolute URLs
      // (authority = everything up to the next slash), even though Java's URI
      // parser reports no authority for them when the authority would be empty.
      if (!uri.isAbsolute() && uri.getAuthority() == null) return !url.startsWith("//");
      String requestScheme = effectiveScheme(req).toLowerCase(Locale.ROOT);
      // A protocol-relative URL (//host/path) has the scheme of the request
      String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : requestScheme;
      if (!HTTP.equals(scheme) && !HTTPS.equals(scheme)) return false;
      String targetHost = uri.getHost();
      if (targetHost == null) return false;
      boolean downgrade = HTTP.equals(scheme) && HTTPS.equals(requestScheme);
      if (targetHost.equalsIgnoreCase(effectiveHost(req))) {
        return !downgrade && isSamePortPermitted(scheme, uri.getPort(), requestScheme, req);
      }
      // The allowlist names hosts, not schemes: only a policy can permit a downgrade
      if (downgrade) return isPolicyPermitted(uri, req);
      return isAllowedHost(uri) || isPolicyPermitted(uri, req);
    } catch (URISyntaxException e) {
      return false;
    }
  }

  /**
   * Returns the effective server name for the request.
   *
   * <p>Honours the first value of {@code X-Forwarded-Host} (host part only, port stripped; an
   * IPv6 literal keeps its brackets, as in {@link URI#getHost()}) only when
   * {@link BerliozOption#REDIRECT_TRUST_FORWARDED_HEADERS} is enabled; otherwise always
   * returns {@code req.getServerName()}. See that option's Javadoc for why this is not trusted
   * by default.
   */
  static String effectiveHost(HttpServletRequest req) {
    if (trustForwardedHeaders()) {
      String hostPort = firstForwarded(req, HttpHeaders.X_FORWARDED_HOST);
      if (hostPort != null) {
        int colon = portSeparator(hostPort);
        return colon > 0 ? hostPort.substring(0, colon).strip() : hostPort;
      }
    }
    return req.getServerName();
  }

  /**
   * Returns the effective scheme for the request.
   *
   * <p>Honours the first value of {@code X-Forwarded-Proto} (when it is {@code "http"} or
   * {@code "https"}) only
   * when {@link BerliozOption#REDIRECT_TRUST_FORWARDED_HEADERS} is enabled; otherwise always
   * returns {@code req.getScheme()}.
   */
  static String effectiveScheme(HttpServletRequest req) {
    if (trustForwardedHeaders()) {
      String forwarded = forwardedProto(req);
      if (forwarded != null) return forwarded;
    }
    return req.getScheme();
  }

  /**
   * Returns the effective server port for the request.
   *
   * <p>Only when {@link BerliozOption#REDIRECT_TRUST_FORWARDED_HEADERS} is enabled: if
   * {@code X-Forwarded-Host} or {@code X-Forwarded-Proto} is present, the port is taken from the
   * {@code host:port} part of {@code X-Forwarded-Host} (if supplied), or {@code -1} to indicate
   * "use the scheme default". The port of the server behind the proxy never applies to the
   * forwarded host or scheme. Otherwise always returns {@code req.getServerPort()}.
   */
  static int effectivePort(HttpServletRequest req) {
    if (!trustForwardedHeaders()) return req.getServerPort();
    boolean forwarded = forwardedProto(req) != null || firstForwarded(req, HttpHeaders.X_FORWARDED_HOST) != null;
    return forwarded ? forwardedPort(req) : req.getServerPort();
  }

  /**
   * Returns the base URL of the request: its scheme, host and port, without a path.
   *
   * <p>The port is omitted when it is the default for the scheme. The values are those used to
   * validate redirects: {@code X-Forwarded-Host} and {@code X-Forwarded-Proto} are honoured only
   * when {@link BerliozOption#REDIRECT_TRUST_FORWARDED_HEADERS} is enabled; otherwise the base URL
   * is built from {@code req.getScheme()}, {@code getServerName()} and {@code getServerPort()}.
   *
   * <p>A redirect to the same origin does not need it: a path such as {@code /next} is a valid
   * {@code Location} that the client resolves against the URL it requested.
   *
   * @param req the HTTP servlet request
   * @return the base URL, such as {@code https://example.org} or {@code http://example.org:8080}
   *
   * @since 0.14.7
   */
  public static String baseURL(HttpServletRequest req) {
    String scheme = effectiveScheme(req);
    int port = effectivePort(req);
    String base = scheme + "://" + effectiveHost(req);
    if (port == -1 || port == defaultPort(scheme.toLowerCase(Locale.ROOT))) return base;
    return base + ':' + port;
  }

  /**
   * Returns the port from the {@code host:port} part of {@code X-Forwarded-Host}, or
   * {@code -1} if absent or not parseable (meaning "use the scheme default").
   */
  private static int forwardedPort(HttpServletRequest req) {
    String hostPort = firstForwarded(req, HttpHeaders.X_FORWARDED_HOST);
    if (hostPort == null) return -1;
    int colon = portSeparator(hostPort);
    if (colon <= 0) return -1;
    return parsePort(hostPort.substring(colon + 1).strip());
  }

  /**
   * Returns the first value of {@code X-Forwarded-Proto} if it is {@code "http"} or
   * {@code "https"}, or {@code null}.
   */
  private static @Nullable String forwardedProto(HttpServletRequest req) {
    String proto = firstForwarded(req, HttpHeaders.X_FORWARDED_PROTO);
    return HTTP.equals(proto) || HTTPS.equals(proto) ? proto : null;
  }

  /**
   * Returns the first value of a forwarding header, stripped, or {@code null} if it is absent
   * or blank.
   *
   * <p>Behind chained proxies, each proxy appends the value it received, as in
   * {@code public.example, internal.example}: the first is the one the client used. It can be
   * trusted only because the edge proxy must overwrite the header (see
   * {@link BerliozOption#REDIRECT_TRUST_FORWARDED_HEADERS}).
   */
  private static @Nullable String firstForwarded(HttpServletRequest req, String name) {
    String value = req.getHeader(name);
    if (value == null) return null;
    int comma = value.indexOf(',');
    String first = (comma >= 0 ? value.substring(0, comma) : value).strip();
    return first.isEmpty() ? null : first;
  }

  /**
   * Returns the index of the colon before the port in a stripped {@code host[:port]} value, or
   * {@code -1} if there is no port.
   *
   * <p>An IPv6 literal is bracketed, as in {@code [2001:db8::1]:8443}: only a colon right after
   * the closing bracket starts the port. An unbracketed value with several colons is not a valid
   * host and port, and is treated as a host without a port.
   */
  private static int portSeparator(String hostPort) {
    if (hostPort.startsWith("[")) {
      int colon = hostPort.indexOf(']') + 1;
      return colon > 0 && colon < hostPort.length() && hostPort.charAt(colon) == ':' ? colon : -1;
    }
    int colon = hostPort.indexOf(':');
    return colon == hostPort.lastIndexOf(':') ? colon : -1;
  }

  /**
   * @return {@code true} if {@link BerliozOption#REDIRECT_TRUST_FORWARDED_HEADERS} is enabled.
   */
  private static boolean trustForwardedHeaders() {
    return GlobalSettings.has(BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS);
  }

  // Private helpers -----------------------------------------------------------------------

  /**
   * Returns {@code true} if a same-host redirect to the given scheme and port is permitted.
   *
   * <p>An omitted port is the default port of its scheme. The ports must match, with one
   * exception: an HTTP-to-HTTPS scheme upgrade is always allowed regardless of port.
   */
  private static boolean isSamePortPermitted(String scheme, int port, String requestScheme, HttpServletRequest req) {
    int target = port == -1 ? defaultPort(scheme) : port;
    int requestPort = effectivePort(req);
    int current = requestPort == -1 ? defaultPort(requestScheme) : requestPort;
    if (target == current) return true;
    // Allow HTTP→HTTPS upgrade even when the ports differ
    return HTTPS.equals(scheme) && HTTP.equals(requestScheme);
  }

  /**
   * @return the default port of an {@code http} or {@code https} scheme.
   */
  private static int defaultPort(String scheme) {
    return HTTPS.equals(scheme) ? 443 : 80;
  }

  /**
   * Returns {@code true} if the host of the URI is listed in
   * {@link BerliozOption#REDIRECT_ALLOWED_HOSTS}.
   */
  private static boolean isAllowedHost(URI uri) {
    String host = uri.getHost().toLowerCase(Locale.ROOT);
    String allowedHosts = GlobalSettings.get(BerliozOption.REDIRECT_ALLOWED_HOSTS);
    if (allowedHosts.isEmpty()) return false;
    for (String entry : allowedHosts.split(",")) {
      if (host.equals(entry.strip().toLowerCase(Locale.ROOT))) return true;
    }
    return false;
  }

  /**
   * Returns {@code true} if a registered {@link RedirectPolicy} permits the URI.
   */
  private static boolean isPolicyPermitted(URI uri, HttpServletRequest req) {
    for (RedirectPolicy policy : policies()) {
      if (policy.isPermitted(uri, req)) return true;
    }
    return false;
  }

  private static int parsePort(String portStr) {
    try {
      int port = Integer.parseInt(portStr);
      if (port > 0 && port <= 65535) return port;
    } catch (NumberFormatException ignored) {
      // invalid port string
    }
    return -1;
  }

  /** Returns the cached list of {@link RedirectPolicy} instances from {@link ServiceLoader}. */
  private static List<RedirectPolicy> policies() {
    return PoliciesHolder.INSTANCE;
  }

  private static final class PoliciesHolder {
    static final List<RedirectPolicy> INSTANCE;
    static {
      List<RedirectPolicy> loaded = new ArrayList<>();
      ServiceLoader.load(RedirectPolicy.class).forEach(loaded::add);
      INSTANCE = List.copyOf(loaded);
    }
  }

}
