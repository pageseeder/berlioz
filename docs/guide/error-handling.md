# Error Handling

Berlioz reports errors as RFC 9457 Problem Details, in XML (`application/problem+xml`) or JSON (`application/problem+json`). This guide covers the error options, how errors flow through Berlioz, and how generators report errors. The rationale is in [ADR-0005](../decisions/0005-problem-details-error-format.md).

## 1. Overview

Berlioz has two distinct error layers. The **generator layer** handles exceptions thrown during content generation (within the XML pipeline). The **framework layer** handles everything the generator layer cannot: no matching service, XSLT failures, configuration errors, or uncaught generator exceptions when catch mode is off.

Since 0.14.0, both layers emit **RFC 9457 Problem Details** by default. The pre-0.14 non-Problem-Details XML format still exists as a deprecated escape hatch (`berlioz.errors.problem=false`) for applications migrating their XSLT templates, but it — and the option that selects it — will be removed in 1.0.

---

## 2. Configuration Options

All options are set in the global configuration (`WEB-INF/config/config.xml`, or `config-<mode>.xml` per environment); see [configuration](configuration.md).

### `berlioz.errors.handle` — `ERROR_HANDLE`

**Type:** boolean | **Default:** `true`

Controls where errors go when the framework needs to report one.

- `true` — Berlioz handles it internally, dispatching to `ErrorHandlerServlet` (HTML/XML) or writing `application/problem+json` directly (JSON-typed servlets)
- `false` — delegates to the servlet container via `res.sendError()`, letting `web.xml` `<error-page>` entries take over. Berlioz still renders an error that occurs in an error page it serves

With `false`, Berlioz passes the exception that caused the error in the `org.pageseeder.berlioz.error_exception` request attribute (`ErrorHandlerServlet.BERLIOZ_ERROR_EXCEPTION`), not in `javax.servlet.error.exception`. The servlet specification reserves that attribute for exceptions the container catches: Tomcat would otherwise handle the error as an uncaught exception and answer `500` from an error page declared for `java.lang.Exception`. `ErrorHandlerServlet` and `GetErrorDetails` read either attribute; a custom error page should read the Berlioz attribute when the standard one is absent.

The right value depends on the site: use `true` until it has its own error page, then `false`. See [recommended settings](#6-recommended-settings).

### `berlioz.errors.inline` — `ERROR_INLINE`

**Type:** boolean | **Default:** `true` in 0.14, `false` from 0.15.0

Controls where Berlioz renders generator errors.

- `true` keeps the error in the service output. For XML services with a stylesheet, the XSLT pipeline continues. The response has the status determined by the service's status rule, but neither `berlioz.errors.handle` nor the `web.xml` error pages are used.
- `false` discards the service output and routes the error through the servlet layer, bypassing the service's stylesheet. The error is then handled according to `berlioz.errors.handle`.

The right value depends on the site. Most sites should set `false`, so that errors are shown on an error page. Keep `true` to preserve the context of the page, such as its navigation: the stylesheets must then render the `<problem>` element of any generator, otherwise users see an incomplete page without an explanation. See [recommended settings](#6-recommended-settings).

Set `berlioz.errors.inline=true` to keep the current behavior after upgrading to 0.15.0, or set it to `false` to try the new behavior now. Berlioz 0.14.10 warns at startup and on configuration reload if the option is unset.

> **Renamed in 0.14.10.** The former name, `berlioz.errors.generator-catch`, is deprecated and will be removed in 1.0. It has the same meaning and is used only when `berlioz.errors.inline` is not set.

This setting applies to all generator exceptions. Since 0.14.10, both modes preserve a single `HttpException` problem when its status matches the response status. With `false`, multiple generator failures produce a generic problem.

### `berlioz.errors.detail` — `ERROR_DETAIL`

**Type:** string | **Default:** `"minimal"`

Controls how much diagnostic information is included in error responses. Each level makes a promise about what the response can contain:

| Value | Promise | What is included |
|---|---|---|
| `minimal` | What was written for the client | The problem's status, type, title, detail, instance and public extensions. The default `HttpException` detail uses the exception message. `InvalidParameterException` omits the rejected value from its detail. |
| `standard` | What failed | Adds the diagnostic members of the problem, and the class, message and source location of the exception. Not suitable for public sites. |
| `full` | How it failed | Adds the stack trace and the causes. Development only. |

A level never hides an extension member: whoever creates the problem decides what clients can see, by using [extension or diagnostic members](#extension-vs-diagnostic-members).

The option also applies to the legacy format, which includes the HTTP request headers and parameters at `full`.

| Development | Production |
|---|---|
| `full` | `minimal` |

> **Security note:** `minimal` is the safe-by-default fallback and the actual default. Any unrecognised value also resolves to `MINIMAL`. Set `berlioz.errors.detail=full` explicitly in development configurations — do not rely on a permissive default.

### `berlioz.errors.problem` — `ERROR_PROBLEM_FORMAT`

**Type:** boolean | **Default:** `true`

When `true` (the default), `ErrorHandlerServlet` and inline generator errors use RFC 9457 `<problem>` XML instead of the deprecated non-Problem-Details `<error>` format. Both formats are handled by the built-in failsafe XSLT, so switching does not break error page rendering.

> **Deprecated since 0.14.0, scheduled for removal in 1.0.** Set `berlioz.errors.problem=false` only as a temporary migration aid for XSLT templates that still consume the [legacy XML format](#7-error-format-reference).

**JSON services:** The servlet error handler always uses Problem Details for JSON. However, when `berlioz.errors.inline=true` and `berlioz.errors.problem=false`, a generator failure produces a legacy JSON object with an `error` field. This field can include the rejected parameter value even at `minimal`. Keep `berlioz.errors.problem=true` and `berlioz.errors.detail=minimal` on public services.

| Development | Production |
|---|---|
| `true` (default — no action needed) | `true` (default — no action needed) |

### `berlioz.errors.stylesheet` — `ERROR_STYLESHEET`

**Type:** string | **Default:** `""` (empty — use built-in failsafe)

Path relative to `WEB-INF` of a custom XSLT stylesheet for rendering error pages. Only used by `ErrorHandlerServlet` (the HTML path).

**Fallback chain:**
1. `WEB-INF/<configured-value>` — if set and the file exists and is readable
2. Built-in classpath template (`org/pageseeder/berlioz/xslt/failsafe-error-html.xsl`)
3. Raw XML — if neither template loads (content type becomes `application/xml`)

| Development | Production |
|---|---|
| `""` (use built-in) | `xslt/error.xsl` (branded error page) or `""` |

---

## 3. Error Paths

### 3.1 Generator-Level Errors (Inside the Pipeline)

When a generator throws an exception, the servlet layer catches it and converts it to a `ProblemDetails` object (when `ERROR_PROBLEM_FORMAT=true`, the default) or a legacy `<berlioz-exception>` element (when explicitly set to `false`). The XSLT pipeline still runs.

**Exception → Problem mapping** (with `ERROR_PROBLEM_FORMAT=true`):

| Exception | HTTP Code | Problem type URN |
|---|---|---|
| `InvalidParameterException` | 400 | `urn:berlioz:problem:invalid-parameter` |
| `UpstreamException` | 502 | `urn:berlioz:problem:upstream-error` |
| Any other `HttpException` subclass, or one built via `HttpException.of(problem)` | Code from `getHttpCode()` / the carried `ProblemDetails` | `urn:berlioz:problem:http-signal` (default) or a custom type if `toProblem()` is overridden |
| Any other `Exception` | 500 | `urn:berlioz:problem:generator-error` |

For **non-direct services**, the problem is serialised as an inline `<problem>` element inside the `<content>` wrapper element — the full XML document including other generators is still passed to XSLT.

For **direct services** (single generator, no envelope), the problem becomes the entire response document. Content type is `application/problem+xml`.

Berlioz forwards permitted response headers set on an `HttpException` via `.header(name, value)`, such as `Retry-After` (see [§4](#4-generator-level-exception-api)).

When `berlioz.errors.inline=false`, Berlioz discards the service output and calls `routeError()`. The service's status rules determine the HTTP status.

- If only one generator fails with an `HttpException`, Berlioz returns the problem described in the table above when its status matches the response status. Otherwise, it returns a generic problem.
- If several generators throw exceptions, Berlioz returns a generic problem for the combined failure. The response omits the individual problems and any headers set on those exceptions.

### 3.2 Framework-Level Errors (Outside the Pipeline)

These include: service not found (404), method not allowed (405), XSLT transformation failure (500), service configuration errors (503), and lifecycle errors. All go through `BerliozServlet.routeError()`.

**Decision tree inside `routeError()`:**

```
routeError() called
├── Already in error dispatch? (ERROR_STATUS_CODE attribute set)
│   └── Always: set attributes → dispatch to ErrorHandlerServlet
├── ERROR_HANDLE = false?
│   └── res.sendError(code, message)  →  web.xml error-page handles it
├── Servlet media type is JSON?
│   └── Write application/problem+json directly  (no XSLT)
└── Default (HTML/XML servlets):
    ├── Set ERROR_* request attributes, including BERLIOZ_ERROR_MEDIA_TYPE
    │   (the matched service's configured content type)
    └── Dispatch to ErrorHandlerServlet
        ├── resolveFormat(): JSON / HTML / XML, preferring BERLIOZ_ERROR_MEDIA_TYPE
        │   over the URL extension (see below)
        ├── resolveErrorStylesheet() for the HTML path
        │   ├── berlioz.errors.stylesheet configured & file exists → custom XSL
        │   └── fallback → built-in failsafe-error-html.xsl
        └── If ERROR_PROBLEM_FORMAT=true → toProblemXml()   (<problem>)
            If ERROR_PROBLEM_FORMAT=false → toLegacyXml()  (<error>)
```

**Response format resolution** (`ErrorHandlerServlet.resolveFormat()`): the expected format is resolved from the `BERLIOZ_ERROR_MEDIA_TYPE` request attribute that `BerliozServlet` records from the matched servlet mapping's configured media type, before dispatching the error — this is more reliable than guessing from the URL extension, which breaks down for non-standard URL patterns. Only when that attribute is absent — errors that reach `ErrorHandlerServlet` directly via the container's `<error-page>` mechanism with no `BerliozServlet` involved, e.g. unmapped paths or static-resource errors — does it fall back to extension inference (`.json` → JSON, `.html` or empty → HTML, otherwise raw XML).

**Request parameters:** while an error is rendered, only the parameters of the query string are available to services, stylesheets and the legacy error format. Berlioz parses them from the query string itself, and never reads the parameters of the request that failed: this could make the container read a form body that is not readable, and replace the status of the original error. At most 1,000 parameters are available, counting repeated ones; the others are left out.

**Filters that change parameters:** as a result, a filter that overrides only the parameter methods (`getParameter`, `getParameterMap`, …) has no effect on error pages: they show the values of the query string as submitted, including any `xsl-` parameter. This is [by design](../decisions/0021-error-pages-see-only-the-query-string.md). A filter that removes or sanitizes parameters must apply the same changes to the value returned by `getQueryString()` and to the `javax.servlet.forward.query_string` attribute when present. If the two query strings differ, Berlioz appends the parameters of the original query string to those of the current one. For errors dispatched by the container, the filter must be mapped to the `ERROR` dispatcher. The query string is also written as is in the XML header (`query-string`). As for any request input, stylesheets must escape these values.

**`QUERY` requests on Jetty:** when a `QUERY` request fails with an error sent to the container, Jetty (10 and 12) answers with the right status but its own error page, as it does not use the `<error-page>` declarations of `web.xml` for this method. Tomcat 9 uses them.

### 3.3 XSLT Failure Path

When XSLT transformation fails, `BerliozServlet` routes a 500 error with a `BerliozErrorID` such as `berlioz-transform-not-found` or `berlioz-transform-dynamic-error`. The `ErrorHandlerServlet` picks up that ID and includes it in the error document type URI as `urn:berlioz:problem:<id-without-prefix>`. The message of the XSLT processor is only sent when `berlioz.errors.detail` is `standard` or `full`; at `minimal`, the detail is "The service failed during XSLT transformation". The log always has the original message.

If the failure happens *while already rendering an error page* (a second XSLT failure during error rendering), Berlioz does not retry indefinitely: it gives the application's error handling one attempt, then falls back to `ErrorHandlerServlet.handleTerminal()`, a minimal renderer that uses only the built-in failsafe template and module-owned resources, bypassing any custom stylesheet.

### 3.4 How Errors Are Logged

`BerliozServlet` logs each error it routes once, at a level that depends on who caused it and whether someone needs to act on it, not only on the status class. The reasons are in [ADR 0016](../decisions/0016-log-errors-by-cause.md).

| Error | Level |
|---|---|
| Server error (5xx), such as an XSLT failure or an exception thrown by a generator | `ERROR`, with the stack trace |
| `405 Method Not Allowed`, and `501` for an HTTP method Berlioz does not support (such as `PROPFIND`) | `WARN` |
| Any other client error (4xx), such as `404` for a path that no service matches, or an `HttpException` with a 4xx status thrown by a generator | `INFO` |
| The exception of a client error | `DEBUG` |

The line of a client error, and of the `501` for an unknown method, names the method and path of the request, without the query string:

```
WARN  o.p.b.servlet.BerliozServlet - Berlioz sending error to Web container Unsupported HTTP method (PROPFIND /home.html) [501]
INFO  o.p.b.servlet.BerliozServlet - Berlioz sending error to Web container Resource not found (GET /missing.html) [404]
```

When a generator throws, Berlioz also logs which generator threw what (`Handling … thrown by …`): at `INFO` for an `HttpException` with a 4xx status, as a warning for any other exception. A redirect blocked as unsafe is logged as a warning, with its query values and user information redacted.

The status of the response does not depend on the log level: an unknown method is answered `501`, as RFC 9110 recommends.

To see the stack trace of a client error, such as a `404` thrown by a generator, set the level of `org.pageseeder.berlioz.servlet.BerliozServlet` to `DEBUG`. Every status is also in the container's access log, which is the place to analyze traffic.

---

## 4. Generator-Level Exception API

### Built-in exceptions (`org.pageseeder.berlioz.error`)

**`InvalidParameterException`** — 400 Bad Request. Use the factory methods:

```java
// Required parameter absent
throw InvalidParameterException.required("q");

// Cannot parse value
throw InvalidParameterException.invalidFormat("page", raw, "integer");

// Cannot parse value, preserving the original parse exception as the cause
throw InvalidParameterException.invalidFormat("page", raw, "integer", parseEx);

// Value outside allowed range
throw InvalidParameterException.outOfRange("count", raw, "must be >= 1");

// Value not in allowed set
throw InvalidParameterException.notAllowed("format", raw, "json", "xml");

// Custom constraint
throw InvalidParameterException.constraintFailed("id", raw, "must be even");
```

The problem detail names the parameter and explains the failure, for example `Parameter 'page' is not a valid integer`. Use the `parameter` and `reason` members for programmatic checks. The rejected value stays out of the problem detail but remains in the exception message, which can appear in diagnostics at `standard` and `full`.

Type and constraint descriptions, allowed values and the pattern passed to `matchingRegex` are public at every level. Keep sensitive data out of these descriptions.

**`UpstreamException`** — 502 Bad Gateway:

```java
throw new UpstreamException("Search is temporarily unavailable", "search");
throw new UpstreamException("Documents are temporarily unavailable", cause);
```

The optional second argument names the service that failed. It is sent to clients as the `upstream-service` member of the problem, at every `berlioz.errors.detail` level, so an error page can tell users what is unavailable:

```xml
<xsl:template match="problem[upstream-service = 'search']">
  <p>Search is unavailable, but you can still browse the documents.</p>
</xsl:template>
```

As it is public, use a stable name for the feature, such as `search`, rather than a host name or the name of a product.

### `HttpException` — two ways to define custom signals

`HttpException` is the base class for generator-level HTTP short-circuiting. It suppresses stack trace capture (it's a flow-control signal, not a bug) and always produces an RFC 9457 problem via `toProblem()`.

**Registry pattern (recommended)** — define `ProblemDetails` constants once, throw them via `HttpException.of(...)`. No subclassing needed:

```java
// One-time definition, e.g. in a registry class
static final ProblemDetails QUOTA_EXCEEDED = ProblemDetails.of(429)
    .type("urn:myapp:problem:quota-exceeded")
    .title("Rate Limit Exceeded");

// In a generator
throw HttpException.of(QUOTA_EXCEEDED.detail("Daily limit reached for user " + userId));

// With a cause
throw HttpException.of(QUOTA_EXCEEDED, cause);
```

**Subclassing (escape hatch)** — when the problem type and title are fixed for a given exception class, override `toProblem()`:

```java
public class LegalHoldException extends HttpException {
  public LegalHoldException(String reason) { super(reason, 451); }

  @Override
  public ProblemDetails toProblem() {
    return ProblemDetails.of(451)
        .type("urn:myapp:problem:legal-hold")
        .title("Unavailable For Legal Reasons")
        .detail(getMessage());
  }
}
```

Set the status in the superclass constructor. Since 0.14.10, `getHttpCode()` is final. If `toProblem()` returns `null` or a problem with a different status, Berlioz logs a warning and uses the default problem of type `urn:berlioz:problem:http-signal`. The service's status rules still determine the overall HTTP response status.

Berlioz may call `toProblem()` more than once for the same exception. Keep it inexpensive and free of side effects. If the problem needs an incident ID, generate it once when constructing the exception.

Do not add an `exception` extension inside a custom `toProblem()` — the framework appends diagnostic detail (class, message, stack trace) automatically according to `berlioz.errors.detail`.

### Setting response headers on an error

`HttpException.header(name, value)` (and the equivalent `Response.header(name, value)` for non-exception paths) attaches transport-level headers that the framework carries onto the actual HTTP response — useful for things like `Retry-After` on a 429/503:

```java
throw HttpException.of(QUOTA_EXCEEDED.detail("Try again later"))
    .header("Retry-After", "60");
```

`ProblemDetails` itself stays body-only per RFC 9457; headers are always set through `.header(...)`, never as problem fields. Only set headers a generator genuinely owns — headers managed by the framework, such as `Location`, `Set-Cookie`, `Content-Length`, `ETag`, `Vary`, `Cache-Control` and `Date`, are ignored whatever the value of `generator-catch`, with a warning in the log when a generator sets them. `Content-Type` is replaced by the servlet layer.

### Using `ProblemDetails` directly (generator return value)

Generators using the new `Generator` / `XmlGenerator` API can return `Response.problem(...)` instead of throwing:

```java
ProblemDetails problem = ProblemDetails.of(ContentStatus.NOT_FOUND)
    .type("urn:myapp:problem:document-not-found")
    .title("Document Not Found")
    .detail("No document with id '" + id + "' exists")
    .instance("/documents/" + id);
return Response.problem(problem);
```

Use `Problems` factory methods to get framework-standard problem types:

```java
// Inside a catch block
} catch (InvalidParameterException ex) {
  return Response.problem(Problems.forInvalidParameter(ex));
}
```

### Extension vs. diagnostic members

`ProblemDetails` distinguishes two kinds of extra data:

- **Extension members** (`.extension(name, value)` or `.extension(ProblemExtension)`) — always serialized, part of the problem's public contract (e.g. `parameter`/`reason` on `InvalidParameterException`, `upstream-service` on `UpstreamException`).
- **Diagnostic members** (`.diagnostic(name, value)`, `.diagnostic(Throwable)`) — invisible by default. They are only folded into the response (via `forDetailLevel(level)`, applied automatically by the framework render layer) when `berlioz.errors.detail` is `standard` or `full`. This is the same mechanism the framework uses internally to attach exception detail, and it's the safe way for a generator to attach developer-only context (internal IDs, raw upstream payloads) without leaking it in production:

```java
return Response.problem(
    ProblemDetails.of(502)
        .type("urn:myapp:problem:upstream-timeout")
        .title("Upstream Timeout")
        .diagnostic("upstream-url", url)
        .diagnostic(cause));
```

---

## 5. `BerliozErrorID` Reference

The framework attaches one of these IDs to every error it generates. They appear as the `id` attribute on legacy error elements and as the problem type URI suffix in problem format.

| ID | Situation |
|---|---|
| `berlioz-unexpected` | Catch-all for unidentified errors |
| `berlioz-services-not-found` | `services.xml` file missing |
| `berlioz-services-malformed` | `services.xml` not well-formed |
| `berlioz-services-invalid` | `services.xml` fails validation |
| `berlioz-transform-not-found` | XSLT file does not exist |
| `berlioz-transform-invalid` | XSLT file has compile errors |
| `berlioz-transform-malformed-source-xml` | Generator produced malformed XML |
| `berlioz-transform-dynamic-error` | XSLT runtime error |
| `berlioz-generator-error-unchecked` | Generator threw unchecked exception |
| `berlioz-generator-error-unforced` | Generator threw `BerliozException` |
| `berlioz-generator-error-multiple` | More than one generator in the same service threw an error (`CompoundBerliozException`) |
| `berlioz-invalid-parameter` | `InvalidParameterException` |
| `berlioz-upstream-error` | `UpstreamException` |
| `berlioz-http-signal` | Custom `HttpException` subclass or registry-based `HttpException.of(...)` |

---

## 6. Recommended Settings

How errors are shown depends on the site. These are the usual setups:

| Setup | `handle` | `inline` |
|---|---|---|
| Early development, before the site has an error page | `true` | `false` |
| Site with its own error page (typical) | `false` | `false` |
| Generator errors shown within the page | `false` | `true` |

In every setup, set `detail=full` in development only, and leave the default `minimal` in production. `minimal` omits exception diagnostics, but check that the public problem detail and extensions are safe to display.

### Early development

```xml
<!-- config-local.xml -->
<global>
  <berlioz>
    <errors handle="true"
            inline="false"
            detail="full" />
  </berlioz>
</global>
```

Berlioz shows every error directly, with its stack trace. To see errors as users do, switch to the settings of the deployed site.

### Site with its own error page

```xml
<global>
  <berlioz>
    <errors handle="false"
            inline="false"
            stylesheet="xslt/error.xsl"/>
  </berlioz>
</global>
```

All errors, including those of generators, go to the error pages declared in `web.xml`. With `pso-berlioz-kickstart`, errors sent to the container are already mapped to `/error.auto`, which forwards to the error page with the extension of the request, or `.html`. Define a service for `/error` to provide a page with the design of the site.

The stylesheet is optional. Berlioz uses it, or its built-in template, when the error page has no matching service or one of its generators fails. If the XSLT transformation of the error page fails, Berlioz only uses its built-in template.

### Generator errors shown within the page

```xml
<global>
  <berlioz>
    <errors handle="false"
            inline="true"/>
  </berlioz>
</global>
```

The rest of the page is preserved, such as its navigation and user details. Any generator can fail, so the stylesheets must render a `<problem>` element wherever a generator writes its content. Other errors, such as `404 Not Found` or an XSLT failure, still go to the error pages.

> **Migrating from pre-0.14 XSLT templates?** Only set `problem="false"` temporarily if your error stylesheet still expects the old `<server-error>`/`<client-error>` shape (now unified `<error>` — see [§7](#7-error-format-reference)). Plan to update the stylesheet and drop the flag before 1.0, when it is removed.

---

## 7. Error Format Reference

### Legacy format (`ERROR_PROBLEM_FORMAT=false`) — deprecated, removed in 1.0

Since 0.14.0 there is a single `<error>` root element (the old `<server-error>`/`<client-error>` split is gone); the HTTP class is carried in the `http-class` attribute instead of the element name:

```xml
<?xml version="1.0"?>
<error http-class="server-error" http-code="500" datetime="2026-06-29T..." id="berlioz-transform-dynamic-error">
  <berlioz version="0.14.1"/>
  <title>Internal Server Error</title>
  <message>The service failed during XSLT transformation</message>
  <request-uri>/home.html</request-uri>
  <servlet>BerliozServlet</servlet>
  <!-- detail=standard adds a summary: -->
  <exception class="javax.xml.transform.TransformerException">
    <message>...</message>
  </exception>
  <!-- detail=full instead adds the full chain, plus http-headers and http-parameters: -->
  <exception class="javax.xml.transform.TransformerException">
    <message>...</message>
    <stack-trace>...</stack-trace>
    <cause>...</cause>
  </exception>
  <http-headers>
    <header name="..." value="..."/>
  </http-headers>
  <http-parameters>
    <parameter name="..." value="..."/>
  </http-parameters>
</error>
```

### Problem format (`ERROR_PROBLEM_FORMAT=true`, default)

At `minimal`, an XSLT failure produces a generic detail. At `standard` and `full`, Berlioz uses the processor message and includes the `xslt-error` extension.

```xml
<?xml version="1.0"?>
<problem>
  <type>urn:berlioz:problem:transform-dynamic-error</type>
  <status>500</status>
  <title>Internal Server Error</title>
  <detail>The service failed during XSLT transformation</detail>
</problem>
```

### Response headers on error responses

All framework-generated error responses are sent with `Cache-Control: no-store` (errors are never cached), plus any headers carried by the triggering `HttpException` (e.g. `Retry-After`) applied first, so framework-owned headers win on a name collision.

---

## 8. `web.xml` Integration

To use `ERROR_HANDLE=false` with container error pages, map `ErrorHandlerServlet` and add error-page entries:

```xml
<!-- Register the error handler (no URL mapping needed) -->
<servlet>
  <servlet-name>ErrorHandlerServlet</servlet-name>
  <servlet-class>org.pageseeder.berlioz.servlet.ErrorHandlerServlet</servlet-class>
  <load-on-startup>2</load-on-startup>
  <init-param>
    <!-- Extensions that keep their original extension when forwarded -->
    <param-name>forward-extensions</param-name>
    <param-value>.html,.xml</param-value>
  </init-param>
  <init-param>
    <!-- Extensions that get a 0-byte response (no error page needed) -->
    <param-name>ignore-extensions</param-name>
    <param-value>.jpg,.png,.css,.js,.ico</param-value>
  </init-param>
</servlet>

<!-- Route errors to the handler (optional — only when ERROR_HANDLE=true) -->
<error-page>
  <error-code>404</error-code>
  <location>/error.auto</location>
</error-page>
<error-page>
  <error-code>500</error-code>
  <location>/error.auto</location>
</error-page>
```

The `.auto` extension is a special Berlioz convention: `ErrorHandlerServlet` replaces it with the extension of the original request (`.html` → `/error.html`, `.xml` → `/error.xml`), so one error service can serve all formats.

> When an error reaches `ErrorHandlerServlet` this way — directly via the container, with no `BerliozServlet` dispatch involved — there is no `BERLIOZ_ERROR_MEDIA_TYPE` attribute to resolve, so the response format falls back to inferring from the URL extension (see [§3.2](#32-framework-level-errors-outside-the-pipeline)).
