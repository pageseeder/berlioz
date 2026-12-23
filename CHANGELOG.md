# Changelog

All notable changes to Berlioz are documented in this file. The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

Berlioz is pre-1.0: minor versions (0.13, 0.14) may contain breaking changes, which are listed with upgrade instructions in the [upgrade guide](docs/upgrading.md). Planned work is in the [roadmap](ROADMAP.md).

## [Unreleased]

## [0.14.10] — 2026-12-23

The final 0.14 release stabilizes the request, parameter and exception APIs,
keeps each generator's configuration separate and limits sensitive details in
error responses. Java 11 and `javax.servlet` 4.0 remain the requirements.
See the [upgrade guide](docs/upgrading.md#upgrading-to-01410) for changes to
exception subclasses, custom parsers and error settings ahead of 0.15.0.

### Added

- `berlioz.errors.inline` sets whether errors thrown by generators are kept within the page (`true`) or handled as an error response (`false`). It replaces `berlioz.errors.generator-catch`. The default remains `true` in 0.14.10 and changes to `false` in 0.15.0. Berlioz warns at startup and on reload if the option is unset. See the [upgrade guide](docs/upgrading.md#upgrading-to-01410).

### Changed

- The [services guide](docs/guide/services.md#url-patterns) and [generator guide](docs/guide/generators.md#reading-parameters) clarify path selection, template precedence and how URI variables and generator parameters replace submitted values.
- The Javadoc shows `@Beta` on the types and members it applies to. The upgrade guide explains what to expect from beta APIs; see [API stability](docs/upgrading.md#api-stability).
- `@Beta` is retained at runtime, so that administration tools can detect beta generators through reflection. Classes compiled against earlier versions must be recompiled for their own `@Beta` annotations to be visible.
- `OutputWritable`, `HttpResponses.allow`, `StylesheetLocation.select` and `StylesheetLocation.countClasspathCopies` are no longer beta APIs. Their behavior is unchanged.
- `Request`, `ParameterBuilder`, `TypedParameter`, `ParameterSpec`, `HttpException`, `InvalidParameterException` and `UpstreamException` are no longer beta APIs.
- `ProblemExtension` and `ServiceStatusRule`, including `CodeRule` and `SelectType`, are no longer beta APIs. `ServiceStatusRule.Origin` remains beta.
- `LifecycleListener` and `InitServlet.registerListener` are no longer beta APIs. `ListenerOutput` remains beta.
- `BerliozOption.CONTROL_KEY`, `BerliozOption.CONTROL_NETWORK`, `BerliozOption.ERROR_HANDLE` (renamed from `ERROR_HANDLER`) and `BerliozOption.ERROR_STYLESHEET` are no longer beta APIs.
- The key set with `berlioz.control.key` is compared in constant time, so that response times do not reveal how much of a submitted key is correct.
- `ParameterSpec` and `Request.parameter(ParameterSpec)` accept a nullable type, such as `ParameterSpec<@Nullable LocalDate>`, for specs that end with `optional()`. This only affects null analysis.
- A custom parser passed to `ParameterBuilder.as` rejects a value by returning `null`, as it does by throwing an exception. The parameter was treated as absent, so `optional()` ignored the invalid value and `required()` reported that the parameter was missing. See the [upgrade guide](docs/upgrading.md#upgrading-to-01410).
- `HttpException.getHttpCode()` is now final. Subclasses that override it must pass the status to the superclass constructor, remove the override and recompile. See the [upgrade guide](docs/upgrading.md#upgrading-to-01410).
- With `berlioz.errors.inline=false` (formerly `generator-catch=false`), Berlioz now preserves the type, title, detail and extensions of a single `HttpException` when its status matches the response status. At `standard` and `full` detail levels it also includes diagnostic members. Multiple generator failures still produce a generic problem. See the [upgrade guide](docs/upgrading.md#upgrading-to-01410).

### Deprecated

- `berlioz.errors.generator-catch` and `BerliozOption.ERROR_GENERATOR_CATCH`, renamed to `berlioz.errors.inline` and `ERROR_INLINE`, to be removed in 1.0. The former name is used when `berlioz.errors.inline` is not set.
- `BerliozOption.ERROR_HANDLER` is now a deprecated alias for `ERROR_HANDLE` and will be removed in 1.0. Use the new enum name in `switch` labels and `BerliozOption.valueOf`. The `berlioz.errors.handle` property is unchanged.

### Fixed

- Distinct generator instances that compare equal now keep their own parameters, names and targets. Previously their parameters were combined and one generator's name or target could replace another's, affecting output and response status selection. See the [upgrade guide](docs/upgrading.md#upgrading-to-01410).
- The `detail` of an invalid parameter problem now omits the rejected value, which may be sensitive. For example, `Parameter 'page' value 'abc' is not a valid integer` becomes `Parameter 'page' is not a valid integer`. The exception message still contains the value. See the [upgrade guide](docs/upgrading.md#upgrading-to-01410).
- When an XSLT transformation fails and `berlioz.errors.detail` is `minimal`, the error response contains a generic message. It contained the message of the XSLT processor, which can reveal file paths or details of the stylesheet. The deprecated legacy XML format also omits `<collected-errors>` at this level. `standard`, `full` and the log still have it.
- The problem Berlioz generates for an `HttpException` now has the status returned by `getHttpCode()`. If an override of `toProblem()` returns a different status or `null`, Berlioz logs a warning and uses the default problem for the exception. Previously a mismatch could turn an error into a `200` response, and `null` caused a `NullPointerException`.
- The headers of an `HttpException` that are managed by the framework, such as `Location` and `Set-Cookie`, are ignored when Berlioz renders the error outside the service, as they are when `berlioz.errors.inline` is `true`.
- A `Content-Length` header set by a generator, on a `Response` or an `HttpException`, is ignored with a warning, like other headers managed by the framework. It was sent as is, and a value that did not match the output could truncate or break the response.
- An `UpstreamException` without a message, such as one created from the message of a cause that has none, is answered with its `502` problem. It caused a `NullPointerException` while the error was handled.
- The `reason` of an invalid parameter problem no longer depends on the default locale of the server. With a Turkish locale, it was `ınvalıd-format` instead of `invalid-format`.

## [0.14.9] — 2026-12-21

Error pages preserve the original status when the request body cannot be read.
Generators receive all values of repeated parameters, and response headers
are matched case-insensitively. See the [upgrade guide](docs/upgrading.md#upgrading-to-0149)
for changes to error pages, filters and logging.

### Added

- `QueryBodyParameters.parseAll` returns every value of each parameter in the body of a `QUERY` request, as a `Map<String, List<String>>`. `parse` still returns only the first value of each.
- `HttpHeaders` constants for common standard headers: `Accept-Patch`, `Authentication-Info`, `Content-Disposition`, `Content-Security-Policy`, `Content-Security-Policy-Report-Only`, `Cookie`, `Cross-Origin-Embedder-Policy`, `Cross-Origin-Opener-Policy`, `Cross-Origin-Resource-Policy`, `Deprecation`, `Link`, `Origin`, `Permissions-Policy`, `Referrer-Policy`, `Sec-Fetch-Dest`, `Sec-Fetch-Mode`, `Sec-Fetch-Site`, `Set-Cookie`, `Strict-Transport-Security`, `Sunset`, `X-Content-Type-Options` and `X-Frame-Options`.
- `FilePaths.forLog` returns the path of a file to write to the log, relative to `[webinf]`, `[appdata]` or `[webroot]` when the file is in one of these folders.

### Changed

- While an error is rendered, Berlioz exposes only the parameters of the query string, parsed from the query string itself, and no longer reads the parameters of the request that failed, which could read its body. Error pages, including the `http-parameters` of the legacy error format, no longer show the fields of a submitted form. A filter that removes or sanitizes parameters must apply the same changes to the value returned by `getQueryString()` and to the `javax.servlet.forward.query_string` attribute when present. See the [upgrade guide](docs/upgrading.md#upgrading-to-0149).
- The log shows file paths relative to `[webinf]` or `[appdata]`, as the startup report does, and to `[webroot]` for files elsewhere in the web application, such as bundled scripts and styles. Files outside these folders, messages at `DEBUG` level, exception messages and stack traces, and the `Root` line of the startup report keep full paths.
- The built-in JSON writer is reported at `INFO` (`Using the built-in JSON writer`), like the other JSON providers, instead of a warning that no JSON implementation was found: it is a supported choice.
- `Xml.parse` logs `Parsing file` at `DEBUG` instead of `INFO`, as it is logged for every file parsed. See [logging](docs/guide/logging.md#files-parsed) to switch it on.

### Deprecated

- `HttpHeaders.CONTENT_MD5`, `HttpHeaders.PRAGMA` and `HttpHeaders.WARNING`, to be removed in 1.0. `Content-MD5` was removed from HTTP by RFC 7231, `Pragma` is deprecated and `Warning` obsoleted by RFC 9111. Use `Cache-Control` instead of `Pragma`, and the `Content-Digest` or `Repr-Digest` fields of RFC 9530 instead of `Content-MD5`.

### Fixed

- `Response` and `HttpException` now compare header names case-insensitively for lookup and replacement. The last name and value win even when XML or JSON generators use different capitalization for the same header.
- `MockContentRequest` now treats an empty scalar parameter as absent, like the servlet request wrapper. `parameterValues` still preserves empty strings. A missing or empty date now returns `null`.
- The `ParameterSpec` Javadoc now uses the available terminal methods and explains when defaults apply.
- An error page keeps the status of the original error when the body of the request that failed cannot be read. On Jetty 12, the error page of a `POST` sent with `Expect: 100-continue` could answer `500`, and that of a form over the size limit of the container `400`.
- `Request.parameterValues`, and the deprecated `ContentRequest.getParameterValues`, return every value of a repeated parameter, as documented, instead of only the first. This includes the form body of a `QUERY` request, whose values follow those of the query string. `getParameter` still returns the first value, and a URI variable or a parameter configured on the generator still replaces the values submitted with the same name. The `GetParameters` generator now outputs repeated values, subject to its existing limits of 50 distinct names and 20 values per name.
- A redirect or relocation filter whose `config` path is not valid for the file system has no effect, as its warning at startup says. The requests through the filter failed.

## [0.14.8] — 2026-12-14

Clearer startup and shutdown reports, private caching by default,
and more reliable lifecycle listeners.

### Added

- Console colors: when the `berlioz.color` system property is `always`, the startup and shutdown lines (`[BERLIOZ_INIT]`, `[BERLIOZ_STOP]`) are colored, with warnings (`(!)`) in yellow, `OK` sections in green and `FAIL` sections in red, and the console logging that Berlioz applies when no logging configuration file loads colors the level and logger name. A missing or other value means `never`, and a non-empty `NO_COLOR` environment variable turns colors off, so production servers and tests are unchanged. The berlioz-dev Gradle plugin sets the property for local development. See [configuration](docs/guide/configuration.md#console-colors).
- `berlioz.console` sets how much the startup and shutdown report shows: `quiet` (one summary line, then every warning and error), `normal` (the default) or `verbose` (also every file looked at, every built-in option with its origin, and stack traces). It is read from the servlet init parameter `console`, the context parameter `berlioz.console`, the system property `berlioz.console` or the environment variable `BERLIOZ_CONSOLE`. See [configuration](docs/guide/configuration.md#startup-console).
- The new `ListenerOutput` beta API lets lifecycle listeners report progress with `info(String)` and warnings with `warn(String)` during startup and shutdown. The `quiet`, `normal` and `verbose` reports identify the listener and count its warnings in the summary. The `legacy` console prints warnings with `(!)` and omits the listener name and count. See [listener output](docs/guide/configuration.md#listener-output).
- `NotFoundServlet` answers every request with `404 Not Found`, through `sendError`, so the application's error pages apply.

### Changed

- Cacheable responses without a service, servlet or global cache-control setting now use `Cache-Control: private, no-cache` instead of `no-cache`, and responses that are not cacheable use `private, no-cache` instead of `no-cache`. Shared caches no longer store them; browsers still store and revalidate them as before. An explicitly empty global setting or servlet init parameter uses the default instead of `no-cache` (global) or an empty header (servlet). Set `berlioz.http.cache-control=no-cache` to retain the previous header of cacheable responses. See the [upgrade guide](docs/upgrading.md#upgrading-to-0148).
- The startup and shutdown report has a new format. Each section (*Mode*, *AppData*, *Overlays*, *Services*, *Logging*, *Config*, *Lifecycle*) has one status line, `OK`, `WARN`, `FAIL` or `INFO`, with its section name in a fixed-width column; warnings are distinguished from errors. The first line, at startup and at shutdown, names the versions of Berlioz and Java and the servlet container, followed by the `Root` folder of the application, aligned with the section labels, instead of `Application base` with its `WEB-INF` folder; the last line gives the duration and the number of errors and warnings, such as `Started in 412 ms with 1 warning`, or `Started successfully in 412 ms` without problems, instead of `Done!` whatever happened. *Config* lists the built-in options that differ from their default instead of five fixed options, warns about deprecated options that are set, and reports the settings that relax a security default as `INFO`, in every mode, without counting them as warnings (`berlioz.errors.detail` other than `minimal`, `berlioz.control.network` other than `off`, `berlioz.redirect.trust-forwarded-headers=true`). Deprecated option values are no longer logged while the report is printed; they are logged when the configuration is reloaded, and `berlioz.control.network` is no longer logged as a warning. With `berlioz.console=legacy`, which does not show them, the warnings, errors and `INFO` lines reported once logging is configured, such as deprecated options and settings that relax a security default, are logged instead. *Overlays* names each overlay JAR with its version. A missing `config.xml` is a warning, as Berlioz runs on its defaults. Exceptions take one line, with their causes; stack traces are printed at `verbose`, and from the *Lifecycle* section onwards exceptions are also logged. When an unexpected exception stops the startup, the lines not yet printed are printed, followed by a last line naming the exception, such as `Failed to start after 412 ms: …`. With colors, the status and section name are colored, green and yellow are the bright variants, `INFO` is sky blue, the `Starting Berlioz` and `Stopping Berlioz` title and the `Started` or `Stopped` text of the last line are bold pink, the number of errors on the last line is red and of warnings yellow, modes, property names and values are lavender, and the statuses are `✓`, `!`, `✗` and `»` when standard output can encode them. Set `berlioz.console=legacy` to print the 0.14.7 text until 1.0. See the [upgrade guide](docs/upgrading.md#upgrading-to-0148).
- The kickstart web fragment maps the JSP extensions (`*.jsp`, `*.jspf`, `*.jspx`, `*.xsp` and their upper case) to `NotFoundServlet`. Jetty's default descriptor maps them to its JSP servlet, which answers `500` when JSP support is not configured, as with Berlioz; they now get a `404`. A listener of the fragment, `JspNotFoundListener`, maps each extension that the application has not mapped itself: an application that serves JSP maps these extensions to the JSP servlet in its own `web.xml`, and the others still get a `404`. Set the context parameter `org.pageseeder.berlioz.kickstart.jsp-not-found` to `false` to map none of them, or declare a servlet named `NotFound` to answer them with another servlet.
- Lifecycle listeners are stopped in the reverse order they were started, so that a listener stops before the listeners registered before it, which it may depend on. They were stopped in the order they were started.

### Deprecated

- `berlioz.console=legacy`, which prints the 0.14.7 startup and shutdown text, to be removed in 1.0.
- Legacy overlays, the archives in `WEB-INF/overlays/` that Berlioz unpacks on top of the application at startup; they will no longer be unpacked in 1.0. The startup console reports each one as a warning. Package them as [overlays](docs/guide/overlays.md), ordinary JAR dependencies that Berlioz reads in place. See the [upgrade guide](docs/upgrading.md#upgrading-to-0148).

### Fixed

- A web application deployed from a WAR that the container does not unpack (Jetty `extractWAR=false`, Tomcat `unpackWARs="false"`) fails to start with a message saying that Berlioz requires an unpacked web application, instead of a `NullPointerException`. `InitServlet`, `BerliozServlet` and the redirect and relocation filters check it the same way.
- Every lifecycle listener is started, even when another fails to start. Once a listener had failed, the listeners after it were not started, although the console reported each one as started; each failure is now reported on its own line.

### Security

- A config folder that Berlioz rejects is no longer used: an invalid name, such as one containing `..` or a path separator, or a folder that resolves outside `WEB-INF`, such as through a symbolic link. Berlioz reports it and uses `config` instead. The folder was rejected to prevent path traversal, but Berlioz still loaded `services.xml` and the configuration files from it. When `config` itself resolves outside `WEB-INF`, it is reported and still used, as there is no other folder to fall back to.
- The startup console prints text from configuration and from exceptions safely: control characters are replaced and credentials in URLs are redacted in the invalid config folder name, the application data path, exception messages, and the problems and failures that logback reports while loading a configuration file, also in the configuration snapshot and with `berlioz.console=legacy`. A control character could otherwise move the cursor or change colors in a terminal.

## [0.14.7] — 2026-12-06

Stricter redirect validation, safe logging of untrusted values,
and a Jetty 12 sample and overlay test server.

### Added

- `SafeStrings`: makes untrusted text safe to write to a log (`forLog`, `pathForLog`, `urlForLog`), to a diagnostic (`forDiagnostic`) or to an HTTP header (`forHeader`). Berlioz uses it wherever it logs or reports such text.
- `HttpRequests.baseURL(HttpServletRequest)`: the scheme, host and port of the request, honouring `X-Forwarded-Proto` and `X-Forwarded-Host` only when `berlioz.redirect.trust-forwarded-headers` is enabled, like redirect validation.

### Changed

- A request with an HTTP method that Berlioz does not support, such as `PROPFIND` from a WebDAV client or a scanner, is logged as a warning rather than an error. It is still answered `501 Not Implemented`, as RFC 9110 recommends, but the client caused it and it could trigger alerts on `ERROR` events. A 501 returned by the application, such as one thrown by a generator, is still logged as an error.
- Client errors (4xx) routed by `BerliozServlet` are logged at `INFO` rather than as warnings, except `405 Method Not Allowed`: they are part of normal traffic, such as a `404` for a path that no service matches, which the container's access log already records. The 405 and the 501 above remain warnings, as they point to a misconfiguration or to probing. Server errors (5xx) are still logged as errors.
- The exception of a client error, such as an `HttpException` with a 4xx status thrown by a generator, is only logged at `DEBUG`, rather than with its stack trace in a warning. The line that `GeneratorOutcome` logs when a generator throws (`Handling … thrown by …`) is at `INFO` for such an exception, with its status, and remains a warning for any other exception.
- The sample application is renamed `samples/minimal` (from `samples/minimal-gretty`) and runs on the `org.pageseeder.berlioz-dev` Gradle plugin (embedded Jetty 12, EE8) instead of Gretty (Jetty 10). Run it with `./gradlew :samples:minimal:appRun`; it needs a Java 17 toolchain. The overlay deployment test (`./gradlew overlayIntegrationTest`) also moves from Jetty 10 to Jetty 12 in EE8 mode, as Jetty 10 is end of life. The libraries still target Java 11.
- The errors caused by the client, a 4xx or the 501 above, are logged with the method and path of the request, such as `Unsupported HTTP method (PROPFIND /home.html) [501]` or `Resource not found (GET /missing.html) [404]`. Control characters are escaped, both are truncated, the query string is left out, and path parameters, which may carry a session identifier (`;jsessionid=…`), are redacted. The message of the response is unchanged. The `DEBUG` line `No matching service for:` is removed, as the `404` line now names the path.
- The startup log reports only the logging configuration files that Berlioz finds, as it does for the other configuration files, rather than a `not found` line for each file it looks for. When no file configures logging, `Logging: no logging configured, looked for:` is followed by each file looked for, in order, such as `[appdata]/config/logback-dev.xml`. The logging diagnostic still lists every file with its outcome.

### Security

- The redirect URL that `BerliozServlet` logs when it blocks an unsafe redirect (`Blocked unsafe redirect URL`), or at `DEBUG` when it redirects, is redacted and escaped. It may be built from request parameters, such as a `next` parameter: control characters in it could forge log lines, and its query or user information could hold a credential. The value of every query parameter and the user information are now replaced by `[REDACTED]`, control characters are escaped, and the URL is truncated.
- Values from the client are escaped and truncated wherever Berlioz logs them, so that control characters cannot forge log lines: the request path logged by `ErrorHandlerServlet` when it fails to handle an error and on an auto forward, by `BerliozServlet` on an I/O error or when a service does not support the output format, and by `RelocationFilter` and `RedirectFilter` when they relocate or redirect. The redirect target logged by `RedirectFilter`, and included in the message of the `ServletException` it throws for an unsafe or relative redirect, is redacted like the redirect URL above.
- A request parameter that `HttpRequestWrapper` cannot parse as a number or date is logged at `INFO`, rather than as an error (or a warning for a date) with a stack trace: the client caused it, and it could trigger alerts on `ERROR` events. The line names the parameter and gives the message of the exception, which includes the value, escaped, truncated to 128 characters and redacted when the name is sensitive, such as `token`. The value was written as received.
- A relocation target that contains a control character once fully decoded, such as `%0a` or `%250a`, is ignored with a warning, like a target that resolves to a protected path. A raw line break was removed, but an encoded one was dispatched.
- The load failure that `GetRedirectConfig` reports for a redirect or relocation file is redacted like the other diagnostics.
- `HttpRequests.isSafeRedirectURL`, which `BerliozServlet` and `RedirectFilter` use to validate redirects, only accepts relative, `http` and `https` URLs. It checked the host of an absolute URL but not its scheme, so `javascript://<host>/…` or `ftp://<host>/…` passed for the request's own host. See [ADR 0017](docs/decisions/0017-redirect-only-to-web-urls.md).
- A redirect from HTTPS to HTTP is rejected, unless a `RedirectPolicy` permits it for an external host, such as the loopback redirect URI of a native application. Hosts in `berlioz.redirect.allowed-hosts` are permitted over HTTP only from an HTTP request.
- A same-host redirect URL without a port is checked against the default port of its scheme. `https://example.org/` was accepted from a request on `example.org:8443`, and `http://example.org:443/` from one on port 80. An HTTP-to-HTTPS upgrade is still permitted on any port.
- `RedirectFilter` sends the target of a rule such as `/old` → `/new` as is, `Location: /new`, which the client resolves against the URL it requested. It prefixed the target with a scheme and port taken from `X-Forwarded-Proto` and `X-Forwarded-Host`, even with `berlioz.redirect.trust-forwarded-headers` disabled, so an HTTPS request carrying `X-Forwarded-Proto: http` was redirected to `http://`, and the redirect could be cached for a day. Absolute targets are unchanged.
- `HttpLocation.toBaseURL` honours `X-Forwarded-Proto` and `X-Forwarded-Host` only when `berlioz.redirect.trust-forwarded-headers` is enabled. It always trusted them, and took the host from the container but the scheme and port from the headers. The first time it ignores `X-Forwarded-Proto`, it logs a warning naming the option. No deprecated option restores the former behavior ([ADR 0018](docs/decisions/0018-trust-forwarded-headers-only-by-opt-in.md)).

### Deprecated

- `HttpLocation.toBaseURL`, to be removed in 1.0: use `HttpRequests.baseURL`, or a path such as `/next` to redirect to the same origin.

### Fixed

- With `berlioz.redirect.trust-forwarded-headers` enabled, an `X-Forwarded-Host` holding an IPv6 literal, such as `[2001:db8::1]:8443`, is split at the colon after the closing bracket. It was split at its first colon, so the host became `[2001` and the port was lost, and a same-host absolute redirect to that address was rejected.
- With `berlioz.redirect.trust-forwarded-headers` enabled, only the first value of a comma-separated `X-Forwarded-Host` or `X-Forwarded-Proto` is used, such as `public.example` in `public.example, proxy.internal`, as chained proxies send. The whole list was read as one host, and a list in `X-Forwarded-Proto` was ignored, so a same-host absolute redirect was rejected and `HttpRequests.baseURL` returned an invalid URL.
- With `berlioz.redirect.trust-forwarded-headers` enabled, an `X-Forwarded-Host` without `X-Forwarded-Proto` sets the port as well as the host: the port it names, such as `8443` in `public.example:8443`, or else the default port of the scheme. The port of the server behind the proxy was kept, so a same-host absolute redirect to `http://public.example/next` was rejected when the server listened on `8080`, and `HttpRequests.baseURL` returned `http://public.example:8080`.
- The startup log names each configuration file with the folder it is in. When `config-<mode>.xml` was not in the application data folder, Berlioz loaded it from `WEB-INF/config` but logged `Config: found [appdata]/` followed by its absolute path; it now logs `Config: found [webinf]/config/config-<mode>.xml`. The logging configuration files are named the same way, such as `Logging: found [webinf]/config/logback.xml`.
- A stylesheet whose folder does not exist, such as `xslt/json/` on a site with only HTML stylesheets, no longer logs a warning with a `NoSuchFileException` stack trace (`Unable to scan template directory`) when its fallback is compiled, nor again on each check in `auto` mode. A request for an error page in JSON, such as a `404` for a `.json` URL, could log it. The missing stylesheet is still reported (`Unable to find template file … using fallback`), and once the folder and stylesheet are created, `auto` mode loads it.
- An error met while scanning a stylesheet's folder in `auto` mode, such as a file deleted during the scan, is logged as a warning and the stylesheet kept, rather than failing the request with an `UncheckedIOException`.
- An `IllegalArgumentException` thrown while `BerliozServlet` processes a request, such as a `NumberFormatException`, is no longer answered `501 Unsupported HTTP method` with the exception discarded. Only an unknown HTTP method is answered 501; other exceptions reach the container with their cause, as they do for requests dispatched through `doGet` and the other `doXXX` methods, and the container answers 500.

## [0.14.6] — 2026-11-13

Richer administration diagnostics, explicit native logging configuration,
and reliability fixes for error handling and redirect reloads.

### Added

- `ErrorHandlerServlet.BERLIOZ_ERROR_EXCEPTION` (`org.pageseeder.berlioz.error_exception`): the request attribute holding the exception of an error routed by Berlioz.
- `GetRedirectConfig` generator and `RedirectFilter.diagnosticSnapshot()`: every `RedirectFilter` and `RelocationFilter` instance with its `config` parameter, whether the file exists, the status and time of the last load, its failure, the rules loaded, with redacted targets, and the rules ignored because a pattern is missing or invalid, with their position and reason (XML and JSON). `RedirectConfig.patterns()` and `RelocationConfig.patterns()` return the loaded rules, and `ignored()` the ignored ones (`IgnoredRule`).
- `GetLoggingConfig` generator and `AppInitializer.loggingSnapshot()`: how Berlioz configured logging at startup, with each Logback and Log4J file in the order considered, its folder and relative path, its outcome (`absent`, `ignored`, `loaded`, `loaded-with-errors`, `failed`), the file in use, and whether Berlioz fell back to the console (XML and JSON). The problems reported while loading a file and the reason of a failure are only included when `berlioz.errors.detail` is not `minimal`.
- `GetLoggingConfig` reports the SLF4J `backend` (`logback`, `log4j2`, `jul`, `simple`, `nop` or `unknown`), how logging ended up as `configuration` (`file`, `console-default`, `native` or `none`), and, when set, the documented system property locating the backend's native configuration as `native-setting`, with its value sanitized at every detail level.
- `berlioz.logging` option (`auto` or `native`), read like the mode from the servlet init parameter `logging`, the context parameter `berlioz.logging`, the system property `berlioz.logging` or the environment variable `BERLIOZ_LOGGING`. With `native`, Berlioz looks at none of its logging files and leaves logging to the backend's native configuration. In `auto`, Berlioz prints a notice when it loads its own Logback file while `logback.configurationFile` is set.
- `GetGlobalConfig` reports the outcome of the last attempts to load the global configuration: `load-status` (`pending`, `ready`, `startup-failed` or `reload-failed`), `loaded` and `failed` times, and, after a failure, `load-failure` with the name of the file. A failed reload kept the last valid configuration but was only logged. The line and the parser's description of the error are only included when `berlioz.errors.detail` is not `minimal`. `GlobalSettings.getLoadDiagnostics()` returns the same information (`ConfigLoadDiagnostics`).
- `status` attribute on redirect rules (`301`, `302`, `307` or `308`), so that `RedirectFilter` can send method-preserving redirects (307 and 308). It takes precedence over `permanent`; without either, a redirect is temporary (302), as before. The schema and the DTD declare it. `RedirectPattern.status()` and `RedirectLocation.status()` return the status, a new `RedirectPattern(URIPattern, URIPattern, ContentStatus)` constructor accepts it, and `isPermanent()` is `true` for 301 and 308. `GetRedirectConfig` reports the `status` of each rule.
- `ConfigurationSnapshot.entries()` and `fields()` return the content of a diagnostic snapshot, such as `RedirectFilter.diagnosticSnapshot()` or `AppInitializer.loggingSnapshot()`, as unmodifiable maps keyed by the names of the XML/JSON schema, so code can read it without parsing the output of `writeTo`. Values are a `String`, `Boolean`, `Long`, `List<String>`, nested map or list of maps.
- `Redaction.redactValue(String)` redacts credentials whatever the name of the value: the password of a URL (or its user information without password) and the values of parameters with a sensitive name. `Redaction.redactUriPattern(String)` redacts a URI pattern such as a redirect target.

### Changed

- The `redirects` reload scope reaches every `RedirectFilter` and `RelocationFilter`, whatever its mapping. It applied only to the filters that the reload request passed through, so a filter mapped to other paths kept its old rules until a restart. Each filter now loads its rules again on its next request after a reload. `X-Berlioz-Reload` lists `redirects` for a reload made through `BerliozServlet` when a filter with a `config` file is initialized.
- A `RelocationFilter` configuration that fails to load is logged as an error, as for `RedirectFilter`, rather than a warning.
- `Redaction.redact(name, value)` and `Redaction.redactHeader(name, value)` also redact the content of values whose name is not sensitive, so `GetGlobalConfig`, `GetSystemProperties` and error details no longer show a credential in a URL, such as `jdbc:postgresql://app:s3cret@db/app`, or in a parameter, such as `?password=s3cret`. `GetSystemProperties` also redacts the program arguments of `sun.java.command`.

### Deprecated

- The `permanent` attribute of redirect rules and the `RedirectPattern(URIPattern, URIPattern, boolean)` constructor; they will be removed in 1.0. Use `status="301"` instead of `permanent="yes"`, and remove `permanent="no"`. Without `status`, `permanent="yes"` still gives 301. Berlioz logs a warning when it loads a file that uses `permanent`.
- Loading Log4j 1 configuration files (`log4j-<mode>.properties`, `log4j.properties`) at startup; it will be removed in 1.0. Berlioz prints a deprecation notice when it loads one, and a notice when SLF4J uses another backend, since the file may then not configure Berlioz's logs.

### Fixed

- With `berlioz.errors.handle=false`, Berlioz no longer sets `javax.servlet.error.exception` before `sendError`, so Tomcat answers with the status of the error instead of handling it as an uncaught exception: with an error page for `java.lang.Exception`, as Kickstart declares, the error of a generator that throws, such as an `InvalidParameterException` (400), was answered 500. The exception is passed in `org.pageseeder.berlioz.error_exception` instead, which `ErrorHandlerServlet` and `GetErrorDetails` read.
- `RedirectFilter` and `RelocationFilter` without a `config` init parameter no longer fail every request with a `NullPointerException` (500); as logged at startup, they have no effect and pass requests through. A configuration file without rules is now logged as a warning rather than at info level, since the filter then does no useful work. Log messages of both filters name the filter instance.
- The error page of a `POST`, `PUT`, `DELETE`, `PATCH` or `QUERY` request is found: when rendering an error, `BerliozServlet` looks the service up as `GET` instead of answering `405 Method Not Allowed` and replacing the error message.
- `ErrorHandlerServlet` handles errors whatever the HTTP method; the error of a `PUT` or `DELETE` request was answered `405`, and that of a `PATCH` request `501`.
- Resetting an error response keeps the `WWW-Authenticate`, `Proxy-Authenticate`, `Allow` and `Retry-After` headers, so that the challenge of container authentication survives a `401` error page and a `405` keeps its `Allow` header.
- Logback configuration at startup no longer fails silently. When the last Logback file found could not be loaded, such as a malformed `logback.xml`, Berlioz left Logback reset with no appender, so nothing was logged; it now logs to the console at `INFO` level and says so. Errors that Logback reports without failing, such as an appender class that cannot be found, are printed instead of "logback config file OK"; with Logback 1.5, such an error can leave the whole file unapplied. When a file fails and a later one loads, for example `logback.xml` after a malformed `logback-<mode>.xml`, a warning naming the failed file is logged. Logback files are ignored, with a console message, when SLF4J is not bound to Logback. Logback 1.3 or later is supported.
- `berlioz-reload` is no longer applied a second time when Berlioz renders the error of an authorized control request. An error dispatch carries the parameters of the request that failed, so a reload that caused the error, such as `berlioz-reload=services` with an invalid services file, was requested again while the error page rendered, by `BerliozServlet` and by `RedirectFilter` and `RelocationFilter` mapped to error dispatches.
- Rules reloaded by a `RedirectFilter` or `RelocationFilter` are visible to every request thread, and loaded once per reload, even when requests arrive together, such as on first use after startup; the rules were held in a field that was not safely published, and each concurrent request parsed the file.
- `redirect-mapping-1.0.dtd` declares `permanent` as `yes` or `no`, as the schema and the parser do; it declared `true` or `false`, so a file written to the DTD failed validation and the redirect filter had no rules. Existing files that load need no change: the values accepted are the same as before.

## [0.14.5] — 2026-10-29

Small security improvements, a scoped `berlioz-reload`, and diagnostics requested by Berlioz Admin.

### Added

- Main JAR manifests declare stable `Automatic-Module-Name` values (`org.pageseeder.berlioz`, `org.pageseeder.berlioz.kickstart`, `org.pageseeder.berlioz.mock`), `Bundle-License: Apache-2.0`, `Implementation-Vendor-Id`, `Implementation-URL` and `Build-Jdk-Spec: 11`.
- The licence is included as `META-INF/LICENCE.md` in the main, sources and Javadoc JARs.
- `berlioz-reload` accepts a comma-separated list of scopes (`config`, `services`, `xslt`, `etags`, `redirects`) as well as `true`. Scopes are applied in a fixed order, an unknown scope rejects the whole request, and the applied scopes are reported in the `X-Berlioz-Reload` response header. `ReloadScope` and `ControlParameter` expose the scopes and control parameter names.
- `requires-control` servlet init parameter, restricting a Berlioz servlet to requests authorized for Berlioz control.
- `ListBerliozOptions` generator: the catalog of Berlioz options with type, default, description and deprecation (XML and JSON). Backed by new `BerliozOption` accessors `type()`, `description()`, `isDeprecated()`, `deprecatedSince()` and `removal()`.
- `GetCpuSample` generator returning cumulative CPU counters without blocking the request thread.
- `ListRuntimeServices` reports the configuration sources of the last successful load, load warnings, the cause of a failed reload (`load-failure`), the `loaded`, `failed` and `retry-after` timestamps, the declaring `source` of each service, the declarations it `overridden`, and `response-code/@origin`.
- `GetBerliozConfig` reports registered servlets that are not initialized yet, application-relative stylesheet paths, the `xslt-processor`, the servlet `container`, the stylesheets selected so far (`stylesheet/selection`) and `requires-control`.
- `ListThreads` and `GetThreadInfo` report blocked and waited counts, `in-native`, `deadlocked`, allocated bytes and lock owners; `GetThreadInfo` also lists locked monitors and synchronizers.
- JSON output for `GetGeneratorStatistics`.
- Public helpers for tools: `XsltResolvers.secure()`, `XsltResolvers.locate(…)`, `StylesheetLocation.select(webInf, path)`, `StylesheetLocation.countClasspathCopies(path)`, `ControlNetwork.matches(HttpServletRequest)`, and `Environment.getServerInfo()`/`getServletApiVersion()`.

### Changed

- Updated the optional Gson integration dependency to 2.15.0 and Jackson to 2.22.4.
- `GetSystemProperties` is a `Generator` with JSON output; properties are sorted by name.
- `ListThreads` is bounded to 2000 threads and 256 stack frames, stating the limits in the output when reached.
- A configuration reload that fails to parse keeps the last valid configuration instead of reverting every option to its default.

### Deprecated

- `reload-services`, `clear-xsl-cache` and `reset-etags`: use `berlioz-reload=services`, `xslt` and `etags`. Removal planned for 1.0.
- `GetCPUTime`: use `GetCpuSample`. Removal planned for 1.0.

### Fixed

- The published POMs of `pso-berlioz-kickstart` and `pso-berlioz-mock` now use their own names and descriptions instead of those of `pso-berlioz`.
- Group stylesheet selection no longer repeats filesystem path validation on each request.
- `X-Berlioz-Reload` reports only scopes applied by the filters and servlet reached by the request, including when a redirect ends processing early.
- `ListRuntimeServices` ETags now change when a configuration-only reload changes whether diagnostic details are included.
- A `<response-code>` declared directly under `<service-config>` was ignored; it now applies to groups and services that declare none.

### Security

- The kickstart default `*.xml` output no longer exposes the request `<header>` or internal `content` attributes (`@generator`, `@etag`, `@profile*`).
- The kickstart `*.src` mapping returns `404` unless the request is authorized for Berlioz control.
- `GetSystemProperties` redacts sensitive values.
- The control network check treats `Forwarded` and `X-Real-IP` like `X-Forwarded-For`.
- Forwarding addresses must be dotted-quad IPv4 or IPv6 literals; hostname-shaped values can no longer trigger DNS resolution during control authorization.

## [0.14.4] — 2026-10-20

### Added

- Group stylesheets fall back to `META-INF/berlioz/xslt/` on the classpath when the filesystem file is absent, so overlays no longer need a stub stylesheet in the host application. Filesystem files take precedence, including invalid ones. `XsltTransformer.location()` reports the selected source.

## [0.14.3] — 2026-10-16

Reusable overlays as ordinary JAR dependencies.

### Added

- Classpath overlay discovery: one `META-INF/berlioz/services.xml` per JAR (or exploded classpath directory) is loaded automatically. Classpath sources load before filesystem sources, so filesystem declarations take precedence for the same HTTP method and URI pattern. Override warnings name both declarations and their origins.
- `classpath:` prefix for primary and fallback XSLT, with a resolver that allows `xsl:import`/`xsl:include` within the same JAR and explicit `classpath:` references, and denies every network protocol.
- `GetBerliozConfig` and `GetErrorHandlerConfig` diagnostic generators reporting the deployed servlet and error handler configuration (XML and JSON).
- `ListRuntimeServices`, the new name of `GetLiveServices`.
- `ServiceSource`/`ServiceOrigin` descriptors in `ServiceLoader`; `load(File)` and `listServiceFiles()` remain source-compatible.
- `berlioz.redirect.trust-forwarded-headers` option.

### Changed

- Service loading is transactional: all sources are parsed and merged before the registry is published. A failed reload keeps serving the last successful registry and retries after 30 seconds.
- `services!*.xml` files load in lexical order instead of directory-listing order.
- Overlay generator classes are loaded through the web application's class loader.
- Classpath XSLT templates are treated as immutable under the `manual` and `auto` cache modes.

### Deprecated

- `resource:` XSLT prefix: use `classpath:`. Removal planned for 1.0.
- `GetLiveServices`: use `ListRuntimeServices`. Removal planned for 1.0.

### Security

- Redirect validation ignores `X-Forwarded-Host` and `X-Forwarded-Proto` by default.

## [0.14.2] — 2026-09-04

### Changed

- Updated Jackson to 2.22.2 and JSpecify to 1.0.1.

### Fixed

- Request wrappers no longer create an HTTP session unintentionally.

## [0.14.1] — 2026-07-25

Runtime introspection and HTTP `QUERY`.

### Added

- HTTP `QUERY` as a mappable method (`method="query"` in `services.xml`). `application/x-www-form-urlencoded` bodies are exposed as request parameters when the container does not parse them. A `QUERY` without `Content-Type` or with malformed form encoding receives `400`; a form body over 1 MB or 1,000 fields receives `413`. `QUERY` responses are not cached.
- Supported output formats for each service and generator in `Service.writeTo()`; JSON output for `GetLiveServices` and `GetMatchingService`.
- `HttpException.header(name, value)` for response headers such as `Retry-After`, and `HttpException.findIn(Throwable)`.
- `ContentType` class for parsing `Content-Type` values.
- Warnings for misconfigured service registrations in `GetServices`.
- Media types for modern web formats (WebP, AVIF, JPEG XL, WOFF2, WebAssembly, WebM, and others).

### Changed

- `ErrorHandlerServlet` renders errors in the media type of the Berlioz servlet that handled the request, falling back to the URL extension. JSON errors are always `application/problem+json`.
- Default `.auto` error forwarding is derived from the extension mappings of the deployed Berlioz servlets.
- Errors for unknown non-asset extensions use the HTML failsafe page instead of raw XML.
- `GetMatchingService` uses a single root element with a `matched` flag.
- A direct service whose generator supports no output format is rejected.

### Fixed

- The service `cache-control` diagnostic reported the length of the value instead of the value.
- XML responses for non-`GET`/`HEAD` requests to cacheable services were missing cache headers.
- Exception cause-chain traversal during error rendering is limited to 100 levels.

## [0.14.0] — 2026-07-21

Secure defaults.

### Added

- Authorization for control parameters through `berlioz.control.key`, `berlioz.control.network`, or a delegated request attribute.
- Configurable gzip compression thresholds.
- Sensitivity-aware XSLT diagnostics.
- JSON output for the built-in system and diagnostic generators where supported.
- A warning at load time for deprecated option values.

### Changed

- RFC 9457 Problem Details is the default error format, and `berlioz.errors.detail` defaults to `minimal`.
- Control parameters are closed by default.
- GET-via-POST fallback is disabled and XML 1.0 headers are the default.
- Legacy error XML uses a unified `<error http-class="…">` element.
- XSLT failures go through the standard HTTP 500 error pipeline.

### Deprecated

- `berlioz.errors.problem=false` (legacy error XML), `berlioz.http.get-via-post=true` and `berlioz.xml.header.version=0.9`.

### Fixed

- `Content-Length` for UTF-8 responses.
- Several thread-safety issues.

## [0.13.5] — 2026-07-03

Problem Details and the configurable error handling pipeline. Final 0.13 release.

### Added

- `HttpException` base class for short-circuiting a request with an HTTP error (400–599) from a generator.
- `Problems` factory, `ProblemExtension` and `ExceptionDetail`; custom problem status codes through `ProblemDetails.of(int)` and `Response.problem(…)`.
- Direct services return problems as `application/problem+json` or `application/problem+xml`; envelope services embed them inline, with the final status governed by the service's response-code rule.
- `berlioz.errors.problem` to emit RFC 9457 `<problem>` XML from `ErrorHandlerServlet`.
- `berlioz.errors.detail` (`minimal`, `standard`, `full`) controlling diagnostic detail in error responses.
- `berlioz.errors.stylesheet` for a custom error XSLT, with fallback to the built-in failsafe.
- A diagnostic page when no XSLT 2.0 processor is available.
- `Server-Timing` metrics for direct JSON services.
- `ContentStatus.UNAUTHORIZED`.
- A minimal sample application (`samples/minimal-gretty`).

### Changed

- Problem APIs live in `org.pageseeder.berlioz.error`.
- The failsafe XSLT renders `<problem>` responses.

### Security

- Sensitive HTTP headers and parameters are redacted in full-detail error output.

## [0.13.4] — 2026-06-25

### Added

- `${variable}` tokens in configuration properties, with defaults and environment variables.

### Fixed

- URI template path variables separated by dots match again.

## [0.13.3] — 2026-06-13

### Added

- `UpstreamException` (502 Bad Gateway) with an optional `upstream-service` extension.
- Writing `Iterable` values with `OutputWriter`, `XmlWriter` and `JsonWriter`.
- `XmlWriterAdapter` bridging the `XmlWriter` and legacy `XMLWriter` APIs.

## [0.13.2] — 2026-06-09

Output-aware generators and the response model.

### Added

- `BerliozGenerator` hierarchy: `XmlGenerator`, `JsonGenerator`, `Generator` and `RawGenerator`, alongside the legacy `ContentGenerator`.
- `Response` for generator status, redirects, headers and problems, and `ProblemDetails` as an RFC 9457 value object.
- Direct JSON responses, with ETag and conditional request handling for cacheable generators, and JSON profiling output.
- `patch` method, `<namespace>` and `<handler>` in the services schema.
- Supported-output negotiation across a service's generators, with warnings for disjoint output formats.
- `ContentStatus.PERMANENT_REDIRECT` (308).
- `RedirectPolicy` and `berlioz.redirect.allowed-hosts`.

### Security

- Hardened redirects, relocations, stylesheet resolution, environment path resolution, web bundle CSS references and response header validation.

## [0.13.1] — 2026-06-04

### Added

- Typed request parameters: `Request#parameter(…)` and reusable `ParameterSpec<T>` definitions, with required values, defaults, enums, ranges, clamps, regular expressions and custom parsers.
- `XsltTemplateCache` and `XsltCacheMode`.

### Changed

- XML parsing moves to `Xml`.
- XSLT cache ETags are deterministic across restarts.
- The failsafe XSLT template is compiled once.

### Deprecated

- `XMLUtils`: use `Xml`.

### Security

- `GetGlobalConfig` redacts sensitive property values.
- `GetParameters` limits the number, name length and value length of parameters.

## Earlier Releases

For 0.13.0 and earlier, see the [release tags](https://github.com/pageseeder/berlioz/tags).

[Unreleased]: https://github.com/pageseeder/berlioz/compare/v0.14.10...HEAD
[0.14.10]: https://github.com/pageseeder/berlioz/compare/v0.14.9...v0.14.10
[0.14.9]: https://github.com/pageseeder/berlioz/compare/v0.14.8...v0.14.9
[0.14.8]: https://github.com/pageseeder/berlioz/compare/v0.14.7...v0.14.8
[0.14.7]: https://github.com/pageseeder/berlioz/compare/v0.14.6...v0.14.7
[0.14.6]: https://github.com/pageseeder/berlioz/compare/v0.14.5...v0.14.6
[0.14.5]: https://github.com/pageseeder/berlioz/compare/v0.14.4...v0.14.5
[0.14.4]: https://github.com/pageseeder/berlioz/compare/v0.14.3...v0.14.4
[0.14.3]: https://github.com/pageseeder/berlioz/compare/v0.14.2...v0.14.3
[0.14.2]: https://github.com/pageseeder/berlioz/compare/v0.14.1...v0.14.2
[0.14.1]: https://github.com/pageseeder/berlioz/compare/v0.14.0...v0.14.1
[0.14.0]: https://github.com/pageseeder/berlioz/compare/v0.13.5...v0.14.0
[0.13.5]: https://github.com/pageseeder/berlioz/compare/v0.13.4...v0.13.5
[0.13.4]: https://github.com/pageseeder/berlioz/compare/v0.13.3...v0.13.4
[0.13.3]: https://github.com/pageseeder/berlioz/compare/v0.13.2...v0.13.3
[0.13.2]: https://github.com/pageseeder/berlioz/compare/v0.13.1...v0.13.2
[0.13.1]: https://github.com/pageseeder/berlioz/compare/v0.13.0...v0.13.1
