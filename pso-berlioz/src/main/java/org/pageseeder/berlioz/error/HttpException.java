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
package org.pageseeder.berlioz.error;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.http.HttpResponses;
import org.pageseeder.berlioz.http.HttpStatusCodes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Base class for exceptions that short-circuit generator execution with a specific HTTP status code.
 *
 * <p>These exceptions are flow-control signals, not programming errors. Stack trace capture is
 * suppressed so subclasses can be thrown on every request without the cost of walking the call stack.
 *
 * <p>The servlet layer catches any {@code HttpException}, calls {@link #toProblem()} to obtain the
 * RFC 9457 problem representation, then appends diagnostic detail (class, message, stack trace)
 * according to the {@code berlioz.errors.detail} configuration — never based on anything the
 * exception itself decides.
 *
 * <p>By default, the message is sent to the client as the {@code detail} of the problem, at every
 * {@code berlioz.errors.detail} level, so it must not contain internal details.
 *
 * <p>Berlioz provides two built-in subclasses for common cases:
 * <ul>
 *   <li>{@link InvalidParameterException} — 400 Bad Request</li>
 *   <li>{@link UpstreamException} — 502 Bad Gateway</li>
 * </ul>
 *
 * <h3>Registry pattern (recommended for application-level errors)</h3>
 * <p>Define typed {@link ProblemDetails} constants in a registry class and throw them via
 * {@link #of(ProblemDetails)}. No subclassing is needed and the framework controls all
 * diagnostic output:
 * <pre>{@code
 * // One-time definitions
 * static final ProblemDetails QUOTA_EXCEEDED = ProblemDetails.of(429)
 *     .type("urn:myapp:problem:quota-exceeded")
 *     .title("Rate Limit Exceeded");
 *
 * // In a generator
 * throw HttpException.of(QUOTA_EXCEEDED.detail("Daily limit reached for user " + userId));
 * }</pre>
 *
 * <h3>Subclassing (escape hatch)</h3>
 * <p>When the problem type and title are fixed for a given exception class, override
 * {@link #toProblem()} instead:
 * <pre>{@code
 * public class LegalHoldException extends HttpException {
 *   public LegalHoldException(String reason) { super(reason, 451); }
 *
 *   {@literal @}Override
 *   public ProblemDetails toProblem() {
 *     return ProblemDetails.of(451)
 *         .type("urn:myapp:problem:legal-hold")
 *         .title("Unavailable For Legal Reasons")
 *         .detail(getMessage());
 *   }
 * }
 * }</pre>
 *
 * @author Christophe Lauret
 *
 * @version 0.14.10
 * @since 0.13.5
 */
public abstract class HttpException extends RuntimeException {

  private static final long serialVersionUID = 1L;

  private static final Logger LOGGER = LoggerFactory.getLogger(HttpException.class);

  private static final int MAX_CAUSE_DEPTH = 100;

  private final int httpCode;

  // S1165: mutable by design — header() is a builder-style call made after construction, so the
  // field can't be final. Reassigned to a new immutable snapshot each time; see header() below.
  @SuppressWarnings("java:S1165")
  private @Nullable Map<String, String> headers;

  /** Whether an invalid problem was already logged: the problem can be requested more than once. */
  @SuppressWarnings("java:S1165") // log-once guard, set after construction; not part of the error's state
  private transient boolean invalidProblemLogged;

  /**
   * Creates an HTTP signal exception with the given message and HTTP status code.
   *
   * @param message  a description of the condition, sent to the client by default
   * @param httpCode the HTTP status code to send; must be in the range 400–599
   * @throws IllegalArgumentException if {@code httpCode} is outside 400–599
   */
  protected HttpException(String message, int httpCode) {
    super(message);
    this.httpCode = requireErrorCode(httpCode);
  }

  /**
   * Creates an HTTP signal exception with the given message, HTTP status code, and underlying cause.
   *
   * @param message  a description of the condition, sent to the client by default
   * @param httpCode the HTTP status code to send; must be in the range 400–599
   * @param cause    the exception that triggered this signal
   * @throws IllegalArgumentException if {@code httpCode} is outside 400–599
   */
  protected HttpException(String message, int httpCode, Throwable cause) {
    super(message, cause);
    this.httpCode = requireErrorCode(httpCode);
  }

  private static int requireErrorCode(int code) {
    if (code < 400 || code > 599) throw new IllegalArgumentException("HTTP signal code must be 400–599, got: " + code);
    return code;
  }

  /**
   * Suppresses stack trace capture — this exception is a request-level signal, not a bug.
   */
  @Override
  public synchronized Throwable fillInStackTrace() {
    return this;
  }

  /**
   * @return the HTTP status code that the servlet layer should use for the response
   */
  public final int getHttpCode() {
    return this.httpCode;
  }

  /**
   * Sets a response header to be sent alongside the problem body, for example {@code Retry-After}
   * on a 503 or 429 signal. Unlike {@link ProblemDetails}, which stays body-only per RFC 9457,
   * this is where transport-level metadata belongs.
   *
   * <p>Names are compared case-insensitively and the last value wins. Only
   * headers this exception genuinely owns belong here — headers managed by the framework, such as
   * {@code Location}, {@code Set-Cookie}, {@code Content-Length} or {@code Cache-Control}, are
   * ignored, and {@code Content-Type} is replaced by the servlet layer.</p>
   *
   * <p>Each call replaces the field with a new immutable snapshot rather than mutating a shared
   * collection in place — this exception is a request-scoped signal, not a value type, but a
   * stray concurrent call (e.g. against a cached/reused instance) can only lose an update, never
   * corrupt the map a concurrent {@link #headers()} caller is reading.</p>
   *
   * @param name  the header name
   * @param value the header value
   * @return this exception, for chaining at the throw site
   * @throws IllegalArgumentException if the header name or value is not valid for HTTP
   */
  public HttpException header(String name, String value) {
    Objects.requireNonNull(name, "name");
    Objects.requireNonNull(value, "value");
    if (!HttpResponses.isValidHeaderName(name))
      throw new IllegalArgumentException("Invalid HTTP header name");
    if (!HttpResponses.isValidHeaderValue(value))
      throw new IllegalArgumentException("Invalid HTTP header value for: " + name);
    Map<String, String> merged = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    Map<String, String> current = this.headers;
    if (current != null) merged.putAll(current);
    merged.remove(name); // keep the spelling of the last name, not only its value
    merged.put(name, value);
    this.headers = Collections.unmodifiableMap(merged);
    return this;
  }

  /**
   * Returns the response headers set on this exception via {@link #header(String, String)}.
   *
   * @return an unmodifiable map of header names to values; empty if none were set
   */
  public Map<String, String> headers() {
    return this.headers == null ? Map.of() : this.headers;
  }

  /**
   * Returns the RFC 9457 problem representation for this exception.
   *
   * <p>The default implementation produces a generic {@code urn:berlioz:problem:http-signal}
   * problem using the HTTP status code and exception message. Subclasses should override this
   * to provide a domain-specific {@code type} URI and {@code title}.
   *
   * <p>The problem must have the same status as {@link #getHttpCode()}, which always decides the
   * status of the response. If the status differs, or if this method returns {@code null}, Berlioz
   * logs a warning and uses the problem of the default implementation instead.
   *
   * <p>Berlioz may call this method more than once while handling the same exception.
   * Implementations should be inexpensive, have no side effects and return equivalent problems
   * on each call. Capture values such as an incident ID when constructing the exception.
   *
   * <p>Do not add an {@code exception} extension here — the framework appends diagnostic detail
   * (class name, message, stack trace) automatically based on {@code berlioz.errors.detail}.
   *
   * @return a {@link ProblemDetails} describing this error; never {@code null}
   */
  public ProblemDetails toProblem() {
    return defaultProblem();
  }

  /**
   * Returns the problem to send for this exception: the one from {@link #toProblem()} if its status
   * is {@link #getHttpCode()}, or the default one.
   */
  @SuppressWarnings({"java:S2583", "java:S2589", "ConstantConditions"}) // a subclass may return null
  final ProblemDetails effectiveProblem() {
    ProblemDetails problem = toProblem();
    if (problem != null && problem.status() == this.httpCode) return problem;
    if (!this.invalidProblemLogged) {
      this.invalidProblemLogged = true;
      LOGGER.warn("Ignoring the problem returned by {}.toProblem(): expected status {} but was {}",
          getClass().getName(), this.httpCode, problem != null ? problem.status() : "null");
    }
    return defaultProblem();
  }

  private ProblemDetails defaultProblem() {
    String title = HttpStatusCodes.getTitle(this.httpCode);
    ProblemDetails problem = ProblemDetails.of(this.httpCode)
        .type("urn:berlioz:problem:http-signal")
        .title(title != null ? title : "HTTP " + this.httpCode);
    String detail = getMessage();
    return detail != null ? problem.detail(detail) : problem;
  }

  /**
   * Walks the cause chain of {@code throwable} looking for an {@code HttpException}.
   *
   * <p>Useful where the original signal may have been wrapped, for example in a
   * {@code BerliozException} on the way to a servlet-level error handler, so that response
   * headers set via {@link #header(String, String)} are not lost along the way.
   * The search is limited to {@value #MAX_CAUSE_DEPTH} throwables to ensure malformed cause
   * chains cannot make error handling loop indefinitely.
   *
   * @param throwable the throwable to search, or {@code null}
   * @return the first {@code HttpException} found in the cause chain; {@code null} if none
   */
  public static @Nullable HttpException findIn(@Nullable Throwable throwable) {
    Throwable cause = throwable;
    for (int depth = 0; cause != null && depth < MAX_CAUSE_DEPTH; depth++) {
      if (cause instanceof HttpException) return (HttpException) cause;
      cause = cause.getCause();
    }
    return null;
  }

  /**
   * Returns the response headers carried by the first {@code HttpException} in the cause chain.
   *
   * <p>This is the null-safe counterpart to {@link #findIn(Throwable)} for response-writing code:
   * callers can apply the returned map directly without independently handling the absence of an
   * HTTP signal.
   *
   * @param throwable the throwable to search, or {@code null}
   * @return the HTTP signal's unmodifiable response headers; empty if no signal was found
   */
  public static Map<String, String> headersIn(@Nullable Throwable throwable) {
    HttpException exception = findIn(throwable);
    return exception != null ? exception.headers() : Map.of();
  }

  // --- Registry pattern factory ----------------------------------------------------------------

  /**
   * Creates an {@code HttpException} that carries the given problem definition.
   *
   * <p>Use this with a registry of pre-defined {@link ProblemDetails} constants when no custom
   * subclass is needed. The HTTP status code is taken from the problem's {@code status} field.
   * The framework controls how much diagnostic detail (class, message, stack trace) is appended
   * to the response — the problem definition itself is always safe to pre-define and reuse.
   *
   * @param problem the RFC 9457 problem describing this error; must not be {@code null}
   * @return a new {@code HttpException} whose {@link #toProblem()} returns {@code problem}
   */
  public static HttpException of(ProblemDetails problem) {
    return new ProblemException(Objects.requireNonNull(problem, "problem"));
  }

  /**
   * Creates an {@code HttpException} that carries the given problem definition and wraps a cause.
   *
   * @param problem the RFC 9457 problem describing this error; must not be {@code null}
   * @param cause   the exception that triggered this signal
   * @return a new {@code HttpException} whose {@link #toProblem()} returns {@code problem}
   */
  public static HttpException of(ProblemDetails problem, Throwable cause) {
    return new ProblemException(Objects.requireNonNull(problem, "problem"), cause);
  }

  private static final class ProblemException extends HttpException {

    private static final long serialVersionUID = 1L;

    @SuppressWarnings("java:S1948") // never serialized; flow-control signal caught in the same JVM
    private final ProblemDetails problem;

    ProblemException(ProblemDetails problem) {
      super(effectiveMessage(problem), problem.status());
      this.problem = problem;
    }

    ProblemException(ProblemDetails problem, Throwable cause) {
      super(effectiveMessage(problem), problem.status(), cause);
      this.problem = problem;
    }

    @Override
    public ProblemDetails toProblem() {
      return this.problem;
    }

    private static String effectiveMessage(ProblemDetails p) {
      String detail = p.detail();
      if (detail != null) return detail;
      String title = p.title();
      if (title != null) return title;
      return "HTTP " + p.status();
    }
  }

}
