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
package org.pageseeder.berlioz.servlet;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.Beta;
import org.pageseeder.berlioz.BerliozErrorID;
import org.pageseeder.berlioz.BerliozException;
import org.pageseeder.berlioz.BerliozOption;
import org.pageseeder.berlioz.GlobalSettings;
import org.pageseeder.berlioz.content.BerliozGenerator;
import org.pageseeder.berlioz.content.Cacheable;
import org.pageseeder.berlioz.content.ContentStatus;
import org.pageseeder.berlioz.content.GeneratorListener;
import org.pageseeder.berlioz.content.Request;
import org.pageseeder.berlioz.error.HttpException;
import org.pageseeder.berlioz.error.InvalidParameterException;
import org.pageseeder.berlioz.error.UpstreamException;
import org.pageseeder.berlioz.content.MatchingService;
import org.pageseeder.berlioz.content.Parameter;
import org.pageseeder.berlioz.content.Response;
import org.pageseeder.berlioz.content.Service;
import org.pageseeder.berlioz.http.HttpHeaders;
import org.pageseeder.berlioz.http.ServerTimingHeader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Package-private utilities shared between {@link XmlResponse} and {@link JsonResponse}.
 *
 *
 * @author Christophe Lauret
 *
 * @version 0.14.10
 * @since 0.13.2
 */
final class GeneratorDispatch {

  private static final Logger LOGGER = LoggerFactory.getLogger(GeneratorDispatch.class);

  private static final AtomicReference<@Nullable GeneratorListener> listener = new AtomicReference<>(null);

  private GeneratorDispatch() {}

  /**
   * Headers that generators must not set — owned by the framework, service config, or security layer.
   * Any header in this set will be logged as a warning and dropped when a generator tries to set it.
   *
   * <p>Lookups are case-insensitive because HTTP header names are case-insensitive (RFC 9110 §5.1).</p>
   */
  static final Set<String> FRAMEWORK_HEADERS;
  static {
    TreeSet<String> s = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    Collections.addAll(s,
        HttpHeaders.LOCATION,           // use Response.redirect()
        HttpHeaders.ETAG,               // use Cacheable interface
        HttpHeaders.LAST_MODIFIED,      // framework caching concern
        HttpHeaders.CACHE_CONTROL,      // service-level cache="" attribute
        HttpHeaders.EXPIRES,            // framework caching concern
        HttpHeaders.VARY,               // framework content-negotiation concern
        HttpHeaders.SET_COOKIE,         // security layer, not generator scope
        HttpHeaders.CONTENT_LENGTH,     // computed from the final output
        HttpHeaders.CONTENT_ENCODING,   // compression layer (BerliozOption.HTTP_COMPRESSION)
        HttpHeaders.TRANSFER_ENCODING,  // container concern
        HttpHeaders.SERVER,             // container concern
        HttpHeaders.DATE                // container concern
    );
    FRAMEWORK_HEADERS = Collections.unmodifiableSet(s);
  }

  /**
   * Creates the list of per-generator HTTP requests for a matched service.
   */
  static List<HttpContentRequest> configure(CoreHttpRequest core, MatchingService match) {
    Map<String, List<String>> common = HttpRequestWrapper.toParameters(core.request(), match.result());
    Map<String, String> firstValues = null; // only needed for generators with configured parameters
    Service service = match.service();
    List<HttpContentRequest> requests = new ArrayList<>();
    for (BerliozGenerator generator : service.generators()) {
      List<Parameter> configured = service.parameters(generator);
      Map<String, List<String>> parameters = common;
      if (!configured.isEmpty()) {
        if (firstValues == null) firstValues = firstValues(common);
        parameters = generatorParameters(common, firstValues, configured);
      }
      requests.add(new HttpContentRequest(core, parameters, generator, service, requests.size()));
    }
    return requests;
  }

  /** Resolve placeholders against the common values before any generator-specific replacements. */
  private static Map<String, List<String>> generatorParameters(Map<String, List<String>> common,
      Map<String, String> firstValues, List<Parameter> configured) {
    Map<String, List<String>> parameters = new HashMap<>(common);
    for (Parameter parameter : configured) {
      parameters.put(parameter.name(), List.of(parameter.value(firstValues)));
    }
    return parameters;
  }

  /**
   * Returns the first value of each parameter, used to resolve the parameters configured on a generator.
   */
  private static Map<String, String> firstValues(Map<String, List<String>> parameters) {
    Map<String, String> first = new HashMap<>();
    parameters.forEach((name, values) -> {
      if (!values.isEmpty()) first.put(name, values.get(0));
    });
    return first;
  }

  /**
   * Wraps any exception in a {@link BerliozException}, assigning a default error ID if absent.
   */
  static BerliozException toBerliozException(Exception ex) {
    if (ex instanceof BerliozException) {
      BerliozException bex = (BerliozException) ex;
      if (bex.id() == null) bex.setId(BerliozErrorID.GENERATOR_ERROR_UNFORCED);
      return bex;
    }
    if (ex instanceof InvalidParameterException) {
      InvalidParameterException ipe = (InvalidParameterException) ex;
      return new BerliozException("Invalid parameter '" + ipe.getParameterName() + "': " + ipe.getMessage(),
          ipe, BerliozErrorID.INVALID_PARAMETER);
    }
    if (ex instanceof UpstreamException) {
      UpstreamException ue = (UpstreamException) ex;
      String service = ue.getUpstreamService();
      String msg = service != null
          ? "Upstream service '" + service + "' unavailable: " + ue.getMessage()
          : "Upstream service unavailable: " + ue.getMessage();
      return new BerliozException(msg, ue, BerliozErrorID.UPSTREAM_ERROR);
    }
    if (ex instanceof HttpException) {
      HttpException he = (HttpException) ex;
      return new BerliozException("HTTP signal " + he.getHttpCode() + ": " + he.getMessage(),
          he, BerliozErrorID.HTTP_SIGNAL);
    }
    return new BerliozException("Unexpected exception caught", ex, BerliozErrorID.GENERATOR_ERROR_UNCHECKED);
  }

  /**
   * Applies generator response headers to the accumulator, warning and dropping any header that
   * belongs to the framework rather than generators.
   */
  static void accumulateHeaders(BerliozGenerator generator, Response response, Map<String, String> target) {
    response.headers().forEach((name, value) -> {
      if (FRAMEWORK_HEADERS.contains(name)) {
        LOGGER.warn("Generator {} set header '{}' which is managed by the framework — ignoring",
            generator.getClass().getName(), name);
      } else {
        target.remove(name); // keep the spelling of the last name, not only its value
        target.put(name, value);
      }
    });
  }

  /**
   * Returns the headers of the {@link HttpException} in the cause chain, for a response written by
   * the error handling, without those that belong to the framework.
   *
   * <p>They are dropped silently: {@link #accumulateHeaders} already logged a warning, with the name
   * of the generator, when the exception was thrown by one.
   */
  static Map<String, String> errorHeaders(@Nullable Throwable throwable) {
    Map<String, String> headers = new HashMap<>(HttpException.headersIn(throwable));
    headers.keySet().removeIf(FRAMEWORK_HEADERS::contains);
    return headers;
  }

  /**
   * Applies a generator's outcome and headers, then records timing and notifies the listener.
   * A null metric name disables Server-Timing reporting. Output assembly stays with the caller.
   */
  static void complete(HttpContentRequest request, Response response, Service service,
      GeneratorOutcome outcome, Map<String, String> headers, @Nullable String metricName,
      long processTime) {
    BerliozGenerator generator = request.generator();
    ContentStatus status = response.status();
    outcome.handleStatus(response, generator, service);
    accumulateHeaders(generator, response, headers);
    if (metricName != null) {
      String safeName = service.name(generator).replaceAll("[^!#$%&'*+\\-.^_`|~0-9a-zA-Z]", "_");
      ServerTimingHeader.addMetricNano(request.getHttpResponse(), metricName, "Source " + safeName,
          request.getProfileEtag() + processTime);
    }
    GeneratorListener currentListener = getListener();
    if (currentListener != null) {
      currentListener.generate(service, generator, status, request.getProfileEtag(), processTime);
    }
  }

  /**
   * Sets the global {@link GeneratorListener}. Pass {@code null} to clear any existing listener.
   *
   * @param l the listener to install, or {@code null} to remove the current one
   */
  @Beta
  static void setListener(@Nullable GeneratorListener l) {
    listener.set(l);
  }

  /**
   * Returns the currently installed {@link GeneratorListener}, or {@code null} if none is set.
   *
   * @return the current listener, or {@code null}
   */
  @Beta
  static @Nullable GeneratorListener getListener() {
    return listener.get();
  }

  /**
   * Returns {@code true} if error responses should use the RFC 9457 {@code <problem>} XML
   * format rather than the legacy {@code <error>} format.
   *
   * <p>Controlled by {@link BerliozOption#ERROR_PROBLEM_FORMAT}. Defaults to {@code true}
   * (problem format enabled); opt out by explicitly setting the option to {@code false}.
   */
  @SuppressWarnings("removal") // ERROR_PROBLEM_FORMAT removed in 1.0; always true then
  static boolean useProblemFormat() {
    return GlobalSettings.has(BerliozOption.ERROR_PROBLEM_FORMAT);
  }

  /**
   * Combines generator ETags in request order, retaining a trailing slash after each tag.
   * Returns {@code null} if the service or any generator is not cacheable, or if any
   * generator returns a null or empty ETag or fails to compute one.
   */
  static @Nullable String combineETags(Service service, List<HttpContentRequest> requests,
      Map<Integer, String> etags) {
    if (!service.isCacheable()) return null;
    StringBuilder etag = new StringBuilder();
    for (HttpContentRequest request : requests) {
      if (!(request.generator() instanceof Cacheable)) return null;
      String localTag = retrieveETag(request, etags);
      if (localTag.isEmpty()) return null;
      etag.append(localTag).append('/');
    }
    return etag.toString();
  }

  /**
   * Returns the cached ETag for the given request, computing and caching it on first call.
   *
   * <p>Returns an empty string when the generator is not {@link Cacheable}, returns {@code null}
   * or an empty ETag, or throws a {@link RuntimeException} while computing its ETag. Exceptions
   * are logged and the empty result is cached for this request, disabling response caching and
   * allowing content generation to continue. This includes {@link HttpException}: its HTTP
   * status and headers are not applied here.
   *
   * <p>ETag computation is a best-effort caching hook, not an HTTP short-circuit mechanism.
   * Content generation has its own error handling and need not reproduce an ETag failure.
   */
  static String retrieveETag(HttpContentRequest request, Map<Integer, String> etags) {
    Integer key = request.order();
    String cached = etags.get(key);
    if (cached != null) return cached;
    BerliozGenerator generator = request.generator();
    String etag = null;
    if (generator instanceof Cacheable) {
      long start = System.nanoTime();
      try {
        etag = ((Cacheable) generator).getETag((Request) request);
      } catch (RuntimeException ex) {
        LOGGER.warn("Generator {} threw {} while computing ETag; treating response as non-cacheable",
            generator.getClass().getName(), ex.getClass().getName(), ex);
      }
      long end = System.nanoTime();
      request.setProfileEtag(end - start);
    }
    String result = etag != null ? etag : "";
    etags.put(key, result);
    return result;
  }

}
