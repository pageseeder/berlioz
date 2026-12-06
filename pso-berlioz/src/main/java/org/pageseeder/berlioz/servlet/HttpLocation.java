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

import java.io.Serializable;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.servlet.http.HttpServletRequest;

import org.pageseeder.berlioz.BerliozOption;
import org.pageseeder.berlioz.GlobalSettings;
import org.pageseeder.berlioz.content.Location;
import org.pageseeder.berlioz.content.PathInfo;
import org.pageseeder.berlioz.http.HttpHeaders;
import org.pageseeder.berlioz.http.HttpRequests;
import org.pageseeder.berlioz.xml.XmlWriter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Capture details about the location of a resource.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.7
 * @since 0.9.13
 */
public final class HttpLocation implements Location, Serializable {

  /**
   * As per requirement for <code>Serializable</code>.
   */
  private static final long serialVersionUID = -7167736932510978113L;

  private static final Logger LOGGER = LoggerFactory.getLogger(HttpLocation.class);

  /**
   * Whether {@link #toBaseURL(HttpServletRequest)} has warned that it ignored
   * {@code X-Forwarded-Proto}: it warns once, not on every request.
   */
  static final AtomicBoolean FORWARDED_PROTO_WARNED = new AtomicBoolean();

  /**
   * The default port number for HTTP.
   */
  private static final int DEFAULT_PORT_HTTP = 80;

  /**
   * The default port number for HTTP.
   */
  private static final int DEFAULT_PORT_HTTPS = 443;

  /** The scheme "http" or "https" */
  private final String scheme;

  /** The host */
  private final String host;

  /** The port */
  private final int port;

  /** The path */
  private final String path;

  /** The query path */
  private final String query;

  /** The path info */
  private final HttpPathInfo info;

  /**
   * Create a new location instance from the specified request.
   *
   * @param req The HTTP servlet request.
   */
  private HttpLocation(HttpServletRequest req) {
    this.scheme = req.getScheme();
    this.host = req.getServerName();
    this.port = req.getServerPort();
    this.path = req.getRequestURI();
    String queryString = req.getQueryString();
    this.query = queryString != null? queryString : "";
    this.info = new HttpPathInfo(req);
  }

  @Override
  public String scheme() {
    return this.scheme;
  }

  @Override
  public String host() {
    return this.host;
  }

  @Override
  public int port() {
    return this.port;
  }

  @Override
  public String path() {
    return this.path;
  }

  @Override
  public String query() {
    return this.query;
  }

  @Override
  public PathInfo info() {
    return this.info;
  }

  @Override
  public XmlWriter toXml(XmlWriter xml) {
    xml.openElement("location");
    xml.attribute("scheme", this.scheme);
    xml.attribute("host", this.host);
    xml.attribute("port", this.port);
    xml.attribute("path", this.path);
    xml.attribute("query", this.query);
    StringBuilder url = new StringBuilder();
    url.append(this.scheme).append("://").append(this.host);
    if (!isDefaultPort(this.scheme, this.port)) {
      url.append(':').append(this.port);
    }
    // Include the base (without the path or query)
    xml.attribute("base", url.toString());
    url.append(this.path);
    if (!this.query.isEmpty()) {
      url.append('?').append(this.query);
    }
    xml.text(url.toString());
    xml.closeElement();
    return xml;
  }

  /**
   * Build a new instance from the specified servlet request.
   *
   * @param req The servlet request to use.
   *
   * @return a new instance.
   */
  public static HttpLocation build(HttpServletRequest req) {
    return new HttpLocation(req);
  }

  /**
   * Returns the base URL as a string builder.
   *
   * <p>Same as {@link HttpRequests#baseURL(HttpServletRequest)}: {@code X-Forwarded-Host} and
   * {@code X-Forwarded-Proto} are honoured only when
   * {@link org.pageseeder.berlioz.BerliozOption#REDIRECT_TRUST_FORWARDED_HEADERS} is enabled.
   *
   * <p>The port number is only included if required.
   *
   * <p>Up to 0.14.6, it always honoured {@code X-Forwarded-Proto}. The first time it ignores
   * that header, it logs a warning, as the base URL may then have the scheme used between the
   * proxy and the server rather than the one used by the client (see ADR 0018 in
   * {@code docs/decisions}).
   *
   * @param req the HTTP servlet request to use to build the base URL
   * @return the corresponding base url
   *
   * @deprecated Use {@link HttpRequests#baseURL(HttpServletRequest)}, or a path such as
   *   {@code /next} for a redirect to the same origin; to be removed in 1.0.
   */
  @Deprecated(since = "0.14.7", forRemoval = true)
  public static StringBuilder toBaseURL(HttpServletRequest req) {
    warnIfForwardedProtoIgnored(req);
    return new StringBuilder(HttpRequests.baseURL(req));
  }

  /**
   * Logs a warning, once, if the request carries {@code X-Forwarded-Proto} and
   * {@link BerliozOption#REDIRECT_TRUST_FORWARDED_HEADERS} is disabled. The value of the header
   * comes from the client and is not logged.
   *
   * @return {@code true} if the warning was logged by this call
   */
  static boolean warnIfForwardedProtoIgnored(HttpServletRequest req) {
    if (req.getHeader(HttpHeaders.X_FORWARDED_PROTO) == null) return false;
    if (GlobalSettings.has(BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS)) return false;
    if (!FORWARDED_PROTO_WARNED.compareAndSet(false, true)) return false;
    LOGGER.warn("HttpLocation.toBaseURL ignores X-Forwarded-Proto since 0.14.7, so the base URL uses the scheme of"
        + " the request received by the server. Behind a proxy that terminates TLS, configure forwarded headers"
        + " in the servlet container, or set {}=true if every request passes through a proxy that overwrites them."
        + " This warning is logged once.", BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS.property());
    return true;
  }

  /**
   * Indicates whether the default port is used for the specified scheme.
   *
   * <p>The port is considered to be the default for the scheme used if it is:
   * <ul>
   *   <li>less than 0</li>
   *   <li>equal to 80 for "http"</li>
   *   <li>equal to 443 for "https"</li>
   * </ul>
   *
   * @param scheme The scheme ("http" or "http")
   * @param port   the port number
   *
   * @return <code>true</code> if a default port is used;
   *         <code>false</code> otherwise.
   */
  private static boolean isDefaultPort(String scheme, int port) {
    if (port < 0) return true;
    return (DEFAULT_PORT_HTTP == port  && "http".equals(scheme))
        || (DEFAULT_PORT_HTTPS == port && "https".equals(scheme));
  }
}
