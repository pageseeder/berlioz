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

import java.io.IOException;
import java.io.PrintWriter;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.charset.UnsupportedCharsetException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import javax.servlet.RequestDispatcher;
import javax.servlet.ServletConfig;
import javax.servlet.ServletException;
import javax.servlet.ServletOutputStream;
import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.BerliozException;
import org.pageseeder.berlioz.BerliozOption;
import org.pageseeder.berlioz.ErrorID;
import org.pageseeder.berlioz.GlobalSettings;
import org.pageseeder.berlioz.content.ContentStatus;
import org.pageseeder.berlioz.content.MatchingService;
import org.pageseeder.berlioz.error.DetailLevel;
import org.pageseeder.berlioz.error.HttpException;
import org.pageseeder.berlioz.error.Problems;
import org.pageseeder.berlioz.error.ProblemDetails;
import org.pageseeder.berlioz.content.ServiceLoader;
import org.pageseeder.berlioz.content.ServiceRegistry;
import org.pageseeder.berlioz.json.Json;
import org.pageseeder.berlioz.output.OutputType;
import org.pageseeder.berlioz.security.ControlAuthorization;
import org.pageseeder.berlioz.http.*;
import org.pageseeder.berlioz.util.*;
import org.pageseeder.berlioz.xml.Xml;
import org.pageseeder.berlioz.xslt.XsltTransformException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Default Berlioz servlet.
 *
 * <p>A berlioz servlet can only generate one content type and use one set of XSLT templates, these are defined at
 * initialization. See {@link #init(ServletConfig)} for details.
 *
 * <p>This servlet will pass on HTTP parameters to the underlying generators for the service it matches.
 *
 * <h3>XSLT Caching</h3>
 *
 * <p>The XSLT templates are cached by default unless the XSLT Cache global option property was set to
 * <code>false</code>; in other words XSLT templates are parsed once and reused for each call. The special parameter
 * <code>berlioz-reload=xslt</code> can be used to clear the XSLT cache.
 *
 * <h3>HTTP Caching</h3>
 *
 * <p>The response is considered cacheable if all the generators in the matching service are cacheable; that is if
 * they implement the {@link org.pageseeder.berlioz.content.Cacheable} interface.
 *
 * <p>For cacheable responses, Berlioz will return the following Headers:
 * <pre>
 *   Expires: <i>[Expiry date 1 year from now]</i>
 *   Cache-Control: [Cache control] or "max-age=<i>[max age in seconds]</i>, must-revalidate"
 *   Etag: <i>[Etag for generator]</i>
 * </pre>
 *
 * <p>The global option HTTP_MAX_AGE can be used to define the maximum age used in the
 * <code>Cache-Control</code> HTTP Header of cacheable response.
 *
 * <p>The <code>Etag</code> is computed from the list of Etags of each generator and an Etag generated for the
 * XSLT templates.
 *
 * <p>Non cacheable responses always return:
 * <pre>
 *   Expires: 0
 *   Cache-Control: no-cache
 * </pre>
 *
 * <p>For security, the Berlioz administration ("control") parameters are disabled by default.
 * See {@link org.pageseeder.berlioz.BerliozOption#CONTROL_KEY},
 * {@link org.pageseeder.berlioz.BerliozOption#CONTROL_NETWORK}, and
 * {@link org.pageseeder.berlioz.security.ControlAuthorization#CONTROL_AUTHORIZED_ATTRIBUTE} to enable them.
 * The control parameters are {@code berlioz-reload}, which takes a list of {@link ReloadScope}, and
 * {@code berlioz-profile}; see {@link ControlParameter}.
 * The same authorization applies to every request when the {@code requires-control} init parameter
 * is enabled, as for the kickstart source servlet ({@code *.src}).
 *
 * @author Christophe Lauret
 *
 * @version 0.14.7
 * @since 0.7
 */
public final class BerliozServlet extends HttpServlet {

  /**
   * As per requirement for the Serializable interface.
   */
  private static final long serialVersionUID = 2010071926180001L;

  /**
   * Displays debug information.
   */
  private static final Logger LOGGER = LoggerFactory.getLogger(BerliozServlet.class);

  /**
   * Minimum content length (in bytes) below which GZip compression is skipped: below this size,
   * the fixed gzip header/footer overhead and CPU cost outweigh the bandwidth savings, and the
   * response typically fits within a single network packet regardless.
   */
  private static final int COMPRESSION_THRESHOLD = 1024;

  /**
   * Default message for 404 errors.
   */
  private static final String RESOURCE_NOT_FOUND = "Resource not found";

  /**
   * Longest HTTP method written to the log when a method is rejected.
   */
  private static final int MAX_LOGGED_METHOD_LENGTH = 32;

  /**
   * Longest request path written to the log when a method is rejected.
   */
  private static final int MAX_LOGGED_PATH_LENGTH = 256;

  /**
   * Longest redirect URL written to the log.
   */
  private static final int MAX_LOGGED_URL_LENGTH = 512;

  // Class attributes
  // ----------------------------------------------------------------------------------------------

  /**
   * The transformer factory to generate the templates
   */
  private transient @Nullable BerliozConfig berliozConfig;

  /**
   * The services managed by this servlet.
   */
  private transient @Nullable ServiceRegistry serviceRegistry;

  /**
   * The request dispatcher to forward to the error handler.
   */
  private transient @Nullable RequestDispatcher errorHandler;

// servlet methods --------------------------------------------------------------------------------

  /**
   * Initializes the Berlioz Servlet.
   *
   * <p>This servlet accepts the following init parameters:
   * <ul>
   *   <li><code>content-type</code> to specify the content type used by this Berlioz instance.
   *   <li><code>stylesheet</code> to specify the XSLT stylesheet to use for this Berlioz instance.
   *   <li><code>requires-control</code> to only serve requests authorized for Berlioz control
   *       (since 0.14.5); other requests receive a <code>404</code>.
   * </ul>
   *
   * @see javax.servlet.Servlet#init(javax.servlet.ServletConfig)
   *
   * @param servletConfig The servlet configuration.
   *
   * @throws ServletException Should an exception occur.
   */
  @Override
  public void init(ServletConfig servletConfig) throws ServletException {
    super.init(servletConfig);
    this.berliozConfig = BerliozConfig.unregisteredConfig(servletConfig);
    this.serviceRegistry = ServiceLoader.getInstance().getDefaultRegistry();
    this.errorHandler = servletConfig.getServletContext().getNamedDispatcher("ErrorHandlerServlet");
    if (this.errorHandler == null) {
      LOGGER.info("No ErrorHandlerServlet is defined in the Web descriptor");
      LOGGER.info("Berlioz will use the fail safe error handler instead");
    }
    BerliozConfig.register(this.berliozConfig);
  }

  @Override
  public void destroy() {
    super.destroy();
    LOGGER.info("Destroying Berlioz Servlet");
    BerliozConfig.unregister(getBerliozConfig());
    this.berliozConfig = null;
    this.serviceRegistry = null;
    this.errorHandler = null;
  }

  // Standard HTTP Methods
  // ----------------------------------------------------------------------------------------------

  // Overridden so the container always dispatches here regardless of HTTP method;
  // the doXXX methods below are not reached via this path and exist for direct/test invocation.
  @Override
  protected void service(HttpServletRequest req, HttpServletResponse res) {
    HttpMethod method = toHttpMethod(req.getMethod());
    if (method == null) {
      routeError(req, res, HttpServletResponse.SC_NOT_IMPLEMENTED, "Unsupported HTTP method", null);
      return;
    }
    // Only the method lookup is answered 501: any other runtime exception reaches the container
    // with its cause, as it does through the doXXX methods.
    try {
      if (method == HttpMethod.OPTIONS) {
        doOptions(req, res);
      } else {
        process(req, res, method, method != HttpMethod.HEAD);
      }
    } catch (IOException ex) {
      logIOError(req, ex);
    }
  }

  /**
   * @return the HTTP method with that name, or {@code null} if Berlioz does not support it.
   */
  private static @Nullable HttpMethod toHttpMethod(String name) {
    try {
      return HttpMethod.valueOf(name);
    } catch (IllegalArgumentException ex) {
      return null;
    }
  }

  @Override
  public void doHead(HttpServletRequest req, HttpServletResponse res) {
    try {
      process(req, res, HttpMethod.HEAD, false);
    } catch (IOException ex) {
      logIOError(req, ex);
    }
  }

  @Override
  public void doGet(HttpServletRequest req, HttpServletResponse res) {
    try {
      process(req, res, HttpMethod.GET, true);
    } catch (IOException ex) {
      logIOError(req, ex);
    }
  }

  @Override
  public void doPost(HttpServletRequest req, HttpServletResponse res) {
    try {
      process(req, res, HttpMethod.POST, true);
    } catch (IOException ex) {
      logIOError(req, ex);
    }
  }

  @Override
  public void doPut(HttpServletRequest req, HttpServletResponse res) {
    try {
      process(req, res, HttpMethod.PUT, true);
    } catch (IOException ex) {
      logIOError(req, ex);
    }
  }

  @Override
  public void doDelete(HttpServletRequest req, HttpServletResponse res) {
    try {
      process(req, res, HttpMethod.DELETE, true);
    } catch (IOException ex) {
      logIOError(req, ex);
    }
  }

  @Override
  public void doOptions(HttpServletRequest req, HttpServletResponse res) {
    if (denyWithoutControl(req, res, getBerliozConfig())) return;
    ServiceLoader loader = ServiceLoader.getInstance();
    try {
      loader.loadIfRequired();
    } catch (BerliozException ex) {
      routeError(req, res, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Service configuration Error", ex);
      return;
    }
    ServiceRegistry services = getServiceRegistry();
    String path = HttpRequestWrapper.getBerliozPath(req);
    List<String> methods = services.allows(path);
    res.setHeader(HttpHeaders.ALLOW, HttpResponses.allow(methods));
  }

  /**
   * Sends a {@code 404} when this instance requires Berlioz control and the request is not
   * authorized, so that a restricted instance (e.g. source XML) is not revealed.
   *
   * @param req    The HTTP servlet request.
   * @param res    The HTTP servlet response.
   * @param config The Berlioz configuration for this servlet.
   *
   * @return <code>true</code> if the request was denied; <code>false</code> otherwise.
   */
  private boolean denyWithoutControl(HttpServletRequest req, HttpServletResponse res, BerliozConfig config) {
    if (!config.requiresControl() || ControlAuthorization.hasControl(req)) return false;
    routeError(req, res, HttpServletResponse.SC_NOT_FOUND, RESOURCE_NOT_FOUND, null);
    return true;
  }

  // Standard HTTP Methods
  // ----------------------------------------------------------------------------------------------

  /**
   * Handles requests.
   *
   * @param req            The HTTP servlet request.
   * @param res            The HTTP servlet response.
   * @param includeContent Whether to include the content in the response.
   *
   * @throws IOException For any IO exception.
   */
  private void process(HttpServletRequest req, HttpServletResponse res, HttpMethod method, boolean includeContent)
      throws IOException {

    // Use Berlioz config locally
    BerliozConfig config = getBerliozConfig();
    ServiceRegistry services = getServiceRegistry();
    if (denyWithoutControl(req, res, config)) return;

    // Setup and ensure that we use UTF-8 to read data
    req.setCharacterEncoding(StandardCharsets.UTF_8.name());
    res.setContentType(config.getContentType());

    // Notify the client not to attempt a range request if it does attempt to do so
    if (req.getHeader(HttpHeaders.RANGE) != null) {
      res.setHeader(HttpHeaders.ACCEPT_RANGES, "none");
    }

    // Determine the method in use.
    ServiceLoader loader = ServiceLoader.getInstance();
    boolean profile = GlobalSettings.has(BerliozOption.PROFILE);
    boolean serverTiming = GlobalSettings.has(BerliozOption.HTTP_SERVER_TIMING);
    boolean serviceHeader = GlobalSettings.has(BerliozOption.HTTP_SERVICE_HEADER);

    // Apply Berlioz control parameters (cache clearing, reloading, etc.)
    profile = applyBerliozControl(req, res, config, loader, profile);

    // Load the services if required
    try {
      long beforeLoad = System.nanoTime();
      boolean loaded = loader.loadIfRequired();
      if (loaded && serverTiming) {
        ServerTimingHeader.addMetricNano(res,"load", "Loading services", System.nanoTime() - beforeLoad);
      }
    } catch (BerliozException ex) {
      routeError(req, res, HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Service configuration Error", ex);
      return;
    }

    // Start handling XML content
    String path = HttpRequestWrapper.getBerliozPath(req);
    HttpMethod lookup = lookupMethod(req, method);
    MatchingService match = findMatch(services, path, lookup);

    // No matching service
    if (match == null) {
      handleNoMatch(req, res, services, path, lookup);
      return;
    }

    // RFC 10008 requires every QUERY request to identify the media type of its query content.
    // Validate only after routing so an unknown resource still receives the expected 404.
    if (!validateQueryContentType(req, res, lookup)) return;

    var service = match.service();

    // Include the service as a header for information
    if (serviceHeader) {
      res.setHeader("X-Berlioz-Service", toSafeHeader(service.id()));
    }
    LOGGER.debug("{} -> {}", path, service);

    // Is Berlioz used to handle an error?
    Integer code = (Integer)req.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);

    // Detect whether a direct JSON response is appropriate:
    // the servlet is configured with a JSON media type AND the service supports direct JSON output.
    boolean jsonRequest = Json.isJsonMediaType(config.getMediaType());
    boolean serviceSupportsJson = jsonRequest && service.supported().contains(OutputType.JSON);

    // Check whether the service can produce the requested output format.
    // JSON requests fall back to XML+XSLT when the service doesn't support JSON directly,
    // but if the service doesn't support XML either, nothing can be produced.
    if (!serviceSupportsJson && !service.supported().contains(OutputType.XML)) {
      routeError(req, res, HttpServletResponse.SC_NOT_FOUND, RESOURCE_NOT_FOUND, null);
      LOGGER.debug("Service {} does not support the requested output format for: {}", service.id(), req.getRequestURI());
      return;
    }

    ProcessingContext context = new ProcessingContext(match, method, code, profile, serverTiming, includeContent);
    try {
      if (serviceSupportsJson) {
        processJson(req, res, config, context);
      } else {
        processXml(req, res, config, context);
      }
    } catch (HttpException ex) {
      // HttpExceptions thrown by generators are handled by GeneratorFailure and do not reach this
      // catch; this is the boundary for signals escaping before or after generator invocation.
      String message = Objects.requireNonNullElse(ex.getMessage(), "HTTP " + ex.getHttpCode());
      routeError(req, res, ex.getHttpCode(), message, ex);
    }
  }

  /**
   * Validates the media-type requirement for a matched {@code QUERY} request.
   *
   * <p>RFC 10008 requires the server to fail a QUERY request when its {@code Content-Type} field
   * is missing. Whether a present media type is supported remains specific to the matched
   * resource and is therefore validated by its generator.</p>
   */
  private boolean validateQueryContentType(HttpServletRequest req, HttpServletResponse res, HttpMethod method) {
    if (method != HttpMethod.QUERY) return true;
    String contentType = req.getContentType();
    if (contentType != null && !contentType.isBlank()) return true;
    routeError(req, res, HttpServletResponse.SC_BAD_REQUEST,
        "QUERY requests require a Content-Type header", null);
    return false;
  }

  /**
   * Handles requests whose service supports direct JSON output, bypassing the XSLT pipeline.
   */
  @SuppressWarnings("java:S3776") // sequential HTTP protocol steps; splitting would harm readability
  private void processJson(HttpServletRequest req, HttpServletResponse res, BerliozConfig config, ProcessingContext context)
      throws IOException {

    JsonResponse json = new JsonResponse(req, res, config, context.match, context.profile);
    if (context.serverTiming) json.enableServerTiming();

    // Indicate that the representation may vary depending on the encoding
    if (config.enableCompression()) {
      res.setHeader(HttpHeaders.VARY, HttpHeaders.ACCEPT_ENCODING);
    }

    // Compute the ETag for the request if cacheable and method is GET or HEAD
    String etag = null;
    boolean cacheable = context.errorCode == null && context.match.isCacheable()
        && (context.method == HttpMethod.GET || context.method == HttpMethod.HEAD);
    if (cacheable) {
      String etagJSON = json.getEtag();
      if (etagJSON != null) {
        etag = '"' + SHA256.hash(config.getETagSeed() + "~" + etagJSON) + '"';
        applyCacheHeaders(res, config, context.match, etag);

        // Check conditional request headers (may return 304 without generating content)
        if (!ConditionalRequests.checkIfHeaders(req, res, new ServiceInfo(etag))) return;

      } else {
        cacheable = false;
      }
    }

    if (!cacheable) applyNoCacheHeaders(res);

    // Generate JSON content
    long start = System.nanoTime();
    String content = json.generate();
    long end = System.nanoTime();
    if (context.profile && LOGGER.isInfoEnabled()) {
      LOGGER.info("JSON content generated in {} ms", ProfileFormat.format(end - start));
    }
    if (context.serverTiming) {
      ServerTimingHeader.addMetricNano(res, "json", "JSON Response", end - start);
    }

    // Examine status
    ContentStatus status = json.getStatus();
    int statusCode = resolveStatusCode(context.errorCode, json.getStatusCode());
    res.setStatus(statusCode);

    // If errors occurred and should percolate
    if (routeGeneratorError(req, res, statusCode, json.getError())) return;

    // Redirection
    if (handleRedirect(req, res, status, json.getRedirectUrl())) return;

    // Apply generator response headers
    HttpResponses.setHeaders(res, json.getHeaders());

    // Write JSON — with optional GZip compression; use problem+json when a top-level problem was signalled
    ProblemDetails topLevelProblem = json.getProblem();
    String jsonMediaType = topLevelProblem != null ? "application/problem+json" : "application/json";
    res.setContentType(jsonMediaType);
    res.setCharacterEncoding(StandardCharsets.UTF_8.name());
    BerliozOutput jsonOutput = new JsonContent(content, jsonMediaType);
    writeOutput(req, res, jsonOutput, etag, StandardCharsets.UTF_8, config, context.includeContent);
  }

  /**
   * Handles requests via the XML content generation + XSLT pipeline (the original Berlioz path).
   */
  @SuppressWarnings("java:S3776") // sequential HTTP protocol steps; splitting would harm readability
  private void processXml(HttpServletRequest req, HttpServletResponse res, BerliozConfig config,
      ProcessingContext ctx) throws IOException {

    // Prepare the XML Response
    XmlResponse xml = new XmlResponse(req, res, config, ctx.match, ctx.profile);
    if (ctx.serverTiming) xml.enableServerTiming();

    // Identify the transformer; direct services bypass XSLT entirely
    XsltTransformer transformer = ctx.match.service().isDirect() ? null : config.getTransformer(ctx.match.service());
    long start = System.nanoTime();

    // Indicate that the representation may vary depending on the encoding
    if (config.enableCompression()) {
      res.setHeader(HttpHeaders.VARY, HttpHeaders.ACCEPT_ENCODING);
    }

    // Compute the ETag for the request if cacheable and methods GET or HEAD
    String etag = null;
    boolean cacheable = ctx.errorCode == null && ctx.match.isCacheable()
        && (ctx.method == HttpMethod.GET || ctx.method == HttpMethod.HEAD);
    if (cacheable) {
      String etagXML = xml.getEtag();
      if (etagXML != null) {
        String etagXSL = transformer != null? transformer.getEtag() : null;
        etag = '"'+ SHA256.hash(config.getETagSeed()+"~"+etagXML+"--"+etagXSL)+'"';

        // Update the headers (they should also be included in case of redirect)
        applyCacheHeaders(res, config, ctx.match, etag);

        // Check if the conditions specified in the optional If headers are satisfied.
        if (!ConditionalRequests.checkIfHeaders(req, res, new ServiceInfo(etag))) return;

      } else {
        cacheable = false;
      }
    }

    // Prevents caching
    if (!cacheable) applyNoCacheHeaders(res);

    // Generate the XML content
    String content = xml.generate();
    long end = System.nanoTime();
    if (ctx.profile && LOGGER.isInfoEnabled()) {
      LOGGER.info("Content generated in {} ms", ProfileFormat.format(end - start));
    }
    if (ctx.serverTiming) {
      ServerTimingHeader.addMetricNano(res,"xml", "XML Response", end - start);
    }

    // Examine the status
    ContentStatus status = xml.getStatus();
    int statusCode = resolveStatusCode(ctx.errorCode, xml.getStatusCode());
    res.setStatus(statusCode);

    // If errors occurred and should percolate
    if (routeGeneratorError(req, res, statusCode, xml.getError())) return;

    // Redirection (Beta)
    if (handleRedirect(req, res, status, xml.getRedirectURL())) return;

    // Apply response headers set by generators (last-writer-wins per name).
    HttpResponses.setHeaders(res, xml.getHeaders());

    // Produce the output (XSLT transform or pass through raw XML)
    BerliozOutput result;
    try {
      result = executeTransform(content, req, xml, transformer, res, config, ctx);
    } catch (XsltTransformException ex) {
      handleTransformFailure(req, res, ex);
      return;
    }

    // Resolve and validate encoding from XSLT output; canonical name is safe for HTTP headers
    Charset charset = resolveCharset(result.getEncoding());
    res.setContentType(result.getMediaType());
    res.setCharacterEncoding(charset.name());

    // Write the response body, applying GZip compression when appropriate
    writeOutput(req, res, result, etag, charset, config, ctx.includeContent);
  }

  /**
   * Returns the method used to find the service for this request.
   *
   * <p>An error is dispatched with the method of the request that failed, but the error page is a
   * resource to read: when rendering an error, the service is looked up as {@code GET} (or
   * {@code HEAD}), so that the error page of a {@code POST} or {@code PUT} request is found instead
   * of being answered with {@code 405 Method Not Allowed}.
   */
  private static HttpMethod lookupMethod(HttpServletRequest req, HttpMethod method) {
    boolean renderingError = req.getAttribute(RequestDispatcher.ERROR_STATUS_CODE) != null;
    if (!renderingError || method == HttpMethod.HEAD) return method;
    return HttpMethod.GET;
  }

  /**
   * Returns the service matching {@code path} and {@code method}, falling back to GET when the
   * global option {@link BerliozOption#HTTP_GET_VIA_POST} allows POST requests to be treated as GET
   * (backward compatibility).
   */
  @SuppressWarnings("removal") // HTTP_GET_VIA_POST removed in 1.0; fallback path guarded here until then
  private static @Nullable MatchingService findMatch(ServiceRegistry services, String path, HttpMethod method) {
    // No matching service (backward compatibility)
    MatchingService match = services.get(path, method);
    if (match == null && method == HttpMethod.POST && GlobalSettings.has(BerliozOption.HTTP_GET_VIA_POST)) {
      match = services.get(path, HttpMethod.GET);
    }
    return match;
  }

  /**
   * Sends the appropriate error response when no service matches the request. For non-safe
   * methods Berlioz first checks whether the path is known for other methods and replies with
   * {@code 405 Method Not Allowed} instead of {@code 404} when it is. {@code GET}, {@code HEAD},
   * and {@code QUERY} are treated as safe/idempotent and always receive a plain {@code 404}.
   */
  private void handleNoMatch(HttpServletRequest req, HttpServletResponse res,
      ServiceRegistry services, String path, HttpMethod method) {
    // If the method is not safe/idempotent, look if the path matches any other method (just in case)
    if (!(method == HttpMethod.HEAD || method == HttpMethod.GET || method == HttpMethod.QUERY)) {
      List<String> methods = services.allows(path);
      if (!methods.isEmpty()) {
        String allowed = HttpResponses.allow(methods);
        res.setHeader(HttpHeaders.ALLOW, allowed);
        routeError(req, res, HttpServletResponse.SC_METHOD_NOT_ALLOWED, "Only the following are allowed: " + allowed, null);
        return;
      }
    }
    routeError(req, res, HttpServletResponse.SC_NOT_FOUND, RESOURCE_NOT_FOUND, null);
  }

  /**
   * Writes the standard cache-control headers for a cacheable response: {@code Expires},
   * {@code Cache-Control}, and {@code ETag}. The cache-control value is taken from the service
   * definition when present, otherwise from the global configuration.
   */
  private static void applyCacheHeaders(HttpServletResponse res, BerliozConfig config, MatchingService match, String etag) {
    res.setDateHeader(HttpHeaders.EXPIRES, config.getExpiryDate());
    String cc = match.service().cache();
    if (cc.isEmpty()) cc = config.getCacheControl();
    res.setHeader(HttpHeaders.CACHE_CONTROL, toSafeHeader(cc));
    res.setHeader(HttpHeaders.ETAG, etag);
  }

  /**
   * Writes the standard cache-control headers that prevent caching.
   */
  private static void applyNoCacheHeaders(HttpServletResponse res) {
    res.setDateHeader(HttpHeaders.EXPIRES, 0);
    res.setHeader(HttpHeaders.CACHE_CONTROL, "no-cache");
  }

  /**
   * Resolves the effective HTTP status code, allowing servlet error dispatches to override the
   * generator status without boxing the fallback value.
   */
  private static int resolveStatusCode(@Nullable Integer errorCode, int generatedStatusCode) {
    return errorCode != null ? errorCode : generatedStatusCode;
  }

  /**
   * Routes an error when a generator threw an exception and the global option
   * {@link BerliozOption#ERROR_GENERATOR_CATCH} is not set.
   *
   * @return {@code true} when the error was routed and the caller must return immediately.
   */
  private boolean routeGeneratorError(HttpServletRequest req, HttpServletResponse res,
      int statusCode, @Nullable Exception error) {
    if (error == null || GlobalSettings.has(BerliozOption.ERROR_GENERATOR_CATCH)) return false;
    routeError(req, res, statusCode, "The service failed because of errors thrown by generators", error);
    return true;
  }

  /**
   * Sends a redirect (or a {@code 400} when the URL is unsafe) when the content status indicates
   * a redirect.
   *
   * @return {@code true} when a redirect was handled and the caller must return immediately.
   */
  private boolean handleRedirect(HttpServletRequest req, HttpServletResponse res,
      ContentStatus status, @Nullable String url) {
    if (!ContentStatus.isRedirect(status)) return false;
    if (HttpRequests.isSafeRedirectURL(url, req)) {
      if (LOGGER.isDebugEnabled()) {
        LOGGER.debug("Redirecting to: {} with {}", redirectForLog(url), status.code());
      }
      res.reset();
      res.setStatus(status.code());
      res.setHeader("Location", res.encodeRedirectURL(url));
    } else {
      LOGGER.warn("Blocked unsafe redirect URL: {}", redirectForLog(url)); // NOSONAR warn is normally enabled
      routeError(req, res, HttpServletResponse.SC_BAD_REQUEST, "Invalid redirect URL", null);
    }
    return true;
  }

  /**
   * Resolves the charset from the XSLT output encoding name, falling back to UTF-8 when the name
   * is not recognised by the JVM.
   */
  private static Charset resolveCharset(String encoding) {
    try {
      return Charset.forName(encoding);
    } catch (UnsupportedCharsetException ex) {
      LOGGER.warn("Unsupported encoding '{}' from XSLT output, falling back to UTF-8", encoding);
      return StandardCharsets.UTF_8;
    }
  }

  /**
   * Processes Berlioz control parameters from the request, applying the requested reload scopes
   * in order, and returns the (possibly updated) profile flag.
   *
   * @param req     The HTTP servlet request.
   * @param res     The HTTP servlet response (reports the applied scopes).
   * @param config  The Berlioz configuration.
   * @param loader  The service loader (might be marked for reload).
   * @param profile Whether profiling was already enabled via global settings.
   * @return {@code true} if profiling should be active for this request.
   */
  private boolean applyBerliozControl(HttpServletRequest req, HttpServletResponse res, BerliozConfig config,
      ServiceLoader loader, boolean profile) {
    if (!ControlAuthorization.hasControl(req)) return profile;

    Set<ReloadScope> scopes = ReloadScope.fromRequest(req);

    // Reload the global configuration from disk
    if (scopes.contains(ReloadScope.CONFIG)) { GlobalSettings.load(); }

    // Mark the service configuration for replacement after a complete candidate has been built
    if (scopes.contains(ReloadScope.SERVICES)) { loader.requestReload(); }

    // Clear the XSLT cache if requested
    if (scopes.contains(ReloadScope.XSLT)) { XsltTransformer.clearAllCache(); }

    // Allow ETags to be reset so clients must revalidate
    if (scopes.contains(ReloadScope.ETAGS)) { config.resetETagSeed(); }

    // Reload the rules of every redirect and relocation filter on their next request; report the
    // scope only if a filter has rules to reload
    if (scopes.contains(ReloadScope.REDIRECTS)) {
      MappingFilters.requestReload(req);
      if (!MappingFilters.hasConfiguredFilter()) scopes.remove(ReloadScope.REDIRECTS);
    }

    // Report the applied scopes
    ReloadScope.reportApplied(req, res, scopes);

    // Profile flag can also be enabled per-request via URL parameter
    return profile || isTrue(req.getParameter(ControlParameter.BERLIOZ_PROFILE.parameter()));
  }

  /**
   * Applies the XSLT transformer to the XML content or returns the raw XML when no transformer
   * is configured. Also records profiling and server-timing metrics when enabled.
   *
   * @param content     The XML content to transform.
   * @param req         The HTTP servlet request (passed through to the transformer).
   * @param xml         The XML response (provides the matched service and any problem details).
   * @param transformer The transformer to use, or {@code null} to pass XML through unchanged.
   * @param res         The HTTP servlet response (used for server-timing headers).
   * @param config      The Berlioz configuration (provides expected media type).
   * @param ctx         The processing context (provides profile and server-timing flags).
   * @return The transformed (or raw XML) output.
   */
  private BerliozOutput executeTransform(String content, HttpServletRequest req, XmlResponse xml,
                                         @Nullable XsltTransformer transformer, HttpServletResponse res,
                                         BerliozConfig config, ProcessingContext ctx) throws XsltTransformException {
    // Direct service with a problem response: return problem+xml, or apply failsafe stylesheet for
    // non-XML media types (e.g. text/html endpoints) so the client receives a rendered error page.
    if (transformer == null) {
      if (xml.getProblem() != null && !Xml.isXmlMediaType(config.getMediaType())) {
        URL failsafeUrl = ErrorHandlerServlet.resolveErrorStylesheet();
        if (failsafeUrl != null) {
          return new XmlContent(XsltTransformer.transformFailSafe(content, failsafeUrl), config.getMediaType());
        }
      }
      // Note we fall back on application/xml, because browsers don't show the response if
      // set to `application/problem+xml`
      return new XmlContent(content);
    }

    XsltTransformResult result = transformer.transformOrThrow(content, req, xml.getService());
    if (ctx.profile && LOGGER.isInfoEnabled()) {
      LOGGER.info("XSLT Transformation {} ms", ProfileFormat.format(result.time()));
    }
    if (ctx.serverTiming) {
      ServerTimingHeader.addMetricNano(res, "xslt", "XSLT Transform", result.time());
    }
    return result;
  }

  /** Gives application error handling one attempt, then uses the terminal built-in renderer. */
  private void handleTransformFailure(HttpServletRequest req, HttpServletResponse res, XsltTransformException ex) {
    Object depth = req.getAttribute(ErrorHandlerServlet.ERROR_RENDERING_DEPTH);
    boolean renderingError = req.getAttribute(RequestDispatcher.ERROR_STATUS_CODE) != null
        || depth instanceof Integer && ((Integer) depth) > 0;
    if (renderingError) {
      LOGGER.error("XSLT failed while rendering an error; using terminal fail-safe", ex);
      Object originalAttribute = req.getAttribute(ErrorHandlerServlet.ORIGINAL_ERROR_EXCEPTION);
      if (!(originalAttribute instanceof Throwable)) {
        originalAttribute = ErrorHandlerServlet.getErrorException(req);
      }
      Throwable original = originalAttribute instanceof Throwable ? (Throwable) originalAttribute : ex;
      req.setAttribute(ErrorHandlerServlet.ORIGINAL_ERROR_EXCEPTION, original);
      Object existingCode = req.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
      int status = existingCode instanceof Integer
          ? (Integer) existingCode : HttpServletResponse.SC_INTERNAL_SERVER_ERROR;
      Object existingMessage = req.getAttribute(RequestDispatcher.ERROR_MESSAGE);
      String message = existingMessage instanceof String
          ? (String) existingMessage : "XSLT failed while rendering an error";
      ErrorHandlerServlet.prepareErrorAttributes(req, getBerliozConfig().getName(), status, message, original,
          getBerliozConfig().getMediaType(), false);
      try {
        ErrorHandlerServlet.handleTerminal(req, res);
      } catch (IOException io) {
        LOGGER.error("Terminal XSLT error response failed", io);
      }
      return;
    }
    req.setAttribute(ErrorHandlerServlet.ERROR_RENDERING_DEPTH, 1);
    req.setAttribute(ErrorHandlerServlet.ORIGINAL_ERROR_EXCEPTION, ex);
    routeError(req, res, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
        "The service failed during XSLT transformation", ex);
  }

  /**
   * Writes the response body, applying GZip compression when the configuration and the client
   * support it and the content meets {@link #COMPRESSION_THRESHOLD}. For HEAD requests
   * ({@code includeContent = false}) only the {@code Content-Length} header is written without a
   * body.
   *
   * @param req            The HTTP servlet request.
   * @param res            The HTTP servlet response.
   * @param result         The output to write.
   * @param etag           The current ETag (updated to its GZip variant when compressed), or {@code null}.
   * @param charset        The character set to use for encoding length calculations.
   * @param config         The Berlioz configuration (controls compression eligibility).
   * @param includeContent Whether to write a response body (false for HEAD requests).
   * @throws IOException For any I/O error while writing to the response.
   */
  private void writeOutput(HttpServletRequest req, HttpServletResponse res, BerliozOutput result,
      @Nullable String etag, Charset charset, BerliozConfig config, boolean includeContent) throws IOException {

    // Only attempt compression when the config enables it, the media type is compressible and the
    // content is large enough for compression to be worthwhile. Char count is a safe lower bound
    // on encoded byte length (every supported charset uses at least 1 byte per char), so it gates
    // the decision without a full encode pass.
    boolean compressible = config.enableCompression() && HttpResponses.isCompressible(result.getMediaType())
        && result.content().length() >= COMPRESSION_THRESHOLD;
    if (compressible && HttpRequests.acceptsGZipCompression(req)) {
      byte[] compressed = ResourceCompressor.compress(result.content(), charset);
      if (compressed.length > 0) {
        res.setIntHeader(HttpHeaders.CONTENT_LENGTH, compressed.length);
        res.setHeader(HttpHeaders.CONTENT_ENCODING, "gzip");
        // ETag must reflect the encoding; replace it with the GZip variant
        if (etag != null) {
          res.setHeader(HttpHeaders.ETAG, ETags.getETagForGZip(etag));
        }
        if (includeContent) {
          ServletOutputStream out = res.getOutputStream();
          out.write(compressed);
          out.flush();
        }
        return; // Compressed output written; nothing more to do
      }
      // Compression produced no bytes (e.g. content was empty) — fall through to uncompressed
    }

    // Write uncompressed: body for GET, or just Content-Length for HEAD
    if (includeContent) {
      PrintWriter out = res.getWriter();
      out.print(result.content());
      out.flush();
    } else {
      // HEAD: report the length the client would receive without sending a body
      HttpResponses.setContentLength(res, result.content(), charset);
    }
  }

  /**
   * Routes the specified error through the configured error handling mechanism.
   *
   * @param req     The HTTP Servlet request.
   * @param res     The HTTP Servlet response.
   * @param code    The HTTP status response code.
   * @param message The message for the message.
   * @param ex      Any caught exception (might be <code>null</code>).
   */
  private void routeError(HttpServletRequest req, HttpServletResponse res, int code, String message, @Nullable Exception ex) {
    // Is Berlioz already handling an error? (set by the servlet container per javax.servlet error dispatch contract)
    Integer error = (Integer) req.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);

    int statusCode = Math.max(100, Math.min(599, error != null ? error : code));
    boolean sendToContainer = error == null && !GlobalSettings.has(BerliozOption.ERROR_HANDLER);
    prepareErrorAttributes(req, statusCode, message, ex, sendToContainer);

    if (sendToContainer) {
      logError(req, code, message, ex, "Berlioz sending error to Web container {} [{}]");
      try {
        res.sendError(statusCode, message);
      } catch (IOException e) {
        LOGGER.error("Failed to send error {} [{}] to client", message, code, e);
      }
      return;
    }

    // For JSON-configured servlets with ERROR_HANDLER=true, produce application/problem+json directly
    // instead of dispatching to ErrorHandlerServlet (which always renders XML/HTML). Unconditional:
    // there was never a legacy JSON representation, so the deprecated ERROR_PROBLEM_FORMAT=false
    // escape hatch (which only restores the legacy XML/HTML output) does not apply to JSON.
    if (error == null && Json.isJsonMediaType(getBerliozConfig().getMediaType())) {
      DetailLevel level = DetailLevel.parse(GlobalSettings.get(BerliozOption.ERROR_DETAIL));
      ProblemDetails problem = Problems.forHttpError(code, message, extractErrorId(req, ex), ex, level);
      logError(req, code, message, ex, "Berlioz sending problem JSON {} [{}]");
      writeProblemJson(res, problem, HttpException.headersIn(ex));
      return;
    }

    dispatchError(req, res, code, message, ex);
  }

  private void prepareErrorAttributes(HttpServletRequest req, int statusCode, String message, @Nullable Throwable ex,
      boolean sendToContainer) {
    ErrorHandlerServlet.prepareErrorAttributes(req, getBerliozConfig().getName(), statusCode, message, ex,
        getBerliozConfig().getMediaType(), sendToContainer);
  }

  /**
   * Returns the Berlioz error ID from the current exception or request attributes, if available.
   */
  private static @Nullable String extractErrorId(HttpServletRequest req, @Nullable Exception ex) {
    ErrorID id = ex instanceof BerliozException ? ((BerliozException) ex).id() : null;
    if (id != null) return id.id();
    Object attribute = req.getAttribute(ErrorHandlerServlet.BERLIOZ_ERROR_ID);
    return attribute instanceof String ? (String) attribute : null;
  }

  /**
   * Forwards the error to the registered handler or falls back to the built-in handler.
   */
  private void dispatchError(HttpServletRequest req, HttpServletResponse res, int code, String message, @Nullable Exception ex) {
    RequestDispatcher handler = this.errorHandler;
    try {
      if (handler != null) {
        logError(req, code, message, ex, "Berlioz forwarding error {} [{}] to handler");
        handler.forward(req, res);
      } else {
        logError(req, code, message, ex, "Berlioz handling error {} [{}] internally");
        new ErrorHandlerServlet().handle(req, res);
      }
    } catch (IOException | ServletException | RuntimeException e) {
      LOGGER.error("Failed to dispatch error response {} [{}]", message, code, e);
      if (!res.isCommitted()) {
        try {
          ErrorHandlerServlet.handleTerminal(req, res);
        } catch (IOException terminal) {
          LOGGER.error("Terminal error response also failed", terminal);
        }
      }
    }
  }

  /**
   * Writes a complete {@code application/problem+json} response directly to {@code res}.
   *
   * <p>{@code extraHeaders} (e.g. {@code Retry-After} from an {@link HttpException}) is applied
   * first so the framework-owned {@code Content-Type} set afterward always wins on a name clash.
   */
  private static void writeProblemJson(HttpServletResponse res, ProblemDetails problem, Map<String, String> extraHeaders) {
    try {
      String content = problem.toJson();
      HttpResponses.setHeaders(res, extraHeaders);
      res.setStatus(problem.status());
      res.setContentType("application/problem+json");
      res.setCharacterEncoding(StandardCharsets.UTF_8.name());
      HttpResponses.setContentLength(res, content, StandardCharsets.UTF_8);
      res.setDateHeader(HttpHeaders.DATE, System.currentTimeMillis());
      res.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
      PrintWriter out = res.getWriter();
      out.print(content);
      out.flush();
    } catch (IOException e) {
      LOGGER.error("Failed to write problem JSON response for status {}", problem.status(), e);
    }
  }

  /**
   * Logs an error routed by Berlioz at a level that reflects who caused it.
   *
   * <ul>
   *   <li>A server error (5xx) is logged at {@code ERROR} with its exception.</li>
   *   <li>A rejected method ({@code 405}, or the {@code 501} of an unknown method) is logged at
   *     {@code WARN}: rare in legitimate traffic, it points to a misconfiguration or to probing.</li>
   *   <li>Any other client error (4xx) is logged at {@code INFO}: it is part of normal traffic,
   *     and the container's access log already records it.</li>
   * </ul>
   *
   * <p>The errors caused by the client name the method and path requested; their exception, such
   * as an {@code HttpException} thrown by a generator, is only logged at {@code DEBUG}.</p>
   */
  private static void logError(HttpServletRequest req, int code, String message, @Nullable Exception ex, String format) {
    boolean rejectedMethod = isRejectedMethod(req, code);
    if (code >= HttpServletResponse.SC_INTERNAL_SERVER_ERROR && !rejectedMethod) {
      LOGGER.error(format, message, code, ex);
      return;
    }
    String logged = message + " (" + requestLineForLog(req) + ")";
    if (rejectedMethod) {
      LOGGER.warn(format, logged, code);
    } else {
      LOGGER.info(format, logged, code);
    }
    if (ex != null) {
      LOGGER.debug("Cause of error {} [{}]", message, code, ex);
    }
  }

  /**
   * Indicates whether the error rejects the method of the request: a {@code 405}, or the
   * {@code 501} of a method that Berlioz does not support. A {@code 501} returned for a supported
   * method, such as one thrown by a generator, is not.
   */
  private static boolean isRejectedMethod(HttpServletRequest req, int code) {
    return code == HttpServletResponse.SC_METHOD_NOT_ALLOWED
        || code == HttpServletResponse.SC_NOT_IMPLEMENTED && toHttpMethod(req.getMethod()) == null;
  }

  /**
   * Returns the method and path of the request, without the query string, safe to write to a log:
   * both come from the client, so control characters are escaped and their length is limited.
   */
  static String requestLineForLog(HttpServletRequest req) {
    return safeForLog(req.getMethod(), MAX_LOGGED_METHOD_LENGTH) + ' '
        + safeForLog(req.getRequestURI(), MAX_LOGGED_PATH_LENGTH);
  }

  /**
   * Returns a redirect URL safe to write to a log. It may be built from request parameters, such
   * as a {@code next} parameter, so the value of every query parameter and any user information
   * are redacted, control characters are escaped and its length is limited.
   */
  static String redirectForLog(@Nullable String url) {
    if (url == null) return "";
    return safeForLog(Redaction.redactUriPattern(url), MAX_LOGGED_URL_LENGTH);
  }

  /**
   * Escapes the control and line separator characters of a value as Java Unicode escapes, so that it
   * cannot forge log lines, and truncates it to {@code max} characters, followed by {@code ...} when it is longer.
   */
  static String safeForLog(@Nullable String value, int max) {
    if (value == null) return "";
    int length = Math.min(value.length(), max);
    StringBuilder out = new StringBuilder(length + 8);
    for (int i = 0; i < length; i++) {
      char c = value.charAt(i);
      if (Character.isISOControl(c) || c == '\u2028' || c == '\u2029') {
        out.append(String.format("\\u%04x", (int) c));
      } else {
        out.append(c);
      }
    }
    if (value.length() > max) out.append("...");
    return out.toString();
  }

  /**
   * @param parameter the parameter value to check.
   * @return <code>true</code> if the parameter value is equal to "true";
   *         <code>false</code> for any other value.
   */
  private boolean isTrue(@Nullable String parameter) {
    return "true".equals(parameter);
  }

  private void logIOError(HttpServletRequest req, IOException ex) {
    LOGGER.debug("I/O error processing {} {} - likely a client disconnect", req.getMethod(), req.getRequestURI(), ex);
  }

  private BerliozConfig getBerliozConfig() {
    return Objects.requireNonNull(this.berliozConfig, "Berlioz is not configured!");
  }

  private ServiceRegistry getServiceRegistry() {
    return Objects.requireNonNull(this.serviceRegistry, "Berlioz services are not configured!");
  }

  // Private internal classes
  // ==============================================================================================

  /**
   * Bundles the per-request processing flags resolved once in {@link #process} and shared between
   * {@link #processJson} and {@link #processXml}, reducing the number of parameters on those
   * methods.
   */
  private static final class ProcessingContext {

    final MatchingService match;
    final HttpMethod method;
    final @Nullable Integer errorCode;
    final boolean profile;
    final boolean serverTiming;
    final boolean includeContent;

    ProcessingContext(MatchingService match, HttpMethod method, @Nullable Integer errorCode,
        boolean profile, boolean serverTiming, boolean includeContent) {
      this.match = match;
      this.method = method;
      this.errorCode = errorCode;
      this.profile = profile;
      this.serverTiming = serverTiming;
      this.includeContent = includeContent;
    }
  }

  /**
   * Provide simple entity information for the service.
   */
  private static final class ServiceInfo implements EntityInfo {

    /**
     * The wrapped ETag
     */
    private final String etag;

    /**
     * Creates a new service info instance.
     *
     * @param etag The etag.
     */
    public ServiceInfo(String etag) {
      this.etag = etag;
    }

    /**
     * @return the etag for this service.
     */
    @Override
    public String getETag() {
      return this.etag;
    }

    /**
     * @return Always "text/html".
     */
    @Override
    public String getMimeType() {
      return "text/html";
    }

    /**
     * @return Always -1 as we use the etag for caching.
     */
    @Override
    public long getLastModified() {
      return -1;
    }

  }

  private static String toSafeHeader(String value) {
    return value.replaceAll("[\\r\\n]", " ");
  }
}
