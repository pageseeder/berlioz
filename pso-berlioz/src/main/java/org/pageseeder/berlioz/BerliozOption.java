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

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.xslt.XsltCacheMode;
import org.pageseeder.berlioz.xslt.XsltErrorSensitivity;

/**
 * An enumerated list of the Berlioz options globally available.
 *
 * <p>Use this class to know which global setting can be used with Berlioz.
 *
 * <p>Each option also carries its metadata: its {@link #type()}, a one-line
 * {@link #description()}, and for deprecated options the version since when it is deprecated
 * and the version in which it will be removed.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.8
 * @since 0.8.4
 */
@SuppressWarnings("java:S1192") // Deprecation versions are per-option metadata, equal by coincidence
public enum BerliozOption {

  /**
   * A boolean global property to indicate whether Berlioz should enable HTTP compression.
   *
   * <p>If set to <code>true</code>, Berlioz will compress the content of the response using Gzip
   * and set the HTTP headers <code>Content-Encoding</code>, <code>Vary</code> and possibly
   * <code>Etag</code> appropriately.
   *
   * <p>Berlioz will not compress the response content if it is not considered compressible or if
   * the client does not accept responses compressed with GZip.
   *
   * <p><b>Security:</b> a response that contains both a secret (such as a CSRF token) and
   * attacker-controlled reflected text can leak information through its compressed length when
   * an attacker can make repeated requests and observe response sizes. Disable compression for
   * an affected Berlioz servlet with its <code>http-compression=false</code> init parameter, or
   * globally with this option. A servlet container or reverse proxy may compress responses
   * independently and must be configured separately.
   *
   * <p>When HTTP compression is enabled and possible, the headers are modified as:
   * <pre>
   *   Vary: Accept-Encoding
   *   Content-Length: <i>[Length of compressed content]</i>
   *   Content-Encoding: gzip
   *   Etag: "<i>[Uncompressed etag]</i>-gzip"
   * </pre>
   *
   * <p>Berlioz considers that the content is compressible if its content type indicates that it
   * is textual.<br>For examples, scripts, CSS stylesheets, XML, and HTML are considered
   * compressible; most images and other media files are not.
   *
   * <h3>Property</h3>
   * <table>
   *   <caption>HTTP compression usage</caption>
   *   <tr><th>Name</th><th>Value</th></tr>
   *   <tr>
   *     <td><code>berlioz.http.compression</code></td>
   *     <td><code>true</code></td>
   *   </tr>
   *  </table>
   *
   * <h3>Recommended values</h3>
   * <table>
   *   <caption>HTTP compression recommended value</caption>
   *   <tr><th>Development</th><th>Production</th></tr>
   *   <tbody><tr><td><code>true</code></td><td><code>true</code></td></tr></tbody>
   * </table>
   * <p>HTTP compression is recommended for both development and production.
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9110#section-8.4">RFC 9110 - 8.4 Content-Encoding</a>
   * @see <a href="https://www.breachattack.com/">BREACH response compression attack</a>
   *
   * @since 0.7.0
   */
  HTTP_COMPRESSION("berlioz.http.compression", Boolean.TRUE,
      "Whether Berlioz compresses responses with gzip when the content and the client allow it"),

  /**
   * A boolean global option to indicate whether HTTP POST requests for which there is no specific
   * service should be processed as a GET request.
   *
   * <p>When this option is set to <code>true</code>, Berlioz will try to match a service using
   * GET if there is no matching service using POST.<br>This option is useful when a service needs
   * to accept both GET and POST requests such as searches.
   *
   * <h3>Property</h3>
   * <table>
   *   <caption>HTTP Get-Via-POST usage</caption>
   *   <tr><th>Name</th><th>Value</th></tr>
   *   <tr>
   *     <td><code>berlioz.http.get-via-post</code></td>
   *     <td><code>false</code></td>
   *   </tr>
   * </table>
   *
   * <h3>Recommended values</h3>
   * <table>
   *   <caption>HTTP Get-Via-POST recommended value</caption>
   *   <tr><th>Development</th><th>Production</th></tr>
   *   <tbody><tr><td><code>false</code></td><td><code>false</code></td></tr></tbody>
   * </table>
   * <p>Since this option goes against REST principles, it is recommended that it remain
   * {@code false} for most applications. It should not be enabled for a Web API.
   * Applications that relied on the old default of {@code true} must now set
   * {@code berlioz.http.get-via-post=true} explicitly.</p>
   *
   * @since 0.8.3
   * @deprecated Since 0.14.0; this option will be removed in 1.0 — POST requests will never
   *             fall back to GET. Applications must declare explicit POST-mapped services.
   */
  @Deprecated(since = "0.14.0", forRemoval = true)
  HTTP_GET_VIA_POST("berlioz.http.get-via-post", Boolean.FALSE,
      "Whether a POST request with no matching POST service is handled by the GET service",
      "0.14.0", "1.0"),

  /**
   * A global option to specify the default cache control to use for cacheable content.
   *
   * <p>This option defines the default value of the <code>Cache-Control</code> HTTP header
   * for cacheable responses when it has not been defined for a service or servlet. By default,
   * shared caches must not store the response, and private caches must revalidate before reuse.
   * A service that serves public content can opt in to shared caching with its own
   * <code>cache-control</code> attribute.
   *
   * <p>For cacheable responses, Berlioz will return the following Headers:
   * <pre>
   *   Expires: <i>[Expiry date 1 year from now]</i>
   *   Cache-Control: [Cache control]
   *   Etag: <i>[Etag for generator]</i>
   * </pre>
   *
   * <p>Note: this option has no effect when the response is not cacheable or when a
   * <code>Cache-Control</code> HTTP header has been defined for the service.
   *
   * <h3>Property</h3>
   * <table>
   *   <caption>HTTP Cache-Control usage</caption>
   *   <tr><th>Name</th><th>Value</th></tr>
   *   <tr>
   *     <td><code>berlioz.http.cache-control</code></td>
   *     <td><code>private, no-cache</code></td>
   *   </tr>
   * </table>
   *
   * <h3>Recommended values</h3>
   * <table>
   *   <caption>HTTP Cache-Control recommended value</caption>
   *   <tr><th>Development</th><th>Production</th></tr>
   *   <tbody><tr><td><code>private, no-cache</code></td><td><code>private, no-cache</code>*</td></tr></tbody>
   * </table>
   * <p>* Public content can opt in to shared caching at the service level. Responses that must
   * not be stored even by a private cache should use <code>no-store</code>.
   *
   * @see <a href="https://www.rfc-editor.org/rfc/rfc9111.html#section-5.2.2">RFC 9111 - Cache-Control response directives</a>
   *
   * @since 0.9.3
   */
  HTTP_CACHE_CONTROL("berlioz.http.cache-control", "private, no-cache",
      "Default Cache-Control header of cacheable responses when the service does not define one"),

  /**
   * A global option to allow server timing information to be returned using the <code>Server-Timing</code>
   * header.
   *
   * @see <a href="https://www.w3.org/TR/server-timing/">W3: Server Timing</a>
   * @see <a href="https://developer.mozilla.org/en-US/docs/Web/HTTP/Headers/Server-Timing">MDN: Server Timing</a>
   *
   * @since 0.11.5
   */
  HTTP_SERVER_TIMING("berlioz.http.server-timing", Boolean.FALSE,
      "Whether timing information is returned in the Server-Timing header"),

  /**
   * A global option to show the Berlioz service in the <code>X-Berlioz-Service</code>
   * header.
   *
   * <p>It was enabled by default in the previous version; from 0.12.6, it is disabled
   * by default.
   *
   * @since 0.12.6
   */
  HTTP_SERVICE_HEADER("berlioz.http.service-header", Boolean.FALSE,
      "Whether the matched Berlioz service is returned in the X-Berlioz-Service header"),

  /**
   * A boolean global option to indicate whether Berlioz should use its own error handler when
   * an error occurs.
   *
   * <p>If set to <code>true</code>, Berlioz renders the error itself, with the stylesheet set by
   * {@link #ERROR_STYLESHEET} or its built-in template. {@link #ERROR_DETAIL} controls how much
   * detail is included.</p>
   *
   * <p>If set to <code>false</code>, Berlioz invokes the <code>sendError</code> method on the
   * response, so that the error is handled by the error pages defined in the Web descriptor
   * (<code>web.xml</code>). Berlioz still renders an error that occurs in an error page it
   * serves.</p>
   *
   * <h3>Property</h3>
   * <table>
   *   <caption>Errors handling usage</caption>
   *   <tr><th>Name</th><th>Value</th></tr>
   *   <tr>
   *     <td><code>berlioz.errors.handle</code></td>
   *     <td><code>true</code></td>
   *   </tr>
   * </table>
   *
   * <h3>Recommended values</h3>
   * <table>
   *   <caption>Errors handling recommended value</caption>
   *   <tr><th>Early development</th><th>Site with its own error page</th></tr>
   *   <tbody><tr><td><code>true</code></td><td><code>false</code></td></tr></tbody>
   * </table>
   * <p>The right value depends on the site. Use <code>true</code> until the site has an error
   * page, with {@link #ERROR_DETAIL} set to <code>full</code> in development to see the cause of
   * the error. Use <code>false</code> once it has one, including in development to see errors as
   * users do.
   *
   * @since 0.8.3
   */
  ERROR_HANDLE("berlioz.errors.handle", Boolean.TRUE,
      "Whether Berlioz renders errors itself, rather than calling sendError for the web application's error pages"),

  /**
   * A boolean global option to indicate whether errors thrown by generators are kept in the
   * output of the service.
   *
   * <p>If set to <code>true</code>, the error is included in the output of the service in place of
   * the content of the generator, and the stylesheet of the service is applied as usual. The
   * response has the status determined by the status rule of the service, but neither
   * {@link #ERROR_HANDLE} nor the error pages of the Web descriptor are used.</p>
   *
   * <p>If set to <code>false</code>, the output of the service is discarded and the error is
   * handled according to {@link #ERROR_HANDLE}.</p>
   *
   * <h3>Property</h3>
   * <table>
   *   <caption>Generator errors usage</caption>
   *   <tr><th>Name</th><th>Value</th></tr>
   *   <tr>
   *     <td><code>berlioz.errors.inline</code></td>
   *     <td><code>true</code></td>
   *   </tr>
   * </table>
   *
   * <h3>Recommended values</h3>
   * <table>
   *   <caption>Generator errors recommended value</caption>
   *   <tr><th>Errors on an error page</th><th>Errors within the page</th></tr>
   *   <tbody><tr><td><code>false</code></td><td><code>true</code></td></tr></tbody>
   * </table>
   * <p>The right value depends on the site. Most sites should use <code>false</code>, so that
   * errors are shown on an error page. Use <code>true</code> to preserve the context of the page,
   * such as its navigation. The stylesheets must then render the error of any generator, otherwise
   * users see an incomplete page without an explanation.
   *
   * <p>The default changes from <code>true</code> to <code>false</code> in 0.15.0.
   * Set this option explicitly to keep the same behavior after upgrading. Berlioz 0.14.10
   * warns at startup and on configuration reload if it is not set.
   *
   * <p>If this option is not set, the value of <code>berlioz.errors.generator-catch</code>, its
   * former name, is used when present.
   *
   * @since 0.14.10
   */
  ERROR_INLINE("berlioz.errors.inline", Boolean.TRUE,
      "Whether errors thrown by generators are kept in the service output, rather than handled as an error response"),

  /**
   * The former name of {@link #ERROR_INLINE}, with the same meaning.
   *
   * <p>The property is ignored when <code>berlioz.errors.inline</code> is set. The global settings
   * return the same value for both options.
   *
   * @since 0.8.3
   * @deprecated Since 0.14.10, use {@link #ERROR_INLINE} instead, with the same value. This option
   *             will be removed in 1.0.
   */
  @Deprecated(since = "0.14.10", forRemoval = true)
  ERROR_GENERATOR_CATCH("berlioz.errors.generator-catch", Boolean.TRUE,
      "Former name of berlioz.errors.inline, used when berlioz.errors.inline is not set",
      "0.14.10", "1.0"),

  /**
   * A string global option to specify a custom XSLT stylesheet for rendering framework-generated
   * error responses.
   *
   * <p>When set, {@link org.pageseeder.berlioz.servlet.ErrorHandlerServlet} will attempt to load
   * the specified stylesheet from the {@code WEB-INF} directory before falling back to the
   * built-in failsafe template. This allows applications to apply their own branding and layout
   * to error pages while retaining Berlioz's standard error XML or RFC 9457 problem XML as the
   * source document.
   *
   * <p>The value must be a path relative to {@code WEB-INF}. For example, a value of
   * {@code xslt/error.xsl} resolves to {@code WEB-INF/xslt/error.xsl}. If the file does not
   * exist or cannot be read, Berlioz logs a warning and falls back to the built-in failsafe
   * template.
   *
   * <p>The fallback chain is:
   * <ol>
   *   <li>Custom stylesheet ({@code WEB-INF/<value>}) — if configured and the file exists</li>
   *   <li>Built-in failsafe classpath template</li>
   *   <li>Raw XML — if neither template can be loaded</li>
   * </ol>
   *
   * <p>The stylesheet receives the same error XML document that the failsafe template receives.
   * It must produce HTML output. If it does not produce output (e.g. the XSLT processor fails),
   * the raw XML is written instead with an appropriate content type.
   *
   * <h3>Property</h3>
   * <table>
   *   <caption>Error stylesheet usage</caption>
   *   <tr><th>Name</th><th>Value</th></tr>
   *   <tr>
   *     <td>{@code berlioz.errors.stylesheet}</td>
   *     <td>{@code ""}<i>(empty — use built-in failsafe)</i></td>
   *   </tr>
   * </table>
   *
   * <h3>Recommended values</h3>
   * <table>
   *   <caption>Error stylesheet recommended value</caption>
   *   <tr><th>Development</th><th>Production</th></tr>
   *   <tbody><tr>
   *     <td>{@code ""}<i>(empty)</i></td>
   *     <td>{@code xslt/error.xsl}<i>(or leave empty)</i></td>
   *   </tr></tbody>
   * </table>
   *
   * @since 0.13.5
   */
  ERROR_STYLESHEET("berlioz.errors.stylesheet", "",
      "Stylesheet under WEB-INF for framework error responses, tried before the built-in fail-safe template"),

  /**
   * A boolean global option to opt in to RFC 9457 Problem Details format for framework-generated
   * error responses.
   *
   * <p>When set to {@code true}, {@link org.pageseeder.berlioz.servlet.ErrorHandlerServlet}
   * emits a {@code <problem>} XML document (aligned with {@code application/problem+xml}) instead
   * of the deprecated non-Problem-Details {@code <error http-class="...">} format. The failsafe
   * XSLT template handles both formats, so existing error rendering continues to work.</p>
   *
   * <p>The non-Problem-Details format is deprecated since 0.14.0. Applications whose XSLT
   * templates consume it can opt back in with {@code berlioz.errors.problem=false} while
   * migrating to the {@code <problem>} format. The older {@code <server-error>} and
   * {@code <client-error>} element names are not restored; both use the unified {@code <error>}
   * element in 0.14.0.</p>
   *
   * <p>This option only affects the XML/HTML error output. Error responses for JSON-configured
   * requests always use {@code application/problem+json} regardless of this setting, since there
   * was never a legacy JSON error representation to opt back into.</p>
   *
   * <h3>Property</h3>
   * <table>
   *   <caption>Problem format usage</caption>
   *   <tr><th>Name</th><th>Value</th></tr>
   *   <tr>
   *     <td>{@code berlioz.errors.problem}</td>
   *     <td>{@code true}</td>
   *   </tr>
   * </table>
   *
   * <h3>Recommended values</h3>
   * <table>
   *   <caption>Problem format recommended value</caption>
   *   <tr><th>Development</th><th>Production</th></tr>
   *   <tbody><tr><td>{@code true}</td><td>{@code true}</td></tr></tbody>
   * </table>
   *
   * @since 0.13.5
   * @deprecated Since 0.14.0; this option will be removed in 1.0 — Problem Details will always
   *             be used. The {@code berlioz.errors.problem=false} escape hatch is only supported
   *             during the 0.14.x migration window.
   */
  @Deprecated(since = "0.14.0", forRemoval = true)
  ERROR_PROBLEM_FORMAT("berlioz.errors.problem", Boolean.TRUE,
      "Whether framework error responses use RFC 9457 Problem Details instead of the legacy error format",
      "0.14.0", "1.0"),

  /**
   * A string global option to control how much diagnostic detail is included in error responses.
   *
   * <p>Three levels are available:
   * <ul>
   *   <li>{@code minimal} — what was written for the client: the status, type, title, detail and
   *       extension members of the problem. Recommended for production.</li>
   *   <li>{@code standard} — what failed: adds the diagnostic members of the problem, and the class,
   *       message and source location of the exception. Not suitable for public sites.</li>
   *   <li>{@code full} — how it failed: adds the stack trace and the causes. Recommended for
   *       development only.</li>
   * </ul>
   *
   * <p>The option also applies to the legacy format, which includes the HTTP request headers and
   * parameters at {@code full}.</p>
   *
   * @see org.pageseeder.berlioz.error.DetailLevel
   *
   * <h3>Property</h3>
   * <table>
   *   <caption>Error detail usage</caption>
   *   <tr><th>Name</th><th>Value</th></tr>
   *   <tr>
   *     <td>{@code berlioz.errors.detail}</td>
   *     <td>{@code minimal}</td>
   *   </tr>
   * </table>
   *
   * <h3>Recommended values</h3>
   * <table>
   *   <caption>Error detail recommended value</caption>
   *   <tr><th>Development</th><th>Production</th></tr>
   *   <tbody><tr><td>{@code full}</td><td>{@code minimal}</td></tr></tbody>
   * </table>
   * <p>The previous default of {@code full} exposed exception metadata and is not safe for
   * production. Set {@code berlioz.errors.detail=full} in development configurations.</p>
   *
   * @since 0.13.5
   */
  ERROR_DETAIL("berlioz.errors.detail", "minimal",
      "Diagnostic detail in framework error responses: minimal, standard or full"),

  /**
   * A boolean global property to indicate whether Berlioz should record the time taken by each content generator
   * and by the transformer.
   *
   * @since 0.9.14
   */
  PROFILE("berlioz.profile", Boolean.FALSE,
      "Whether the time taken by each generator and by the transformer is recorded"),

  /**
   * A string global option to control the caching behavior of XSLT templates.
   *
   * <p>Three modes are available:
   * <ul>
   *   <li><code>no</code> — disable XSLT caching; templates are always recompiled from source.</li>
   *   <li><code>auto</code> — monitor XSLT source files for changes and automatically invalidate
   *       the cache when a change is detected. Recommended for development.</li>
   *   <li><code>manual</code> — only update the cache when explicitly cleared via the
   *       {@code berlioz-reload=xslt} control parameter. Recommended for production.</li>
   * </ul>
   *
   * <p>For backward compatibility, {@code true} is treated as {@code manual} and
   * {@code false} as {@code no}.
   *
   * <h3>Property</h3>
   * <table>
   *   <caption>XSLT cache usage</caption>
   *   <tr><th>Name</th><th>Value</th></tr>
   *   <tr>
   *     <td><code>berlioz.xslt.cache</code></td>
   *     <td><code>manual</code></td>
   *   </tr>
   * </table>
   *
   * <h3>Recommended values</h3>
   * <table>
   *   <caption>XSLT cache recommended value</caption>
   *   <tr><th>Development</th><th>Production</th></tr>
   *   <tbody><tr><td><code>auto</code></td><td><code>manual</code></td></tr></tbody>
   * </table>
   *
   * @see XsltCacheMode
   * @since 0.8.3
   */
  XSLT_CACHE("berlioz.xslt.cache", "manual",
      "XSLT template caching: no, auto (reload changed files) or manual (until an XSLT reload)"),

  /**
   * A string global option controlling which diagnostics reported by the JAXP XSLT
   * {@link javax.xml.transform.ErrorListener} make stylesheet compilation or execution fail.
   *
   * <p>Three sensitivity levels are available:
   * <ul>
   *   <li><code>fatal</code> — only fatal diagnostics fail the operation;</li>
   *   <li><code>error</code> — error and fatal diagnostics fail the operation;</li>
   *   <li><code>warning</code> — every warning, error, or fatal diagnostic fails the operation.</li>
   * </ul>
   *
   * <p>The terminal built-in fail-safe renderer does not use this setting, so it remains available
   * even when warning-level sensitivity is selected.
   *
   * <h3>Property</h3>
   * <table>
   *   <caption>XSLT error sensitivity</caption>
   *   <tr><th>Name</th><th>Value</th></tr>
   *   <tr>
   *     <td><code>berlioz.xslt.sensitivity</code></td>
   *     <td><code>error</code></td>
   *   </tr>
   * </table>
   *
   * @see XsltErrorSensitivity
   * @since 0.14.0
   */
  XSLT_SENSITIVITY("berlioz.xslt.sensitivity", "error",
      "XSLT diagnostics that make compilation or execution fail: fatal, error or warning"),

  /**
   * Indicates the version of the XML header format berlioz should use.
   *
   * <h3>Property</h3>
   * <table>
   *   <caption>XML header version usage</caption>
   *   <tr><th>Name</th><th>Value</th></tr>
   *   <tr>
   *     <td><code>berlioz.xml.header.version</code></td>
   *     <td><code>"1.0"</code></td>
   *   </tr>
   * </table>
   *
   * <h3>Recommended values</h3>
   * <table>
   *   <caption>XML header version recommended value</caption>
   *   <tr><th>Development</th><th>Production</th></tr>
   *   <tbody><tr><td><code>1.0</code></td><td><code>1.0</code></td></tr></tbody>
   * </table>
   * <p>The legacy {@code "0.9"} header emits compatibility elements ({@code <group>},
   * {@code <service>}, {@code <path-info>}, {@code <host>}, {@code <port>}, {@code <url>},
   * {@code <query-string>}) that are absent in {@code "1.0"}. Applications whose XSLT templates
   * depend on those elements must migrate or set {@code berlioz.xml.header.version=0.9}
   * temporarily.</p>
   *
   * @since 0.9.26
   * @deprecated Since 0.14.0; this option will be removed in 1.0 — the 1.0 header format will
   *             always be used. The {@code berlioz.xml.header.version=0.9} escape hatch is only
   *             supported during the 0.14.x migration window.
   */
  @Deprecated(since = "0.14.0", forRemoval = true)
  XML_HEADER_VERSION("berlioz.xml.header.version", "1.0",
      "Version of the XML header format",
      "0.14.0", "1.0"),

  /**
   * A boolean global option to indicate whether to tolerate warnings or throw an error when they
   * are found in Berlioz XML files.
   *
   * <h3>Property</h3>
   * <table>
   *   <caption>XML strict parsing usage</caption>
   *   <tr><th>Name</th><th>Value</th></tr>
   *   <tr>
   *     <td><code>berlioz.xml.parse-strict</code></td>
   *     <td><code>true</code></td>
   *   </tr>
   * </table>
   *
   * <h3>Recommended values</h3>
   * <table>
   *   <caption>XML strict parsing recommended value</caption>
   *   <tr><th>Development</th><th>Production</th></tr>
   *   <tbody><tr><td><code>true</code></td><td><code>false</code></td></tr></tbody>
   * </table>
   * <p>It is generally preferable to use the strict mode during development so that all potential
   * configuration issues are resolved early; it is generally not necessary to enable this option
   * in production.</p>
   *
   * @since 0.8.3
   */
  @Beta
  XML_PARSE_STRICT("berlioz.xml.parse-strict", Boolean.FALSE,
      "Whether a warning when parsing Berlioz XML files is reported as an error"),

  /**
   * A string global option specifying the shared secret used by the key channel to authorize
   * Berlioz control parameters (e.g. {@code berlioz-reload}).
   *
   * <p>Independent of {@link #CONTROL_NETWORK}: whenever this is non-empty, a request carrying a
   * matching {@code Authorization: Berlioz <key>} request header is authorized, regardless of
   * {@code berlioz.control.network}. Empty (the default) means this channel is inert — it never
   * authorizes, not even a request whose header happens to be empty or absent. The
   * {@code berlioz-control} query parameter is not read for this purpose (query parameters and
   * URLs are more likely to be logged by servers and proxies along the way).
   *
   * <p>Typical usage: this is the channel expected for programmatic access against real,
   * non-dev deployments, as opposed to {@link #CONTROL_NETWORK}'s dev-convenience role.
   *
   * <h3>Property</h3>
   * <table>
   *   <caption>Control key property</caption>
   *   <tr><th>Name</th><th>Value</th></tr>
   *   <tr>
   *     <td><code>berlioz.control.key</code></td>
   *     <td><code>""</code><i>(Empty string)</i></td>
   *   </tr>
   * </table>
   *
   * <h3>Recommended values</h3>
   * <table>
   *   <caption>Control key recommended value</caption>
   *   <tr><th>Development</th><th>Production</th></tr>
   *   <tbody><tr><td><code>dev</code><i>(or any simple key)</i></td><td><code>[a strong secret string]</code></td></tr></tbody>
   * </table>
   * <p>For development, set a simple key such as {@code dev}. In production, use a strong secret
   * string (for example, {@code 'd131dd02c5e6eec4693d96dacd436c91'}).</p>
   *
   * @see #CONTROL_NETWORK
   * @since 0.8.3
   */
  CONTROL_KEY("berlioz.control.key", "",
      "Shared secret authorizing control parameters with an 'Authorization: Berlioz <key>' header"),

  /**
   * A string global option describing what network position a direct HTTP caller must originate
   * from to be allowed to invoke Berlioz control parameters ({@code berlioz-reload},
   * {@code berlioz-profile}).
   *
   * <p>This is re-evaluated independently on every request — there is no session or persisted
   * state, so being granted access on one request confers no standing for the next.
   *
   * <p>Independent of {@link #CONTROL_KEY} (the key channel) and the fixed, always-checked
   * delegated request-attribute channel documented on
   * {@link org.pageseeder.berlioz.security.ControlAuthorization#CONTROL_AUTHORIZED_ATTRIBUTE}. Any one of
   * the three being satisfied authorizes the request.
   *
   * <p>Three values are available:
   * <ul>
   *   <li>{@code off} (default) — the network channel never grants access; control parameters can
   *       never be authorized this way. Only the key or delegated channels can authorize them.
   *       This is the safe default and requires zero configuration.</li>
   *   <li>{@code loopback} — grants access when {@code req.getRemoteAddr()} is a loopback address
   *       ({@code 127.0.0.1} or {@code ::1}).</li>
   *   <li>{@code lan} — grants access when {@code req.getRemoteAddr()} is loopback or a
   *       private/site-local address, using {@link java.net.InetAddress#isSiteLocalAddress()}
   *       (RFC 1918 ranges for IPv4). <b>Known limitation:</b> this does not recognize IPv6 ULA
   *       ({@code fc00::/7}) — a JDK quirk, since that method predates ULA and targets the
   *       deprecated IPv6 site-local concept instead.</li>
   * </ul>
   *
   * <p>Unrecognized values are treated as {@code off} (fail closed).
   *
   * <p>Typical usage: this is a dev/local convenience (e.g. {@code loopback} while developing
   * against a local server), not intended for production use — see the reverse-proxy caveat below.
   *
   * <p><b>Reverse-proxy caveat:</b> {@code req.getRemoteAddr()} cannot be forged by a remote
   * attacker for a normal HTTP request — it reflects the actual TCP peer. But when a reverse
   * proxy fronts the app — especially one running on the same host as the servlet container, a
   * common production shape — {@code getRemoteAddr()} is the <i>proxy's</i> address for every
   * request, including external attackers' requests. {@code loopback} and {@code lan} are
   * dev-convenience settings, not production security settings, and must never be enabled on a
   * deployment where a same-host or otherwise untrusted-boundary reverse proxy is in front.
   * Selecting {@code loopback} or {@code lan} is reported in the <i>Config</i> section of the
   * startup console.
   *
   * <p><b>Forwarding headers safety net:</b> as a mistake-catcher for exactly the case above
   * (a {@code loopback}/{@code lan} config left on by accident in staging/production), {@code
   * req.getRemoteAddr()} alone is not enough: every address listed in the {@code X-Forwarded-For},
   * {@code Forwarded} ({@code for=}) and {@code X-Real-IP} headers must <i>also</i> match
   * {@code network} for the request to be authorized — this only ever tightens the check (it can
   * turn an authorization into a denial, never the reverse), so it is safe to leave on
   * unconditionally. A local development proxy still works, since its loopback hops match. It
   * catches proxies that forward the caller's address, which many managed load balancers (e.g.
   * cloud ALBs/CDNs) do unconditionally. It does <b>not</b> catch a proxy that forwards none of
   * these headers — a common default (e.g. a bare {@code proxy_pass} with no explicit header
   * configuration) that is indistinguishable from no proxy being present. The reverse-proxy caveat
   * above still stands regardless of this safety net.
   *
   * <h3>Property</h3>
   * <table>
   *   <caption>Control network property</caption>
   *   <tr><th>Name</th><th>Value</th></tr>
   *   <tr>
   *     <td><code>berlioz.control.network</code></td>
   *     <td><code>"off"</code></td>
   *   </tr>
   * </table>
   *
   * <h3>Recommended values</h3>
   * <table>
   *   <caption>Control network recommended value</caption>
   *   <tr><th>Development</th><th>Production</th></tr>
   *   <tbody><tr><td><code>loopback</code><i>(or rely on {@link #CONTROL_KEY} instead)</i></td><td><code>off</code><i>(rely on {@link #CONTROL_KEY} instead)</i></td></tr></tbody>
   * </table>
   *
   * @see #CONTROL_KEY
   * @see org.pageseeder.berlioz.security.ControlNetwork
   * @since 0.14.0
   */
  CONTROL_NETWORK("berlioz.control.network", "off",
      "Network position from which control parameters are authorized without a key: off, loopback or lan"),

  /**
   * A string global option to specify the name of the HTTP request attribute for the nonce.
   *
   * <p>This option has no effect unless <code>berlioz.nonce.enable</code> is also set to
   * true.</p>
   *
   * <p>Berlioz first tries to retrieve the nonce from the attribute. If it does not exist,
   * Berlioz generates a nonce and saves it in the request attribute.</p>
   *
   * <p>If the value is empty, the nonce is not stored in an attribute, it is generated by Berlioz
   * only returned in the response.
   *
   * <h3>Property</h3>
   * <table>
   *   <caption>Nonce attribute property</caption>
   *   <tr><th>Name</th><th>Value</th></tr>
   *   <tr>
   *     <td><code>berlioz.nonce.attribute</code></td>
   *     <td><code>"berlioz-nonce"</code></td>
   *   </tr>
   * </table>
   *
   * @since 0.12.5
   */
  NONCE_ATTRIBUTE("berlioz.nonce.attribute", "berlioz-nonce",
      "Request attribute holding the nonce; Berlioz generates one if it is not set"),

  /**
   * A boolean global option to specify whether Berlioz should include a nonce in
   * the XML header.
   *
   * <p>If enabled, the nonce is always included in the response.
   *
   * <h3>Property</h3>
   * <table>
   *   <caption>Control key usage</caption>
   *   <tr><th>Name</th><th>Value</th></tr>
   *   <tr>
   *     <td><code>berlioz.nonce.attribute</code></td>
   *     <td><code>"berlioz-nonce"</code></td>
   *   </tr>
   * </table>
   *
   * <h3>Recommended values</h3>
   *
   * @since 0.12.5
   */
  NONCE_ENABLE("berlioz.nonce.enable", Boolean.FALSE,
      "Whether a nonce is included in the XML header"),

  /**
   * A string global option specifying a comma-separated list of external host names that are
   * permitted as redirect targets, in addition to the application's own host.
   *
   * <p>By default no external hosts are allowed. Add entries here for domains the application
   * may legitimately redirect to, such as an external identity provider or a partner site.
   *
   * <p>A listed host is permitted over {@code http} or {@code https}, except for an
   * HTTPS-to-HTTP downgrade, which only a {@link org.pageseeder.berlioz.http.RedirectPolicy} can
   * permit. Other schemes are never permitted.
   *
   * <h3>Property</h3>
   * <table>
   *   <caption>Redirect allowed hosts usage</caption>
   *   <tr><th>Name</th><th>Value</th></tr>
   *   <tr>
   *     <td><code>berlioz.redirect.allowed-hosts</code></td>
   *     <td><code>""</code><i>(Empty — no external hosts allowed)</i></td>
   *   </tr>
   * </table>
   *
   * <p>Example: {@code berlioz.redirect.allowed-hosts=auth.example.com,partner.example.org}
   *
   * <p>For dynamic allowlists (e.g. OAuth clients loaded at runtime) implement
   * {@link org.pageseeder.berlioz.http.RedirectPolicy} and register it via
   * {@link java.util.ServiceLoader}.
   *
   * @since 0.13.2
   */
  REDIRECT_ALLOWED_HOSTS("berlioz.redirect.allowed-hosts", "",
      "Comma-separated external hosts allowed as redirect targets"),

  /**
   * A boolean global option controlling whether {@code X-Forwarded-Host} and
   * {@code X-Forwarded-Proto} are trusted to determine the effective request origin used by the
   * same-host check in
   * {@link org.pageseeder.berlioz.http.HttpRequests#isSafeRedirectURL(String, javax.servlet.http.HttpServletRequest)}.
   *
   * <p>Defaults to {@code false}: these headers are <b>ignored</b> for this decision, and the
   * effective host/scheme/port are always taken from {@code req.getServerName()},
   * {@code req.getScheme()} and {@code req.getServerPort()}. This is the safe default and
   * requires zero configuration.
   *
   * <p><b>Why this defaults to off:</b> {@code X-Forwarded-Host} is ordinary request header
   * content — any direct caller can set it, not only a trusted reverse proxy. The same-host
   * branch of {@code isSafeRedirectURL} is deliberately permissive (it does not consult
   * {@link #REDIRECT_ALLOWED_HOSTS} or any {@link org.pageseeder.berlioz.http.RedirectPolicy}),
   * so trusting an unauthenticated header for it would let any caller nominate an arbitrary
   * external host as "the current host" and bypass the external-host allowlist entirely —
   * whether by reaching the backend directly (bypassing the real proxy) or through a proxy
   * that forwards the header unchanged instead of overwriting it (a common misconfiguration,
   * e.g. a bare {@code proxy_pass} with no explicit {@code X-Forwarded-Host} directive).
   *
   * <p><b>Preferred alternative — fix this at the proxy/container boundary:</b> a deployment
   * genuinely behind a reverse proxy should configure the servlet container's own
   * forwarded-header support (for example Jetty's {@code ForwardedRequestCustomizer} or
   * Tomcat's {@code RemoteIpValve}/{@code RemoteIpFilter}), restricted to the proxy's own
   * address. Those mechanisms are purpose-built for this and only honour the header from a
   * configured trusted peer; once enabled, {@code req.getServerName()}/{@code getScheme()}/
   * {@code getServerPort()} already reflect the true public origin, and Berlioz needs no
   * special-casing at all.
   *
   * <p>Set this option to {@code true} only when forwarded headers cannot be handled at the
   * container level and the deployment has independently verified that every path reaching
   * this application — direct and proxied — only ever carries a forwarded-host value supplied
   * by a trusted proxy (i.e. the application is never reachable without going through it, and
   * that proxy always overwrites rather than passes through client-supplied values for these
   * headers).
   *
   * <p>When a header holds a comma-separated list, as when chained proxies each append the
   * value they received, only the first value is used: the one set by the edge proxy.
   *
   * <h3>Property</h3>
   * <table>
   *   <caption>Redirect trust forwarded headers usage</caption>
   *   <tr><th>Name</th><th>Value</th></tr>
   *   <tr>
   *     <td><code>berlioz.redirect.trust-forwarded-headers</code></td>
   *     <td><code>false</code></td>
   *   </tr>
   * </table>
   *
   * @see #REDIRECT_ALLOWED_HOSTS
   * @since 0.14.3
   */
  @Beta
  REDIRECT_TRUST_FORWARDED_HEADERS("berlioz.redirect.trust-forwarded-headers", Boolean.FALSE,
      "Whether X-Forwarded-Host and X-Forwarded-Proto are trusted for the same-host redirect check");

  /**
   * The former name of {@link #ERROR_HANDLE}, for the same property.
   *
   * @deprecated Since 0.14.10, use {@link #ERROR_HANDLE} instead. This alias will be removed in 1.0.
   */
  @Deprecated(since = "0.14.10", forRemoval = true)
  public static final BerliozOption ERROR_HANDLER = ERROR_HANDLE;

  /**
   * The type of value an option takes.
   *
   * @since 0.14.5
   */
  public enum Type {

    /** The value is {@code true} or {@code false}. */
    BOOLEAN,

    /** The value is a string, possibly restricted to a set of values. */
    STRING

  }

  /**
   * The name of the property in the global settings.
   */
  private final String property;

  /**
   * The default value for the property.
   */
  private final Object defaultValue;

  /**
   * A one-line description of the option.
   */
  private final String description;

  /**
   * The version since when the option is deprecated, if any.
   */
  private final @Nullable String deprecatedSince;

  /**
   * The version in which the option will be removed, if any.
   */
  private final @Nullable String removal;

  /**
   * Creates a new berlioz option.
   *
   * @param property    The name of the property in the global settings.
   * @param defaultTo   The default value for this option.
   * @param description A one-line description of the option.
   */
  BerliozOption(String property, Object defaultTo, String description) {
    this(property, defaultTo, description, null, null);
  }

  /**
   * Creates a new berlioz option.
   *
   * @param property        The name of the property in the global settings.
   * @param defaultTo       The default value for this option.
   * @param description     A one-line description of the option.
   * @param deprecatedSince The version since when the option is deprecated, if any.
   * @param removal         The version in which the option will be removed, if any.
   */
  BerliozOption(String property, Object defaultTo, String description,
      @Nullable String deprecatedSince, @Nullable String removal) {
    this.property = property;
    this.defaultValue = defaultTo;
    this.description = description;
    this.deprecatedSince = deprecatedSince;
    this.removal = removal;
  }

  /**
   * Returns a string representation of this error code.
   *
   * @return The property in the global settings.
   */
  public String property() {
    return this.property;
  }

  /**
   * The value this property defaults to.
   *
   * @return The property in the global settings.
   */
  public Object defaultTo() {
    return this.defaultValue;
  }

  /**
   * Indicates whether the type of this property is boolean.
   *
   * <p>Implementation note: this is based on the class of the default value.
   *
   * @return <code>true</code> if this property is of type boolean;
   *         <code>false</code> otherwise.
   */
  public boolean isBoolean() {
    return this.defaultValue.getClass() == Boolean.class;
  }

  /**
   * Returns the type of value this option takes.
   *
   * @return {@link Type#BOOLEAN} for boolean options; {@link Type#STRING} otherwise.
   *
   * @since 0.14.5
   */
  public Type type() {
    return isBoolean() ? Type.BOOLEAN : Type.STRING;
  }

  /**
   * Returns a one-line plain-text description of this option, suitable for display.
   *
   * @return The description of this option.
   *
   * @since 0.14.5
   */
  public String description() {
    return this.description;
  }

  /**
   * Indicates whether this option is deprecated.
   *
   * @return <code>true</code> if this option is deprecated; <code>false</code> otherwise.
   *
   * @since 0.14.5
   */
  public boolean isDeprecated() {
    return this.deprecatedSince != null;
  }

  /**
   * Returns the Berlioz version since when this option is deprecated.
   *
   * @return The version (for example {@code "0.14.0"}), or {@code null} if it is not deprecated.
   *
   * @since 0.14.5
   */
  public @Nullable String deprecatedSince() {
    return this.deprecatedSince;
  }

  /**
   * Returns the Berlioz version in which this option will be removed.
   *
   * @return The version (for example {@code "1.0"}), or {@code null} if no removal is planned.
   *
   * @since 0.14.5
   */
  public @Nullable String removal() {
    return this.removal;
  }

  /**
   * Returns the same as the <code>property()</code> method.
   * {@inheritDoc}
   */
  @Override
  public final String toString() {
    return this.property;
  }
}
