# Upgrading Berlioz

This guide lists what an application may need to change when upgrading Berlioz. Releases not listed here need no application changes. The full list of changes is in the [changelog](../CHANGELOG.md).

Berlioz is pre-1.0: minor versions (0.13, 0.14) may contain breaking changes. Within the 0.14 line, deprecated behavior keeps working until 1.0, so upgrade one release at a time and clear deprecation warnings as you go.

## API stability

Public APIs annotated with `@Beta` are still settling. They are supported and can be used in production, but their signatures may change, or they may be removed, in any release. For a generator, this also applies to the output it writes. Where practical, a beta API is deprecated before an incompatible change or removal, but this is not guaranteed. These changes are listed in the changelog and, when applications must act on them, in this guide.

Within the 0.14 line, other public APIs are deprecated before they are removed, and deprecated APIs keep working until 1.0.

The [Javadoc](https://javadoc.io/doc/org.pageseeder.berlioz/pso-berlioz) shows `@Beta` on the types and members it applies to, from 0.14.10. An annotation on a type covers all its members.

## Planned removals in 1.0

These features are deprecated in 0.14 and scheduled for removal in 1.0. Check startup logs and compiler warnings for uses in your application.

| Deprecated | Since | Replacement |
|---|---|---|
| `berlioz.errors.problem=false` (legacy error XML) | 0.14.0 | RFC 9457 Problem Details (the default) |
| `berlioz.http.get-via-post=true` | 0.14.0 | Map services to `POST` explicitly |
| `berlioz.xml.header.version=0.9` | 0.14.0 | XML header version `1.0` (the default) |
| `resource:` XSLT prefix | 0.14.3 | `classpath:` |
| `GetLiveServices` generator | 0.14.3 | `ListRuntimeServices` |
| `reload-services=true` | 0.14.5 | `berlioz-reload=services` |
| `clear-xsl-cache=true` | 0.14.5 | `berlioz-reload=xslt` |
| `reset-etags=true` | 0.14.5 | `berlioz-reload=etags` |
| `GetCPUTime` generator | 0.14.5 | `GetCpuSample` |
| Log4j 1 configuration files (`log4j-<mode>.properties`, `log4j.properties`) | 0.14.6 | Native backend configuration, or mode-based Logback files |
| Redirect rule `permanent` attribute and `RedirectPattern(URIPattern, URIPattern, boolean)` constructor | 0.14.6 | `status` attribute and constructor taking `ContentStatus` |
| `HttpLocation.toBaseURL(HttpServletRequest)` | 0.14.7 | `HttpRequests.baseURL(HttpServletRequest)`, or a path such as `/next` for a same-origin redirect |
| Legacy overlays (archives in `WEB-INF/overlays/` unpacked at startup) | 0.14.8 | [Overlays](guide/overlays.md): ordinary JAR dependencies |
| `berlioz.console=legacy` (0.14.7 startup console text; prints no warning, so that the text is unchanged) | 0.14.8 | The new format, at `quiet`, `normal` or `verbose` |
| `HttpHeaders.CONTENT_MD5` | 0.14.9 | `Content-Digest` or `Repr-Digest` as appropriate (RFC 9530) |
| `HttpHeaders.PRAGMA` | 0.14.9 | `Cache-Control` for cache directives |
| `HttpHeaders.WARNING` | 0.14.9 | Remove uses of the obsolete `Warning` field |
| `BerliozOption.ERROR_HANDLER` | 0.14.10 | `BerliozOption.ERROR_HANDLE`; the `berlioz.errors.handle` property is unchanged |
| `berlioz.errors.generator-catch` and `BerliozOption.ERROR_GENERATOR_CATCH` | 0.14.10 | `berlioz.errors.inline` with the same value, and `BerliozOption.ERROR_INLINE` |

## Default changes in 0.15.0

| Option | Default in 0.14 | Default in 0.15.0 | To keep the behavior of 0.14 |
|---|---|---|---|
| `berlioz.errors.inline` | `true` | `false` | Set `berlioz.errors.inline=true` |

## Upgrading to 0.14.10

0.14.10 is the final release in the 0.14 line. It keeps Java 11, `javax.servlet` 4.0 and the existing servlet mapping rules. Before deploying, check any subclasses of `HttpException` and any code that uses enum names. Set `berlioz.errors.inline` explicitly to choose how your application handles generator errors across the upgrade to 0.15.0.

- Replace `BerliozOption.ERROR_HANDLER` with `BerliozOption.ERROR_HANDLE`. The old name remains a static alias until 1.0. Update `case ERROR_HANDLER` to `case ERROR_HANDLE` and use `BerliozOption.valueOf("ERROR_HANDLE")` for lookups by name. Keep the configuration property `berlioz.errors.handle` unchanged.
- When calling `Service.parameters`, `name`, `target` or `affectStatus`, use the generator instance from `Service.generators()`. A different instance that compares equal no longer picks up its configuration. If multiple declarations relied on shared parameters, declare those parameters on each generator that needs them.
- Set `berlioz.errors.inline` in `config.xml`. It replaces `berlioz.errors.generator-catch` with the same meaning. The default changes from `true` to `false` in 0.15.0. Berlioz 0.14.10 warns at startup and on reload until you set it.

  | Current configuration | Set |
  |---|---|
  | `generator-catch="true"` | `inline="true"` |
  | `generator-catch="false"` | `inline="false"` |
  | Neither | `inline="true"` to keep generator errors within the page, or `inline="false"` to show them on an error page |

  Rename `generator-catch` in every `config-<mode>.xml` as well: it is ignored if any configuration file in use sets `inline`. See [how to choose](guide/error-handling.md#6-recommended-settings).
- If a custom parser passed to `request.parameter(name).as(…)` returns `null`, the value is now invalid instead of absent, as when the parser throws. `optional()` and `optional(def)` then answer `400 Bad Request` instead of ignoring the value, and `required(def)` returns `def` instead of answering `400`. Parsers that throw, and built-in conversions such as `asInt()`, are not affected. To keep ignoring invalid values, use `defaultValue(def)`, or parse the value directly when there is no default:

  ```java
  String raw = req.getParameter("category");
  Category category = raw != null ? Category.parse(raw) : null;
  ```
- With `berlioz.errors.inline=false` (formerly `generator-catch=false`), Berlioz now preserves a single `HttpException` problem when its status matches the response status. Check clients and error stylesheets that match the previous generic text or the type `urn:berlioz:problem:http-signal`. Review the public detail and extensions, including `upstream-service`, for internal information. Clients can see these even at `minimal`. Multiple generator failures still produce a generic problem.
- The `detail` of an `InvalidParameterException` problem now omits the rejected value whether `berlioz.errors.inline` is `true` or `false`. For example, `Parameter 'page' value 'abc' is not a valid integer` becomes `Parameter 'page' is not a valid integer`. Use the `parameter` and `reason` members in clients, stylesheets and tests. The value remains available through `getParameterValue()` and in `getMessage()`. For public services, keep `berlioz.errors.problem=true` and `berlioz.errors.detail=minimal` to avoid exposing it through [exception diagnostics or legacy JSON](guide/error-handling.md#berliozerrorsproblem--error_problem_format).
- Headers managed by the framework, such as `Location`, `Set-Cookie` and `Vary`, are now ignored when set on an `HttpException` with `berlioz.errors.inline=false`, as they already were with `true`. `Content-Length` is ignored in both modes, including on a `Response`. Look for the warning `set header '…' which is managed by the framework` in the log. To redirect, return `Response.redirect(…)`; to set a cookie, use a filter or servlet.
- `HttpException.getHttpCode()` is now final. If a subclass overrides it, pass the status to `super(message, status)` or `super(message, status, cause)`, remove the override and recompile before deploying. A previously compiled subclass that overrides this method fails to load with a `LinkageError`: `VerifyError` on Java 11, `IncompatibleClassChangeError` on later versions such as 17 and 21.
- If you override `toProblem()`, return a non-null problem with the status passed to the constructor. Otherwise, Berlioz logs `Ignoring the problem returned by` and uses the default problem for the exception. Service status rules still determine the overall response status.
- With `berlioz.errors.detail=minimal`, the default, error responses no longer contain the message of the XSLT processor when a transformation fails. Look for it in the log, or use `standard` or `full` in development.

## Upgrading to 0.14.9

- Header names are case-insensitive in `Response` and `HttpException`. If generators set both `X-Trace` and `x-trace`, only the last spelling and value remain. For bulk updates with conflicting names, the last entry in map iteration order wins.
- Tests using `MockContentRequest` now see `null` for an empty scalar parameter. Use `parameterValues` to distinguish an empty value from a missing parameter.
- `Request.parameterValues` returns every value of a repeated parameter, such as `["1", "2"]` for `?task=1&task=2`; it returned only the first. Check that generators calling it, or the deprecated `getParameterValues`, handle several values: use `getParameter` for a parameter that has only one. A generator that validates the value of `getParameter` and then uses `parameterValues` must validate every value, as a client can add others. Stylesheets that use the output of `GetParameters` may find several `parameter` elements with the same name.
- Error pages only have access to the parameters of the query string, not to the fields of a submitted form. This applies to services, stylesheets (`http-parameters`, `xsl-` parameters) and the legacy error format, whenever Berlioz renders an error. If an error page needs a submitted value, copy it to a request attribute before sending the error.
- A filter that removes or sanitizes parameters must apply the same changes to the value returned by `getQueryString()` and to the `javax.servlet.forward.query_string` attribute when present. Otherwise, a forwarded request can restore a value the filter removed. Error pages ignore changes made only in `getParameter`, `getParameterMap` and similar methods. See [error handling](guide/error-handling.md).
- File paths in the log, above `DEBUG` level, start with `[webinf]`, `[appdata]` or `[webroot]` instead of the full path of the folder. Update the tools that look for full paths, or for the warning `No JSON implementation found`, which is replaced by `Using the built-in JSON writer` at `INFO`.
- `Parsing file` messages are logged at `DEBUG` instead of `INFO`. To keep them, set the logger `org.pageseeder.berlioz.xml.Xml` to `DEBUG`; see [logging](guide/logging.md#files-parsed).

## Upgrading to 0.14.8

- `Cache-Control` changes from `no-cache` to `private, no-cache` for responses that do not set their own value: cacheable responses when neither the service (`cache-control` attribute), the servlet (`cache-control` init parameter) nor `berlioz.http.cache-control` sets one, and responses that are not cacheable. Browsers handle both values the same way, so most applications see no difference. Only a shared cache in front of the application, such as a CDN or reverse proxy configured to store and revalidate `no-cache` responses, stops storing them. This closes a leak: the ETag does not depend on the user, so such a cache could receive a `304` for one user and serve the page it stored for another.
  - If a service's output is the same for everyone and you want a shared cache to keep it, give the service an explicit value, such as `cache-control="public, max-age=300"`.
  - To keep the previous header of cacheable responses, set `berlioz.http.cache-control=no-cache` for the application, or the `cache-control` init parameter of a single servlet. The header of responses that are not cacheable cannot be changed.
  - An empty `berlioz.http.cache-control` now uses `private, no-cache` instead of `no-cache`, and an empty `cache-control` init parameter uses it instead of sending an empty header. The startup report lists the empty global value as differing from the default: remove it.
  - Applications that set `berlioz.http.cache-control` or the servlet init parameter are not affected for cacheable responses. Check the *Config* section of the startup report, which now lists `berlioz.http.cache-control` when it is set to a value other than `private, no-cache`.
- The startup and shutdown report printed on standard output (`[BERLIOZ_INIT]`, `[BERLIOZ_STOP]`) has a new format: one status line per section, `OK`, `WARN`, `FAIL` or `INFO`, and a last line with the outcome, such as `Started in 412 ms with 1 warning`. See [startup console](guide/configuration.md#startup-console). A script or monitoring rule that matches the 0.14.7 text, such as `Config: FAIL` or `Done!`, should match the status words instead, such as `FAIL` at the start of the message, or the last line. Until it is updated, set `berlioz.console=legacy` (system property, context parameter or `BERLIOZ_CONSOLE`) to print the 0.14.7 text; this level is removed in 1.0. With `legacy`, the deprecated options and the settings that relax a security default are logged as warnings, as in 0.14.7, since the console does not show them.
- The report now lists the settings that relax a security default as `INFO`, in every mode, such as `berlioz.errors.detail=full`, and warns about deprecated options that are set. `INFO` lines are not counted as warnings. Check that each relaxed setting is intended, especially in production, and replace the deprecated options; neither changes behavior.
- A config folder set with `berlioz.config` (or the `config` init parameter) that resolves outside `WEB-INF`, such as through a symbolic link, is no longer used: Berlioz reports it as `FAIL` and uses `WEB-INF/config` instead. If the configuration lives elsewhere, link or copy it as `WEB-INF/config` itself, or set the application data folder (`berlioz.appdata`) to the folder that contains it.
- With the kickstart web fragment, the JSP extensions (`*.jsp`, `*.jspf`, `*.jspx`, `*.xsp` and their upper case) answer `404 Not Found`, as they are mapped to `NotFoundServlet` in place of the mappings of the container's default descriptor. An application that serves JSP through the container's JSP servlet must map these extensions to it in its own `web.xml`, which takes precedence, or set the context parameter `org.pageseeder.berlioz.kickstart.jsp-not-found` to `false`. See [XSLT](guide/xslt.md).
- Every lifecycle listener is now started, even when one registered before it fails, and listeners are stopped in the reverse order they were started. A listener that depends on another one must check that what it needs is available in `start()` and return `false` if not, rather than rely on not being started.
- Existing listeners can keep writing to `System.out`. Berlioz leaves those lines unchanged. To include messages in the report, call the new [beta API](#api-stability) from `start()` or `stop()`. Use `ListenerOutput.info(String)` for progress and `ListenerOutput.warn(String)` for warnings. Omit the phase prefix and `(!)` marker. All levels except `legacy` include these warnings in the summary. See [listener output](guide/configuration.md#listener-output).
- Legacy overlays are deprecated until their removal in 1.0. These are the `.war`, `.zip` and `.jar` archives in `WEB-INF/overlays/` that Berlioz unpacks on top of the application at startup. They keep working, and the startup console reports each one as a warning. Repackage each as an [overlay](guide/overlays.md), an ordinary JAR dependency in `WEB-INF/lib` that Berlioz reads in place without copying anything into `WEB-INF`:

  | In the legacy overlay | In the overlay JAR |
  |---|---|
  | Service configuration | `META-INF/berlioz/services.xml`, one per JAR |
  | Group stylesheets in `WEB-INF/xslt/` | `META-INF/berlioz/xslt/`, such as `META-INF/berlioz/xslt/html/admin.xsl` |
  | Other stylesheets | Anywhere in the JAR, referenced with `classpath:` |
  | Static files at the archive root | `META-INF/resources/` |
  | `WEB-INF/classes` | The JAR's own classes |
  | `WEB-INF/lib` | Dependencies of the JAR |
  | Servlets, filters and listeners | `META-INF/web-fragment.xml` |

  Files in the application's `WEB-INF` take precedence over an overlay's, so remove the files a legacy overlay unpacked into the application once it is replaced; otherwise they hide the overlay's newer versions.

## Upgrading to 0.14.7

- Redirects are validated more strictly (see [ADR 0017](decisions/0017-redirect-only-to-web-urls.md)). A redirect that is now rejected gets a `400` from `BerliozServlet`, or a `ServletException` from `RedirectFilter`, with `Unsafe redirect URL` or `Blocked unsafe redirect URL` in the log.
  - An absolute redirect to the application's own host must include the port when the server runs on a non-default one, such as `https://example.org:8443/next`. A relative URL, such as `/next`, needs no change.
  - A redirect from HTTPS to HTTP is rejected. To permit one to an external host, such as the loopback redirect URI of a native application, implement a `RedirectPolicy` that matches it exactly. Listing the host in `berlioz.redirect.allowed-hosts` is not enough.
  - Redirects to schemes other than `http` and `https` are rejected.
- `RedirectFilter` sends a target that starts with `/` as is, such as `Location: /new`, rather than an absolute URL such as `https://example.org/new`. Clients resolve it to the same URL, so no change is needed unless a test or a monitor compares the raw `Location` header. Behind a reverse proxy, the redirect keeps the scheme and port the client used without trusting `X-Forwarded-Proto`.
- `HttpLocation.toBaseURL` ignores `X-Forwarded-Proto` and `X-Forwarded-Host` unless `berlioz.redirect.trust-forwarded-headers` is enabled, and is deprecated in favor of `HttpRequests.baseURL`. Behind a proxy that terminates TLS, an application that calls it builds `http://` links and redirects from HTTPS pages, which may loop if the proxy redirects HTTP to HTTPS; the log shows `HttpLocation.toBaseURL ignores X-Forwarded-Proto` once. Configure the container's forwarded-header support (Jetty's `ForwardedRequestCustomizer`, Tomcat's `RemoteIpValve`), so that the request already carries the public origin, or enable `berlioz.redirect.trust-forwarded-headers` if every request passes through a proxy that overwrites these headers. No deprecated option restores the former behavior, which let any client choose the scheme (see [ADR 0018](decisions/0018-trust-forwarded-headers-only-by-opt-in.md)).

## Upgrading to 0.14.6

- Redirect rules accept a `status` attribute (`301`, `302`, `307` or `308`), and `permanent` is deprecated until its removal in 1.0. Existing files keep working, with a warning in the log: replace `permanent="yes"` with `status="301"` and remove `permanent="no"`. Code creating rules should replace `new RedirectPattern(from, to, true)` with `new RedirectPattern(from, to, ContentStatus.MOVED_PERMANENTLY)`, and `false` with `ContentStatus.FOUND`. A file that uses `status` fails validation in Berlioz 0.14.5 and earlier, which leaves the filter without rules: keep `permanent` in files shared with applications on older versions until they upgrade. See [redirects](guide/configuration.md#redirects).
- If the container configures logging, for example with Logback shared in Tomcat's `lib` folder, set the context parameter `berlioz.logging` to `native` so that Berlioz does not reset it to load its own files. See [leaving logging to the backend](guide/logging.md#leaving-logging-to-the-backend).
- With `berlioz.errors.handle=false`, an error page that the container dispatches to after Berlioz sends an error no longer finds the exception in `javax.servlet.error.exception`. A custom error page (a JSP or servlet of the application) that reads it should fall back to `org.pageseeder.berlioz.error_exception` (`ErrorHandlerServlet.BERLIOZ_ERROR_EXCEPTION`). Berlioz's own `ErrorHandlerServlet` and `GetErrorDetails` need no change. See [`berlioz.errors.handle`](guide/error-handling.md#berliozerrorshandle--error_handle).

## Upgrading to 0.14.5

0.14.5 reduces what the kickstart web fragment exposes by default and scopes the `berlioz-reload` control parameter.

- The default `*.xml` output (no `xml/{GROUP}.xsl` for the group) no longer includes the `<header>` or internal `<content>` attributes such as `@generator`, `@etag` and `@profile*`. Clients reading `header/…` from the default `.xml` output need an application template. See [Default XML and source output](guide/xslt.md#default-xml-and-source-output).
- The `*.src` mapping now returns `404` unless the request is authorized for Berlioz control. No code should rely on `.src`; developers who use it locally should set `berlioz.control.network=loopback` (as most already do for the control parameters), or `berlioz.control.key`.
- `GetBerliozConfig` reports a new `requires-control` servlet field, the stylesheets selected so far (`stylesheet/selection`), the XSLT processor (`xslt-processor`) and the servlet container (`container`). Clients that treated every child of `berlioz-config` as a servlet should select `servlet` elements.
- `ListRuntimeServices` reports the `source` of each service and the declarations it overrides (`overridden`), which were previously only logged as warnings.
- `GetBerliozConfig` lists Berlioz servlets that are not initialized yet, with only `name`, `mappings` and `initialised="false"`, and now reports application-relative stylesheet paths such as `/xslt/html/{GROUP}.xsl` (as `xslt/html/{GROUP}.xsl`) that were previously withheld.
- `reload-services`, `clear-xsl-cache` and `reset-etags` are deprecated: use `berlioz-reload=services`, `berlioz-reload=xslt` and `berlioz-reload=etags`. They keep working until 1.0. `berlioz-reload=true` is unchanged. See [Control parameters and scoped reload](guide/administration.md#control-parameters).
- `GetCPUTime` is deprecated: use `GetCpuSample`, which returns cumulative counters; compute the usage between two samples.
- A configuration reload that fails to parse now keeps the last valid configuration instead of reverting every option to its default (which also turned off control authorization).
- A `<response-code>` declared directly under `<service-config>` now applies to every service whose group and service declare none. It was previously ignored, so those services used the default rule (`use="name:*" rule="highest"`) and may now compute a different status code. Remove the root-level element to keep the previous behaviour. `ListRuntimeServices` reports which rule applies in `response-code/@origin`.

## Upgrading to 0.14.3

0.14.3 adds classpath overlay discovery, classpath-backed XSLT, and two new runtime diagnostics. None of it requires a configuration change for an existing filesystem-only application:

- An application with a `WEB-INF/config/services.xml` and no classpath overlay dependencies behaves exactly as before: there is nothing on the classpath to discover, so filesystem services remain the only source, and existing mapping precedence is unchanged.
- Existing `resource:` stylesheet references continue to resolve exactly as before, but `resource:` is now deprecated and will be removed in 1.0 — `classpath:` is the canonical spelling and the only form that will remain. Migrate existing `resource:` references when convenient; there is no behavior change to work around before 1.0.
- `services!*.xml` filesystem modules now load in deterministic lexical order. Previously this followed directory-listing order, which was not guaranteed across platforms; an application relying on a specific non-alphabetical load order (uncommon, since override behavior did not previously distinguish file origin) should rename its modules accordingly.
- A failed *reload* (not startup) now keeps serving the last successful registry, including its warnings and ETags, instead of leaving the application with a cleared registry while the retry is pending. This is a reliability fix, not a behavior an application should have depended on.
- Adding a classpath overlay dependency is new, additive behavior: it only takes effect once such a dependency is actually present on the classpath. Filesystem declarations deterministically override classpath declarations for the same method and URI pattern, so an existing application can add an overlay dependency without its own `services.xml` losing precedence.
- `org.pageseeder.berlioz.generator.GetLiveServices` is renamed to `org.pageseeder.berlioz.generator.ListRuntimeServices`. `GetLiveServices` remains available as a deprecated forwarding alias with identical behavior and output until removal at 1.0; existing `services.xml` generator references do not need to change, but new configuration should reference `ListRuntimeServices` directly.
- Redirect validation now ignores `X-Forwarded-Host` and `X-Forwarded-Proto` by default. Behind a reverse proxy, configure trusted forwarded-header handling in the servlet container so its request host, scheme, and port reflect the public origin. If container handling is unavailable, `berlioz.redirect.trust-forwarded-headers=true` restores header-based origin detection only when every request passes through a trusted proxy that overwrites these headers and direct backend access is prevented.

## Upgrading to 0.14.1

- `GetMatchingService` has a single root element with a `matched` attribute (JSON: `matched` field) for both the found and not-found cases. Clients that distinguished the two cases by root element should read `matched` instead.
- `ErrorHandlerServlet` renders errors in the media type configured for the Berlioz servlet that handled the request, rather than inferring it from the URL extension. JSON errors are always `application/problem+json`, even with `berlioz.errors.problem=false`.
- Errors for unknown non-asset extensions now use the HTML failsafe page instead of raw XML; `.xml` and `.src` still return raw XML.
- A direct service whose single generator supports no output format is now rejected at load time instead of being registered silently.

## Upgrading to 0.14.0

0.14.0 moves the defaults to the production-oriented side. Each change keeps an opt-out until 1.0, but the opt-outs are deprecated.

- **Problem Details by default.** `ErrorHandlerServlet` emits RFC 9457 Problem Details. Error stylesheets that match the legacy `<server-error>`/`<client-error>` elements must be updated, or set `berlioz.errors.problem=false` temporarily; the legacy format now uses a unified `<error http-class="…">` element.
- **Minimal error detail by default.** `berlioz.errors.detail` defaults to `minimal` (previously `full`): no stack traces, exception classes, headers or parameters in error responses. Set it to `standard` or `full` in development.
- **Control parameters closed by default.** `berlioz-reload` and `berlioz-profile` are ignored unless the request is authorized through one of:
  - `berlioz.control.key`: a shared secret sent as `Authorization: Berlioz <key>`;
  - `berlioz.control.network`: `loopback` or `lan`, for development only;
  - the delegated request attribute `ControlAuthorization.CONTROL_AUTHORIZED_ATTRIBUTE`, set by the host application's own filter.
- **No GET-via-POST fallback.** A `POST` no longer falls back to a service mapped to `GET`. Map the service to `POST`, or set `berlioz.http.get-via-post=true` temporarily.
- **XML 1.0 headers by default.** The `0.9` header's compatibility elements (`<group>`, `<service>`, `<path-info>`, `<host>`, `<port>`, `<url>`, `<query-string>`) are no longer emitted. Update XSLT templates that use them, or set `berlioz.xml.header.version=0.9` temporarily.
- **XSLT failures** produce a standard HTTP 500 error response through the error handling pipeline, so custom error stylesheets apply to them.
