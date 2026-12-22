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
import org.pageseeder.berlioz.content.ContentStatus;
import org.pageseeder.berlioz.http.HttpStatusCodes;
import org.pageseeder.berlioz.util.Errors;

import javax.xml.transform.TransformerException;
import java.util.regex.Pattern;

/**
 * Factory methods for all Berlioz {@link ProblemDetails} instances.
 *
 * <p>Every problem type produced by the framework is created here, ensuring the
 * {@code urn:berlioz:problem:*} URN namespace is assigned in one place and remains consistent
 * across generator-level and servlet-level error paths.</p>
 *
 * <p>Generator authors should call the appropriate named factory rather than constructing
 * {@link ProblemDetails} directly:</p>
 * <ul>
 *   <li>{@link #forInvalidParameter(InvalidParameterException)} — 400 Bad Request</li>
 *   <li>{@link #forUpstreamException(UpstreamException)} — 502 Bad Gateway</li>
 *   <li>{@link #forHttpException(HttpException)} — any code carried by an {@link HttpException} subclass</li>
 *   <li>{@link #forGeneratorError()} — 500 Internal Server Error</li>
 * </ul>
 *
 * @author Christophe Lauret
 * @version 0.14.10
 * @since 0.13.5
 */
public final class Problems {

  /**
   *
   */
  private static final Pattern PROBLEM_SLUG =
      Pattern.compile("\\A(?=.{1,128}\\z)[a-z0-9]++(?:-[a-z0-9]++)*+\\z");

  /** Detail of an XSLT error when the message of the transformer must not be sent to the client. */
  private static final String XSLT_ERROR_MESSAGE = "The service failed during XSLT transformation";

  private Problems() {
  }

  // --- Generator-level problems ----------------------------------------------------------------

  /**
   * Returns the RFC 9457 problem for a request parameter validation failure.
   *
   * <p>Delegates to {@link InvalidParameterException#toProblem()}.
   *
   * @param ex the exception carrying the parameter name, value, and reason
   * @return the problem defined by the exception
   */
  public static ProblemDetails forInvalidParameter(InvalidParameterException ex) {
    return ex.toProblem();
  }

  /**
   * Returns the RFC 9457 problem for a request parameter validation failure, with optional
   * exception detail appended by the framework.
   *
   * @param ex    the exception carrying the parameter name, value, and reason
   * @param level controls how much diagnostic information is added as an {@code exception} member
   * @return a new {@code ProblemDetails} instance
   */
  public static ProblemDetails forInvalidParameter(InvalidParameterException ex, DetailLevel level) {
    return withExceptionDetail(ex.toProblem(), ex, level);
  }

  /**
   * Returns the RFC 9457 problem for an upstream service failure.
   *
   * <p>Delegates to {@link UpstreamException#toProblem()}.
   *
   * @param ex the upstream exception
   * @return the problem defined by the exception
   */
  public static ProblemDetails forUpstreamException(UpstreamException ex) {
    return ex.toProblem();
  }

  /**
   * Returns the RFC 9457 problem for an upstream service failure, with optional exception detail
   * appended by the framework.
   *
   * @param ex    the upstream exception
   * @param level controls how much diagnostic information is added as an {@code exception} member
   * @return a new {@code ProblemDetails} instance
   */
  public static ProblemDetails forUpstreamException(UpstreamException ex, DetailLevel level) {
    return withExceptionDetail(ex.toProblem(), ex, level);
  }

  /**
   * Returns the RFC 9457 problem for any {@link HttpException}.
   *
   * <p>Delegates to {@link HttpException#toProblem()}, which built-in subclasses and
   * registry-based exceptions override to provide domain-specific type URIs and titles. If the
   * status of that problem is not {@link HttpException#getHttpCode()}, the default problem for the
   * exception is returned instead.
   *
   * @param ex the signal exception
   * @return the problem defined by the exception; its status is always that of the exception
   */
  public static ProblemDetails forHttpException(HttpException ex) {
    return ex.effectiveProblem();
  }

  /**
   * Returns the RFC 9457 problem for any {@link HttpException}, with optional exception detail
   * appended by the framework.
   *
   * @param ex    the signal exception
   * @param level controls how much diagnostic information is added as an {@code exception} member
   * @return a new {@code ProblemDetails} instance
   */
  public static ProblemDetails forHttpException(HttpException ex, DetailLevel level) {
    return withExceptionDetail(forHttpException(ex), ex, level);
  }

  /**
   * Creates a {@code 500 Internal Server Error} problem for an unhandled generator failure.
   *
   * <p>The error detail is intentionally omitted to avoid leaking internal information to clients.
   *
   * @return a new {@code ProblemDetails} with {@code type} and {@code title} set
   */
  public static ProblemDetails forGeneratorError() {
    return ProblemDetails.of(ContentStatus.INTERNAL_SERVER_ERROR)
        .type("urn:berlioz:problem:generator-error")
        .title("Internal Server Error");
  }

  /**
   * Creates a {@code 500 Internal Server Error} problem with optional exception detail.
   *
   * <p>At {@link DetailLevel#MINIMAL} the result is identical to {@link #forGeneratorError()}.
   * At {@code STANDARD} or {@code FULL} an {@code exception} extension member is added, which
   * preserves source location when {@code ex} is a {@link org.xml.sax.SAXParseException} or a
   * {@link javax.xml.transform.TransformerException}.
   *
   * @param ex    the unhandled exception thrown by the generator
   * @param level controls how much diagnostic information is added as an {@code exception} member
   * @return a new {@code ProblemDetails} instance
   */
  public static ProblemDetails forGeneratorError(Throwable ex, DetailLevel level) {
    return withExceptionDetail(forGeneratorError(), ex, level);
  }

  // --- Framework-level problems ----------------------------------------------------------------

  /**
   * Creates a {@link ProblemDetails} for a framework-generated HTTP error, or {@code null} if
   * {@code code} is outside the valid HTTP status range.
   *
   * <p>Named types are assigned for the codes the framework commonly produces:
   * 400, 404, 405, and 503. All other valid codes receive the generic
   * {@code urn:berlioz:problem:error} type.
   *
   * @param code   an HTTP status code
   * @param detail a human-readable explanation of this specific occurrence
   * @return a fully populated {@code ProblemDetails}, or {@code null} for an invalid code
   */
  public static ProblemDetails forHttpError(int code, String detail) {
    return forHttpError(code, detail, null);
  }

  /**
   * Creates a {@link ProblemDetails} for a framework-generated HTTP error, using the Berlioz
   * error ID (when present) to select a specific {@code type} URI rather than the generic
   * status-code-based fallback.
   *
   * <p>When {@code berliozErrorId} starts with {@code "berlioz-"}, the slug after that prefix
   * becomes the type URI suffix — e.g. {@code "berlioz-transform-not-found"} yields
   * {@code "urn:berlioz:problem:transform-not-found"}. This allows the failsafe XSLT to match
   * the same contextual help templates it uses for the legacy error format.
   *
   * @param code           an HTTP status code
   * @param detail         a human-readable explanation of this specific occurrence
   * @param berliozErrorId a Berlioz error ID string (e.g. {@code "berlioz-transform-not-found"}),
   *                       or {@code null} to fall back to status-code-based type selection
   * @return a fully populated {@code ProblemDetails}, or {@code null} for an invalid code
   */
  public static ProblemDetails forHttpError(int code, String detail, @Nullable String berliozErrorId) {
    if (code < 100 || code > 599) throw new IllegalArgumentException("HTTP status code out of range: " + code);
    ContentStatus status = ContentStatus.forCode(code);
    return ProblemDetails.of(code)
        .type("urn:berlioz:problem:" + typeSlug(code, berliozErrorId))
        .title(titleFor(code, status))
        .detail(detail);
  }

  /**
   * Creates a {@link ProblemDetails} for a framework-generated HTTP error, optionally decorated
   * with exception detail according to the requested verbosity level.
   *
   * @param code        an HTTP status code
   * @param detail      a human-readable explanation of this specific occurrence
   * @param throwable   the exception that caused the error, or {@code null}
   * @param detailLevel controls how much diagnostic information is added as an {@code exception}
   *                    extension member
   * @return a fully populated {@code ProblemDetails}, or {@code null} for an invalid code
   */
  public static ProblemDetails forHttpError(int code, String detail,
                                            @Nullable Throwable throwable, DetailLevel detailLevel) {
    return forHttpError(code, detail, null, throwable, detailLevel);
  }

  /**
   * Creates a {@link ProblemDetails} for a framework-generated HTTP error, using the Berlioz
   * error ID for type selection and optionally decorating with exception detail.
   *
   * @param code           an HTTP status code
   * @param detail         a human-readable explanation of this specific occurrence
   * @param berliozErrorId a Berlioz error ID string, or {@code null}
   * @param throwable      the exception that caused the error, or {@code null}
   * @param detailLevel    controls how much diagnostic information is added as an {@code exception}
   *                       extension member
   * @return a fully populated {@code ProblemDetails}, or {@code null} for an invalid code
   */
  public static ProblemDetails forHttpError(int code, String detail,
                                            @Nullable String berliozErrorId,
                                            @Nullable Throwable throwable,
                                            DetailLevel detailLevel) {
    ProblemDetails base = forHttpError(code, detail, berliozErrorId);
    if (throwable == null || detailLevel == DetailLevel.MINIMAL) return base;
    boolean includeStackTrace = detailLevel == DetailLevel.FULL;
    return base.extension(ExceptionDetail.of(throwable, includeStackTrace));
  }

  /**
   * Creates a {@link ProblemDetails} for an XSLT transform failure, using an {@link XsltErrorDetail}
   * extension rather than the generic {@link ExceptionDetail} used by {@link #forHttpError(int,
   * String, String, Throwable, DetailLevel)}.
   *
   * <p>Unlike generic exception detail, {@code XsltErrorDetail} never carries a stack trace, so
   * {@code STANDARD} and {@code FULL} produce identical output for this extension member; only
   * {@code MINIMAL} omits it.
   *
   * <p>At {@code MINIMAL}, the {@code detail} is a generic message: the message of the transformer
   * can contain file paths or details of the stylesheet.
   *
   * @param code           an HTTP status code
   * @param berliozErrorId a Berlioz error ID string, or {@code null}
   * @param ex             the transformer exception that terminated the transform; if an
   *                       {@link org.pageseeder.berlioz.xslt.XsltExceptionWrapper}, its collected
   *                       warnings/errors are included automatically
   * @param detailLevel    controls whether the message of the exception and the {@code xslt-error}
   *                       extension member are included
   * @return a fully populated {@code ProblemDetails}
   */
  public static ProblemDetails forXsltError(int code, @Nullable String berliozErrorId,
                                            TransformerException ex, DetailLevel detailLevel) {
    if (detailLevel == DetailLevel.MINIMAL) return forHttpError(code, XSLT_ERROR_MESSAGE, berliozErrorId);
    return forHttpError(code, Errors.cleanMessage(ex), berliozErrorId).extension(XsltErrorDetail.of(ex));
  }

  // --- Private helpers -------------------------------------------------------------------------

  /**
   * Returns {@code base} with an {@code exception} extension added when {@code level} is not
   * {@link DetailLevel#MINIMAL}. Source location (line, column, system-id) is preserved
   * automatically for {@link org.xml.sax.SAXParseException} and
   * {@link javax.xml.transform.TransformerException} instances.
   */
  private static ProblemDetails withExceptionDetail(ProblemDetails base, Throwable ex, DetailLevel level) {
    if (level == DetailLevel.MINIMAL) return base;
    return base.extension(ExceptionDetail.of(ex, level == DetailLevel.FULL));
  }

  /**
   * Returns the type URI slug for a framework error.
   *
   * <p>When {@code berliozErrorId} starts with {@code "berlioz-"}, strips that prefix and uses
   * the remainder as the slug — e.g. {@code "berlioz-transform-not-found"} →
   * {@code "transform-not-found"}. Otherwise falls back to a slug derived from the HTTP status
   * code for the four codes the framework commonly produces specifically.
   */
  private static String typeSlug(int code, @Nullable String berliozErrorId) {
    if (berliozErrorId != null && berliozErrorId.startsWith("berlioz-")) {
      String slug = berliozErrorId.substring("berlioz-".length());
      if (PROBLEM_SLUG.matcher(slug).matches()) return slug;
    }
    if (code == 400) return "bad-request";
    if (code == 404) return "not-found";
    if (code == 405) return "method-not-allowed";
    if (code == 503) return "service-unavailable";
    return "error";
  }

  /**
   * Converts a {@link ContentStatus} name to a human-readable title, e.g. NOT_FOUND → "Not Found".
   */
  private static String toTitle(ContentStatus status) {
    String[] words = status.name().split("_");
    StringBuilder sb = new StringBuilder();
    for (String word : words) {
      if (sb.length() > 0) sb.append(' ');
      sb.append(Character.toUpperCase(word.charAt(0)));
      sb.append(word.substring(1).toLowerCase());
    }
    return sb.toString();
  }

  private static String titleFor(int code, @Nullable ContentStatus status) {
    String title = HttpStatusCodes.getTitle(code);
    if (title != null) return title;
    return status != null ? toTitle(status) : "HTTP " + code;
  }

}
