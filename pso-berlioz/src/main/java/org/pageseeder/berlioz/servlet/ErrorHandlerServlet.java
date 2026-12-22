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

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.net.MalformedURLException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Paths;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

import javax.servlet.RequestDispatcher;
import javax.servlet.ServletConfig;
import javax.servlet.ServletContext;
import javax.servlet.ServletException;
import javax.servlet.ServletOutputStream;
import javax.servlet.ServletRegistration;
import javax.servlet.ServletRequest;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.BerliozException;
import org.pageseeder.berlioz.BerliozOption;
import org.pageseeder.berlioz.ErrorID;
import org.pageseeder.berlioz.GlobalSettings;
import org.pageseeder.berlioz.error.DetailLevel;
import org.pageseeder.berlioz.error.ExceptionDetail;
import org.pageseeder.berlioz.error.HttpException;
import org.pageseeder.berlioz.error.LegacyError;
import org.pageseeder.berlioz.error.ProblemDetails;
import org.pageseeder.berlioz.error.Problems;
import org.pageseeder.berlioz.http.ContentType;
import org.pageseeder.berlioz.http.HttpHeaders;
import org.pageseeder.berlioz.http.HttpResponses;
import org.pageseeder.berlioz.json.Json;
import org.pageseeder.berlioz.util.SafeStrings;
import org.pageseeder.berlioz.xml.Xml;
import org.pageseeder.berlioz.xml.XmlStringBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.pageseeder.berlioz.xslt.XsltTransformException;

/**
 * Servlet used to handle errors for a uniform response.
 *
 * <p>This servlet intercepts errors forwarded by the servlet container via the
 * {@code <error-page>} mechanism and renders them as either an RFC 9457
 * {@code <problem>} XML document (default since 0.14.0) or the legacy Berlioz
 * {@code <error>} XML format (opt-in via {@code berlioz.errors.problem=false}).
 *
 * <p>The expected response format (JSON, HTML or raw XML) is resolved from the
 * {@link #BERLIOZ_ERROR_MEDIA_TYPE} request attribute set by {@link BerliozServlet} when
 * available, then from the originating Berlioz servlet registration, and finally from the
 * request URL's extension. JSON-expecting requests always receive
 * {@code application/problem+json}; XML expectations and {@code .xml}/{@code .src} requests
 * receive raw XML. Other requests receive an HTML error page transformed by a custom
 * {@link BerliozOption#ERROR_STYLESHEET} or the built-in failsafe template. Common static asset
 * errors are answered with an empty body and the original status code.
 *
 * <p>This servlet should be configured as:
 *
 * <pre>{@code
 * <!-- Handler for errors (this servlet does not need to be mapped to anything) -->
 * <servlet>
 *   <servlet-name>ErrorHandlerServlet</servlet-name>
 *   <servlet-class>org.pageseeder.berlioz.servlet.ErrorHandlerServlet</servlet-class>
 *   <load-on-startup>2</load-on-startup>
 * </servlet>
 * }</pre>
 *
 * @author Christophe Lauret
 * @version 0.14.10
 * @since 0.6
 */
public final class ErrorHandlerServlet extends HttpServlet {

  /**
   * As per requirement for the Serializable interface.
   */
  private static final long serialVersionUID = -2993007522046978323L;

  /**
   * Displays debug information.
   */
  private static final Logger LOGGER = LoggerFactory.getLogger(ErrorHandlerServlet.class);

  // Attributes set for error handlers.
  // ---------------------------------------------------------------------------------------------

  /**
   * Exception thrown (Exception).
   *
   * @deprecated Use {@link RequestDispatcher#ERROR_EXCEPTION} instead; this duplicates the
   *             standard servlet API constant.
   */
  @Deprecated(since = "0.14.0", forRemoval = true)
  public static final String ERROR_EXCEPTION = RequestDispatcher.ERROR_EXCEPTION;

  /**
   * Class of exception thrown (Class).
   *
   * @deprecated Use {@link RequestDispatcher#ERROR_EXCEPTION_TYPE} instead; this duplicates the
   *             standard servlet API constant.
   */
  @Deprecated(since = "0.14.0", forRemoval = true)
  public static final String ERROR_EXCEPTION_TYPE = RequestDispatcher.ERROR_EXCEPTION_TYPE;

  /**
   * Any attached message (String).
   *
   * @deprecated Use {@link RequestDispatcher#ERROR_MESSAGE} instead; this duplicates the
   *             standard servlet API constant.
   */
  @Deprecated(since = "0.14.0", forRemoval = true)
  public static final String ERROR_MESSAGE = RequestDispatcher.ERROR_MESSAGE;

  /**
   * The offending request URI (String).
   *
   * @deprecated Use {@link RequestDispatcher#ERROR_REQUEST_URI} instead; this duplicates the
   *             standard servlet API constant.
   */
  @Deprecated(since = "0.14.0", forRemoval = true)
  public static final String ERROR_REQUEST_URI = RequestDispatcher.ERROR_REQUEST_URI;

  /**
   * The name of the offending servlet (String).
   *
   * @deprecated Use {@link RequestDispatcher#ERROR_SERVLET_NAME} instead; this duplicates the
   *             standard servlet API constant.
   */
  @Deprecated(since = "0.14.0", forRemoval = true)
  public static final String ERROR_SERVLET_NAME = RequestDispatcher.ERROR_SERVLET_NAME;

  /**
   * The HTTP Status code (Integer).
   *
   * @deprecated Use {@link RequestDispatcher#ERROR_STATUS_CODE} instead; this duplicates the
   *             standard servlet API constant.
   */
  @Deprecated(since = "0.14.0", forRemoval = true)
  public static final String ERROR_STATUS_CODE = RequestDispatcher.ERROR_STATUS_CODE;

  /**
   * The Berlioz error ID (String).
   */
  public static final String BERLIOZ_ERROR_ID = "org.pageseeder.berlioz.error_id";

  /**
   * The media type resolved by {@link BerliozServlet} from the matched service's configured
   * content type (String), set before dispatching to this servlet. When present, this takes
   * precedence over the originating servlet registration and request URL extension. The
   * registration can recover the configured media type when an exception escaped Berlioz before
   * this attribute was set; extension inference remains the fallback for non-Berlioz errors.
   *
   * @since 0.14.1
   */
  public static final String BERLIOZ_ERROR_MEDIA_TYPE = "org.pageseeder.berlioz.error_media_type";

  /**
   * The exception that caused the error (Throwable), set by Berlioz whenever it routes an error
   * with an exception.
   *
   * <p>When Berlioz sends the error to the container ({@code berlioz.errors.handle=false}), it
   * sets only this attribute, not {@code javax.servlet.error.exception}: the servlet specification
   * reserves that attribute for exceptions the container catches, and Tomcat handles it as an
   * uncaught exception, answering {@code 500} instead of the status of the error. Error pages
   * should read this attribute when the standard one is absent.
   *
   * @since 0.14.6
   */
  public static final String BERLIOZ_ERROR_EXCEPTION = "org.pageseeder.berlioz.error_exception";

  static final String ERROR_RENDERING_DEPTH = "org.pageseeder.berlioz.error.rendering-depth";

  static final String ORIGINAL_ERROR_EXCEPTION = "org.pageseeder.berlioz.error.original-exception";

  /**
   * The legacy list of extensions to preserve when servlet registration discovery is unavailable.
   */
  private static final String LEGACY_FORWARD_EXTENSIONS = ".html,.xml";

  /**
   * The default list of extensions to ignore.
   */
  private static final String IGNORE_EXTENSIONS =
      ".jpg,.jpeg,.png,.gif,.webp,.avif,.apng,.heic,.heif,.jxl,.svg,.svgz,.ico"
      + ",.css,.js,.mjs,.map,.wasm,.webmanifest"
      + ",.woff,.woff2,.ttf,.otf,.eot"
      + ",.mp3,.mp4,.m4a,.webm,.ogg,.oga,.ogv,.opus,.wav,.flac";

  /**
   * The default extension to use for extensions which are neither preserved nor ignored.
   */
  private static final String AUTO_EXTENSION = ".auto";

  /**
   * Response headers kept when the error response is reset, because the error status requires or
   * expects them: the challenge of a {@code 401} or {@code 407} (for example, set by container
   * authentication before the error), the methods of a {@code 405}, and the delay of a {@code 503}
   * or {@code 429}. Other headers set before the error, such as {@code ETag}, are removed.
   */
  private static final List<String> PRESERVED_HEADERS = List.of(HttpHeaders.WWW_AUTHENTICATE,
      HttpHeaders.PROXY_AUTHENTICATE, HttpHeaders.ALLOW, HttpHeaders.RETRY_AFTER);

  /**
   * The default extension to use for extensions which are neither preserved nor ignored.
   */
  private static final String DEFAULT_EXTENSION = ".html";

  /**
   * The fallback content type used when the error response is not transformed to HTML.
   */
  private static final String APPLICATION_XML = "application/xml";

  // servlet methods ----------------------------------------------------------------------

  /**
   * The extension to preserve.
   */
  private final Set<String> forwardExtensions = new HashSet<>();

  /**
   * The extension to ignore.
   */
  private final Set<String> ignoreExtensions = new HashSet<>();

  /**
   * The default extension to use for extensions which are neither preserved nor ignored.
   */
  private String defaultExtension = DEFAULT_EXTENSION;

  private static final Map<String, InitializedConfiguration> CONFIGS = new ConcurrentHashMap<>();
  private @Nullable InitializedConfiguration diagnosticConfig;

  /** Immutable initialized values; diagnostic field names belong to snapshot serialization. */
  private static final class InitializedConfiguration {
    final List<String> mappings;
    final String source;
    final List<String> forwardExtensions;
    final String defaultExtension;
    final List<String> ignoreExtensions;

    InitializedConfiguration(List<String> mappings, String source, List<String> forwardExtensions,
        String defaultExtension, List<String> ignoreExtensions) {
      this.mappings = List.copyOf(mappings);
      this.source = source;
      this.forwardExtensions = List.copyOf(forwardExtensions);
      this.defaultExtension = defaultExtension;
      this.ignoreExtensions = List.copyOf(ignoreExtensions);
    }
  }

  @Override
  public void destroy() {
    if (this.diagnosticConfig != null) CONFIGS.computeIfPresent(getServletName(), (name, current) -> current == this.diagnosticConfig ? null : current);
    super.destroy();
  }

  /** @return safe initialized forwarding configuration and current rendering settings */
  @SuppressWarnings("removal")
  public static ConfigurationSnapshot diagnosticSnapshot() {
    boolean problem = GlobalSettings.has(BerliozOption.ERROR_PROBLEM_FORMAT);
    String detail = DetailLevel.parse(GlobalSettings.get(BerliozOption.ERROR_DETAIL)).name().toLowerCase(Locale.ROOT);
    ErrorStylesheet selection = selectErrorStylesheet();
    List<Map<String, Object>> entries = new ArrayList<>();
    CONFIGS.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(registration -> {
      InitializedConfiguration init = registration.getValue();
      Map<String, Object> entry = DiagnosticConfiguration.fields(
          "name", registration.getKey(), "mappings", init.mappings, "problem-xml", problem, "detail", detail,
          "forward", DiagnosticConfiguration.fields("source", init.source,
              "extensions", init.forwardExtensions, "default-extension", init.defaultExtension),
          "ignore", DiagnosticConfiguration.fields("extensions", init.ignoreExtensions),
          "stylesheet", selection.toDiagnosticFields());
      entries.add(entry);
    });
    return new ConfigurationSnapshot("error-handler-config", entries);
  }

  @Override
  public void init(ServletConfig config) throws ServletException {
    super.init(config);
    String preserve = config.getInitParameter("forward-extensions");
    String source = preserve == null ? "discovered" : "explicit";
    if (preserve == null) {
      discoverBerliozExtensions(config.getServletContext(), forwardExtensions);
      if (forwardExtensions.isEmpty()) {
        addExtensions(forwardExtensions, LEGACY_FORWARD_EXTENSIONS);
        source = "legacy-default";
      }
    } else {
      addExtensions(forwardExtensions, preserve);
    }
    String ignore = config.getInitParameter("ignore-extensions");
    if (ignore == null) {
      ignore = IGNORE_EXTENSIONS;
    }
    addExtensions(ignoreExtensions, ignore);
    String defExt = config.getInitParameter("forward-default");
    defaultExtension = normalizeExtension(defExt != null ? defExt : DEFAULT_EXTENSION);
    this.diagnosticConfig = new InitializedConfiguration(DiagnosticConfiguration.mappings(config), source,
        diagnosticExtensions(forwardExtensions), diagnosticExtension(defaultExtension), diagnosticExtensions(ignoreExtensions));
    CONFIGS.put(config.getServletName(), this.diagnosticConfig);
  }

  private static String diagnosticExtension(String extension) {
    return extension.startsWith(".") ? extension.substring(1) : extension;
  }

  private static List<String> diagnosticExtensions(Set<String> extensions) {
    return extensions.stream().map(ErrorHandlerServlet::diagnosticExtension).sorted()
        .collect(java.util.stream.Collectors.toUnmodifiableList());
  }

  /**
   * Handles the error whatever the HTTP method.
   *
   * <p>The container dispatches an error with the method of the request that failed; without this
   * override, {@code HttpServlet} would answer the error of a {@code PUT} or {@code DELETE} request
   * with {@code 405} and that of a {@code PATCH} request with {@code 501}.
   *
   * <p>{@code HEAD} is left to {@code HttpServlet}, which handles it as {@code GET} without a body.
   */
  @Override
  protected void service(HttpServletRequest req, HttpServletResponse res) throws ServletException, IOException {
    if ("HEAD".equals(req.getMethod())) {
      super.service(req, res);
      return;
    }
    try {
      handle(req, res);
    } catch (IOException | ServletException ex) {
      LOGGER.error("Failed to handle error for {}", SafeStrings.pathForLog(req.getRequestURI()), ex);
    }
  }

  @Override
  public void doGet(HttpServletRequest req, HttpServletResponse res) {
    try {
      handle(req, res);
    } catch (IOException | ServletException ex) {
      LOGGER.error("Failed to handle error for {}", SafeStrings.pathForLog(req.getRequestURI()), ex);
    }
  }

  @Override
  public void doPost(HttpServletRequest req, HttpServletResponse res) {
    try {
      handle(req, res);
    } catch (IOException | ServletException ex) {
      LOGGER.error("Failed to handle error for {}", SafeStrings.pathForLog(req.getRequestURI()), ex);
    }
  }

  /**
   * Handle the errors using the fail-safe options and templates.
   *
   * <p>While an error is rendered, only the parameters of the query string are available, so that
   * the body of the request that failed is not read.
   *
   * @param request The servlet request.
   * @param res The servlet response.
   * @throws ServletException Should a servlet exception occur.
   * @throws IOException      Should an I/O error occur.
   */
  public void handle(HttpServletRequest request, HttpServletResponse res) throws ServletException, IOException {
    HttpServletRequest req = ErrorRequest.wrapIfError(request);

    // Grab the status code (Default to 200 OK)
    int code = getErrorCode(req);

    // Get URI of error handler
    String uri = req.getRequestURI();

    if (LOGGER.isDebugEnabled()) {
      LOGGER.debug("Error handler for URI:{}", uri);
      LOGGER.debug(RequestDispatcher.ERROR_MESSAGE + ":{}", req.getAttribute(RequestDispatcher.ERROR_MESSAGE));
      LOGGER.debug(RequestDispatcher.ERROR_STATUS_CODE + ":{}", req.getAttribute(RequestDispatcher.ERROR_STATUS_CODE));
      LOGGER.debug(RequestDispatcher.ERROR_SERVLET_NAME + ":{}", req.getAttribute(RequestDispatcher.ERROR_SERVLET_NAME));
      LOGGER.debug(RequestDispatcher.ERROR_EXCEPTION + ":{}", req.getAttribute(RequestDispatcher.ERROR_EXCEPTION));
      LOGGER.debug(BERLIOZ_ERROR_EXCEPTION + ":{}", req.getAttribute(BERLIOZ_ERROR_EXCEPTION));
      LOGGER.debug(RequestDispatcher.ERROR_REQUEST_URI + ":{}", req.getAttribute(RequestDispatcher.ERROR_REQUEST_URI));
      LOGGER.debug(BERLIOZ_ERROR_ID + ":{}", req.getAttribute(BERLIOZ_ERROR_ID));
    }

    // Fetch original URI and its extension
    String original = getOriginalURI(req);
    String ext = getExtension(original);

    // Check if we should just ignore it
    if (ignoreExtensions.contains(ext)) {
      writeIgnoredResponse(res, code);
      return;
    }

    // When processing an .auto URI
    if (uri.endsWith(AUTO_EXTENSION)) {
      ext = forwardExtensions.contains(ext) ? ext : defaultExtension;
      if (forwardAutoRequest(req, res, ext)) return;
    }

    // Resolve the expected response format: prefer the value BerliozServlet resolved from the
    // matched service's configured content type over the URL extension, which is unreliable
    // for non-standard URL patterns. Falls back to extension inference when the error reaches
    // this servlet directly via the container's <error-page> mechanism (no BerliozServlet
    // involved, e.g. unmapped paths or static-resource errors).
    ResponseFormat format = resolveFormat(req, ext);

    // Extra response headers (e.g. Retry-After) carried by the HttpException that triggered this
    // error, if any. ProblemDetails stays body-only per RFC 9457; this is the transport for
    // headers that belong on the response itself.
    Map<String, String> headers = resolveExceptionHeaders(req);

    // Reset the response (in case the ETag, etc. has been set...)
    reset(res);
    res.setCharacterEncoding(StandardCharsets.UTF_8.name());
    res.setStatus(code);

    renderError(req, res, format, headers, RenderingPolicy.CONFIGURED_STYLESHEET);
  }

  /**
   * Resets the response, keeping the {@link #PRESERVED_HEADERS} already set.
   */
  private static void reset(HttpServletResponse res) {
    Map<String, List<String>> kept = new LinkedHashMap<>();
    for (String name : PRESERVED_HEADERS) {
      Collection<String> values = res.getHeaders(name);
      if (values != null && !values.isEmpty()) kept.put(name, List.copyOf(values));
    }
    res.reset();
    kept.forEach((name, values) -> values.forEach(value -> res.addHeader(name, value)));
  }

  private static void writeIgnoredResponse(HttpServletResponse res, int code) throws IOException {
    reset(res);
    res.setStatus(code);
    res.setContentType("text/plain;charset=UTF-8");
    ServletOutputStream out = res.getOutputStream();
    out.close();
    res.setIntHeader(HttpHeaders.CONTENT_LENGTH, 0);
    res.flushBuffer();
  }

  /** Forwards an .auto request unless the normalized target is the current URI. */
  private static boolean forwardAutoRequest(HttpServletRequest req, HttpServletResponse res, String ext)
      throws ServletException, IOException {
    String uri = req.getRequestURI();
    String target = Paths.get(replaceAutoURI(uri, ext, req.getContextPath())).normalize().toString();
    if (uri.equals(target)) return false;
    req.getRequestDispatcher(target).forward(req, res);
    return true;
  }

  private enum RenderingPolicy { CONFIGURED_STYLESHEET, BUILT_IN_ONLY }

  /** Renders the body without dispatching or resetting the response. */
  private static void renderError(HttpServletRequest req, HttpServletResponse res, ResponseFormat format,
      Map<String, String> headers, RenderingPolicy policy) throws IOException {
    // JSON always uses Problem Details, regardless of the legacy XML format setting.
    if (format == ResponseFormat.JSON) {
      writeResponse(res, toProblemJson(req), "application/problem+json", headers);
      return;
    }
    String xml = toXml(req);
    String content = format == ResponseFormat.HTML ? renderHtml(xml, policy) : xml;
    writeResponse(res, content, Objects.equals(content, xml) ? APPLICATION_XML : "text/html", headers);
  }

  /** Applies the permitted stylesheet fallback chain, returning XML if transformation fails. */
  private static String renderHtml(String xml, RenderingPolicy policy) {
    if (policy == RenderingPolicy.BUILT_IN_ONLY) return XsltTransformer.transformBuiltInFailSafe(xml);
    URL url = resolveErrorStylesheet();
    if (url == null) return xml;
    String html = XsltTransformer.transformFailSafe(xml, url);
    return Objects.equals(html, xml) ? XsltTransformer.transformBuiltInFailSafe(xml) : html;
  }

  /** The resolved response format for an error, in order of precedence checked. */
  private enum ResponseFormat { JSON, HTML, XML }

  /**
   * Resolves the response format for the given error request: JSON, HTML (subject to XSLT
   * rendering), or raw XML.
   *
   * <p>Prefers the {@link #BERLIOZ_ERROR_MEDIA_TYPE} request attribute set by
   * {@link BerliozServlet} from the matched service's configured content type. If it is absent,
   * the originating servlet registration is consulted before falling back to extension inference.
   *
   * @param req The HTTP servlet request that caused the error.
   * @param ext The extension of the original request URI.
   * @return the resolved response format.
   */
  private static ResponseFormat resolveFormat(HttpServletRequest req, String ext) {
    String resolvedMediaType = resolveMediaType(req);
    if (resolvedMediaType != null) {
      if (Json.isJsonMediaType(resolvedMediaType)) return ResponseFormat.JSON;
      return Xml.isXmlMediaType(resolvedMediaType) ? ResponseFormat.XML : ResponseFormat.HTML;
    }
    if (".json".equals(ext)) return ResponseFormat.JSON;
    return ".xml".equals(ext) || ".src".equals(ext) ? ResponseFormat.XML : ResponseFormat.HTML;
  }

  /**
   * Resolves the media type expected by the Berlioz servlet that originated the error.
   *
   * <p>The request attribute set directly by {@link BerliozServlet} is authoritative. If an
   * exception escaped to the container before Berlioz could set that attribute, the standard
   * error servlet-name attribute identifies the exact originating deployment; its registration
   * then provides the configured content type without reimplementing servlet URL matching.</p>
   */
  private static @Nullable String resolveMediaType(HttpServletRequest req) {
    Object resolved = req.getAttribute(BERLIOZ_ERROR_MEDIA_TYPE);
    if (resolved instanceof String && !((String) resolved).isBlank()) {
      return mediaTypeOf((String) resolved);
    }
    Object servletName = req.getAttribute(RequestDispatcher.ERROR_SERVLET_NAME);
    ServletContext context = req.getServletContext();
    if (!(servletName instanceof String) || context == null) return null;
    try {
      ServletRegistration registration = context.getServletRegistration((String) servletName);
      if (!isBerliozRegistration(registration)) return null;
      String contentType = registration.getInitParameter("content-type");
      return mediaTypeOf(contentType != null ? contentType : "text/html;charset=utf-8");
    } catch (UnsupportedOperationException ex) {
      LOGGER.debug("Servlet registration lookup is unavailable; falling back to extension inference", ex);
      return null;
    }
  }

  /**
   * Adds the extension mappings of every deployed Berlioz servlet.
   *
   * <p>Only extension mappings can be substituted for the {@code .auto} suffix. Exact, path and
   * default mappings remain the container's responsibility.</p>
   */
  private static void discoverBerliozExtensions(@Nullable ServletContext context, Set<String> extensions) {
    if (context == null) return;
    try {
      Map<String, ? extends ServletRegistration> registrations = context.getServletRegistrations();
      if (registrations == null) return;
      for (ServletRegistration registration : registrations.values()) {
        collectExtensionMappings(registration, extensions);
      }
    } catch (UnsupportedOperationException ex) {
      LOGGER.debug("Servlet registration discovery is unavailable; using legacy forwarding defaults", ex);
    }
  }

  /** Adds the extension mappings of the given registration to {@code extensions}, if it is a Berlioz servlet. */
  private static void collectExtensionMappings(ServletRegistration registration, Set<String> extensions) {
    if (!isBerliozRegistration(registration)) return;
    Collection<String> mappings = registration.getMappings();
    if (mappings == null) return;
    for (String mapping : mappings) {
      if (isExtensionMapping(mapping)) {
        extensions.add(normalizeExtension(mapping.substring(1)));
      }
    }
  }

  private static boolean isExtensionMapping(@Nullable String mapping) {
    return mapping != null && mapping.startsWith("*.") && mapping.length() > 2;
  }

  private static boolean isBerliozRegistration(@Nullable ServletRegistration registration) {
    return registration != null && BerliozServlet.class.getName().equals(registration.getClassName());
  }

  private static void addExtensions(Set<String> extensions, String csv) {
    for (String extension : csv.split(",")) {
      String normalized = normalizeExtension(extension);
      if (!normalized.isEmpty()) extensions.add(normalized);
    }
  }

  private static String normalizeExtension(String extension) {
    String normalized = extension.trim().toLowerCase(Locale.ROOT);
    return normalized.isEmpty() || normalized.startsWith(".") ? normalized : "." + normalized;
  }

  private static @Nullable String mediaTypeOf(String contentType) {
    try {
      return ContentType.parse(contentType).mediaType();
    } catch (IllegalArgumentException ex) {
      LOGGER.debug("Ignoring malformed Content-Type while resolving error response format", ex);
      return null;
    }
  }

  /** Writes the non-dispatching terminal response using only module-owned resources. */
  static void handleTerminal(HttpServletRequest request, HttpServletResponse res) throws IOException {
    if (res.isCommitted()) return;
    HttpServletRequest req = ErrorRequest.wrapIfError(request);
    int code = getErrorCode(req);
    Map<String, String> headers = resolveExceptionHeaders(req);
    reset(res);
    res.setStatus(code);
    ResponseFormat format = resolveFormat(req, getExtension(getOriginalURI(req)));
    renderError(req, res, format, headers, RenderingPolicy.BUILT_IN_ONLY);
  }

  /**
   * Returns the response headers carried by the {@link HttpException} that triggered this error,
   * if the request's error exception is one, without those managed by the framework; empty otherwise.
   */
  private static Map<String, String> resolveExceptionHeaders(HttpServletRequest req) {
    return GeneratorDispatch.errorHeaders(getErrorException(req));
  }

  /**
   * Sets the error attributes before the error is rendered.
   *
   * @param sentToContainer {@code true} when the error is sent to the container with
   *                        {@code sendError}: the exception is then only set as
   *                        {@link #BERLIOZ_ERROR_EXCEPTION}, so that the container does not handle
   *                        it as an uncaught exception.
   */
  static void prepareErrorAttributes(HttpServletRequest req, String servletName, int statusCode,
                                     String message, @Nullable Throwable ex, @Nullable String mediaType,
                                     boolean sentToContainer) {
    req.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, statusCode);
    req.setAttribute(RequestDispatcher.ERROR_MESSAGE, message);
    if (req.getAttribute(RequestDispatcher.ERROR_REQUEST_URI) == null) {
      req.setAttribute(RequestDispatcher.ERROR_REQUEST_URI, req.getRequestURI());
    }
    if (req.getAttribute(RequestDispatcher.ERROR_SERVLET_NAME) == null) {
      req.setAttribute(RequestDispatcher.ERROR_SERVLET_NAME, servletName);
    }
    if (mediaType != null && req.getAttribute(BERLIOZ_ERROR_MEDIA_TYPE) == null) {
      req.setAttribute(BERLIOZ_ERROR_MEDIA_TYPE, mediaType);
    }
    if (ex != null) {
      req.setAttribute(BERLIOZ_ERROR_EXCEPTION, ex);
      if (!sentToContainer) {
        req.setAttribute(RequestDispatcher.ERROR_EXCEPTION, ex);
        req.setAttribute(RequestDispatcher.ERROR_EXCEPTION_TYPE, ex.getClass());
      }
      ErrorID id = ex instanceof BerliozException ? ((BerliozException) ex).id() : null;
      if (id != null) req.setAttribute(BERLIOZ_ERROR_ID, id.id());
    }
  }

  /**
   * Writes the error response body, applying {@code extraHeaders} first so the framework-owned
   * headers set afterward ({@code Content-Type}, {@code Date}, {@code Cache-Control}) always win
   * if a name collides.
   */
  private static void writeResponse(HttpServletResponse res, String content, String mediaType,
                                    Map<String, String> extraHeaders) throws IOException {
    HttpResponses.setHeaders(res, extraHeaders);
    res.setContentType(mediaType);
    res.setCharacterEncoding(StandardCharsets.UTF_8.name());
    HttpResponses.setContentLength(res, content, StandardCharsets.UTF_8);
    res.setDateHeader(HttpHeaders.DATE, System.currentTimeMillis());
    res.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
    PrintWriter out = res.getWriter();
    out.print(content);
    out.flush();
  }

  /**
   * Resolves the XSLT stylesheet URL to use for error rendering.
   *
   * <p>Implements the fallback chain:
   * <ol>
   *   <li>Custom ({@code berlioz.errors.stylesheet} relative to {@code WEB-INF}) if configured</li>
   *   <li>Built-in failsafe classpath template</li>
   *   <li>{@code null} — raw XML is written with an appropriate content type</li>
   * </ol>
   *
   * @return the URL to use, or {@code null} if no stylesheet is available
   */
  static @Nullable URL resolveErrorStylesheet() {
    ErrorStylesheet selection = selectErrorStylesheet();
    if (selection.isFallback()) {
      LOGGER.warn("Custom error stylesheet unavailable; using {}", selection.selected.value);
    }
    return selection.url;
  }

  private enum StylesheetSource {
    CUSTOM("custom"), BUILT_IN("built-in"), NONE("none");

    final String value;

    StylesheetSource(String value) {
      this.value = value;
    }
  }

  /** Stylesheet selection state, independent of its diagnostic representation. */
  static final class ErrorStylesheet {
    final @Nullable URL url;
    private final String configured;
    private final StylesheetSource selected;

    private ErrorStylesheet(@Nullable URL url, String configured, StylesheetSource selected) {
      this.url = url;
      this.configured = configured;
      this.selected = selected;
    }

    boolean isFallback() {
      return !this.configured.isEmpty() && this.selected != StylesheetSource.CUSTOM;
    }

    Map<String, Object> toDiagnosticFields() {
      StylesheetSource source = this.configured.isEmpty() ? StylesheetSource.BUILT_IN : StylesheetSource.CUSTOM;
      Map<String, Object> fields = DiagnosticConfiguration.fields("configured", source.value);
      if (!this.configured.isEmpty()) {
        String safe = this.configured.contains(":") ? null : DiagnosticConfiguration.safePath(this.configured);
        if (safe != null) fields.put("path", safe);
      }
      fields.put("selected", this.selected.value);
      if (isFallback()) fields.put("fallback-reason", "missing-or-unreadable");
      return fields;
    }
  }

  private static ErrorStylesheet selectErrorStylesheet() {
    return selectErrorStylesheet(GlobalSettings.get(BerliozOption.ERROR_STYLESHEET), GlobalSettings.getWebInf(),
        ErrorHandlerServlet.class.getClassLoader().getResource("org/pageseeder/berlioz/xslt/failsafe-error-html.xsl"));
  }

  static ErrorStylesheet selectErrorStylesheet(String configured, @Nullable File webInf, @Nullable URL builtin) {
    URL custom = resolveCustomStylesheet(configured, webInf);
    if (custom != null) return new ErrorStylesheet(custom, configured, StylesheetSource.CUSTOM);
    return new ErrorStylesheet(builtin, configured, builtin == null ? StylesheetSource.NONE : StylesheetSource.BUILT_IN);
  }

  private static @Nullable URL resolveCustomStylesheet(String configured, @Nullable File webInf) {
    if (configured.isEmpty() || webInf == null) return null;
    File xsl = new File(webInf, configured);
    if (!xsl.isFile() || !xsl.canRead()) return null;
    try {
      return xsl.toURI().toURL();
    } catch (MalformedURLException ex) {
      return null;
    }
  }

  /**
   * Handles an HTTP error using servlet error request attributes.
   *
   * @param req The HTTP servlet request that caused the error.
   * @return the error details as XML
   */
  @SuppressWarnings("removal") // both removed in 1.0; legacy fallback guarded here until then
  private static String toXml(HttpServletRequest req) {
    if (GlobalSettings.has(BerliozOption.ERROR_PROBLEM_FORMAT)) {
      int code = getErrorCode(req);
      String message = (String) req.getAttribute(RequestDispatcher.ERROR_MESSAGE);
      Throwable throwable = getErrorException(req);
      return toProblemXml(code, message, extractErrorId(req, throwable), throwable);
    }
    return toLegacyXml(req);
  }

  /**
   * Builds the {@link ProblemDetails} for the given error, choosing the XSLT-specific or
   * HTTP problem factory as appropriate.
   */
  private static ProblemDetails toProblemDetails(int code, @Nullable String message,
                                                 @Nullable String berliozErrorId, @Nullable Throwable throwable) {
    DetailLevel level = DetailLevel.parse(GlobalSettings.get(BerliozOption.ERROR_DETAIL));
    if (throwable instanceof XsltTransformException) {
      XsltTransformException xslt = (XsltTransformException) throwable;
      return Problems.forXsltError(code, berliozErrorId, xslt.transformerException(), level);
    }
    return toHttpProblem(code, message != null ? message : "", berliozErrorId, throwable, level);
  }

  /**
   * Returns the problem defined by the {@link HttpException} that caused the error, or a generic
   * problem for the status code if there is none.
   *
   * <p>The problem of the exception is only used when the exception has the status of the response:
   * otherwise it describes a different error. Its diagnostic members are included according to the
   * detail level, as they are for a problem rendered by the service.
   */
  static ProblemDetails toHttpProblem(int code, String message, @Nullable String berliozErrorId,
                                      @Nullable Throwable throwable, DetailLevel level) {
    HttpException signal = HttpException.findIn(throwable);
    if (throwable != null && signal != null && signal.getHttpCode() == code) {
      ProblemDetails problem = Problems.forHttpException(signal);
      return level == DetailLevel.MINIMAL ? problem
          : problem.extension(ExceptionDetail.of(throwable, level == DetailLevel.FULL)).forDetailLevel(level);
    }
    return Problems.forHttpError(code, message, berliozErrorId, throwable, level);
  }

  /**
   * Serializes the error as an RFC 9457 {@code <problem>} XML document.
   */
  private static String toProblemXml(int code, @Nullable String message,
                                     @Nullable String berliozErrorId, @Nullable Throwable throwable) {
    XmlStringBuilder xml = new XmlStringBuilder();
    try {
      xml.declaration();
      xml.asXml(toProblemDetails(code, message, berliozErrorId, throwable));
      xml.flush();
    } catch (Exception ex) {
      // ProblemDetails should not cause problem, but custom problem extensions might...
      LOGGER.warn("Unable to produce problem details XML for status {}", code, ex);
      return fallbackProblemXml(code);
    }
    return xml.toString();
  }

  /**
   * Handles an HTTP error using servlet error request attributes, serialized as an RFC 9457
   * {@code <problem>} JSON document.
   *
   * @param req The HTTP servlet request that caused the error.
   * @return the error details as JSON
   */
  private static String toProblemJson(HttpServletRequest req) {
    int code = getErrorCode(req);
    String message = (String) req.getAttribute(RequestDispatcher.ERROR_MESSAGE);
    Throwable throwable = getErrorException(req);
    String berliozErrorId = extractErrorId(req, throwable);
    try {
      return toProblemDetails(code, message, berliozErrorId, throwable).toJson();
    } catch (Exception ex) {
      // ProblemDetails should not cause problem, but custom problem extensions might...
      LOGGER.warn("Unable to produce problem details JSON for status {}", code, ex);
      return fallbackProblemJson(code);
    }
  }

  /**
   * Returns the Berlioz error ID for the current request, or {@code null} if unavailable.
   *
   * <p>Priority: {@link BerliozException#id()} from the throwable (when the throwable is a
   * {@link BerliozException}), then the {@link #BERLIOZ_ERROR_ID} request attribute set by
   * the servlet that detected the error.
   */
  private static @Nullable String extractErrorId(HttpServletRequest req, @Nullable Throwable throwable) {
    ErrorID eid = throwable instanceof BerliozException ? ((BerliozException) throwable).id() : null;
    if (eid != null) return eid.id();
    return (String) req.getAttribute(BERLIOZ_ERROR_ID);
  }

  /**
   * Serializes the error in the legacy Berlioz error XML format.
   */
  @SuppressWarnings("deprecation") // LegacyError removed in 1.0; intentional use until GetErrorDetails is retired
  private static String toLegacyXml(HttpServletRequest req) {
    LegacyError error = LegacyError.of(req);
    return new XmlStringBuilder().declaration().asXml(error).toString();
  }

  /**
   * Returns the extension of the specified URI including the dot.
   *
   * @param uri The URI
   * @return the extension or empty string
   */
  private static String getExtension(String uri) {
    int dot = uri.lastIndexOf('.');
    return dot >= 0 ? uri.substring(dot).toLowerCase(Locale.ROOT) : "";
  }

  /**
   * Returns the original URI from <code>javax.servlet.error.request_uri</code>.
   *
   * @param req The HTTP servlet request
   * @return The original URI or this URI if it is the original.
   */
  private static String getOriginalURI(HttpServletRequest req) {
    Object original = req.getAttribute(RequestDispatcher.ERROR_REQUEST_URI);
    if (original instanceof String) return (String) original;
    return req.getRequestURI();
  }

  /**
   * Returns the error code from the request attribute '<code>javax.servlet.error.status_code</code>'.
   *
   * @param req the servlet request
   * @return the error code.
   */
  private static int getErrorCode(ServletRequest req) {
    Object o = req.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
    if (o == null) return HttpServletResponse.SC_OK;
    else if (o instanceof Integer) {
      return (Integer) o;
    } else {
      LOGGER.error("The '{}' must contain an Integer, but was of type: {}", RequestDispatcher.ERROR_STATUS_CODE, o.getClass().getSimpleName());
      return HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
    }
  }

  /**
   * Returns the exception from the request attribute '<code>javax.servlet.error.exception</code>',
   * or from {@link #BERLIOZ_ERROR_EXCEPTION} when Berlioz sent the error to the container.
   *
   * @param req the servlet request
   * @return the exception, or {@code null} when unavailable.
   */
  static @Nullable Throwable getErrorException(ServletRequest req) {
    Throwable standard = getThrowable(req, RequestDispatcher.ERROR_EXCEPTION);
    return standard != null ? standard : getThrowable(req, BERLIOZ_ERROR_EXCEPTION);
  }

  private static @Nullable Throwable getThrowable(ServletRequest req, String name) {
    Object o = req.getAttribute(name);
    if (o == null) return null;
    else if (o instanceof Throwable) return (Throwable) o;
    else {
      LOGGER.error("The '{}' must contain a Throwable, but was of type: {}", name, o.getClass().getSimpleName());
      return null;
    }
  }

  /**
   * Replace the '.auto' by the original extension (.html, .xml, .json, etc...)
   *
   * <p>The application context is removed from the request URI as the {@link RequestDispatcher}
   * will automatically add it.
   *
   * @param uri     The original request URI
   * @param ext     The extension to map the .auto to
   * @param context The application context
   * @return The path to forward to.
   */
  private static String replaceAutoURI(String uri, String ext, String context) {
    String to = uri.substring(context.length());
    int dot = to.lastIndexOf('.');
    to = (dot >= 0 ? to.substring(0, dot) : to) + ext;
    if (LOGGER.isDebugEnabled()) {
      LOGGER.debug("Auto forward: {} to {}", SafeStrings.pathForLog(uri), SafeStrings.pathForLog(to));
    }
    return to;
  }

  private static String fallbackProblemXml(int code) {
    XmlStringBuilder xml = new XmlStringBuilder();
    xml.declaration();
    fallbackProblem(code).toXml(xml);
    xml.flush();
    return xml.toString();
  }

  private static String fallbackProblemJson(int code) {
    return fallbackProblem(code).toJson();
  }

  private static ProblemDetails fallbackProblem(int code) {
    return ProblemDetails.of(code)
        .type("urn:berlioz:problem:error")
        .title("HTTP " + code)
        .detail("Unable to serialize problem details.");
  }

}
