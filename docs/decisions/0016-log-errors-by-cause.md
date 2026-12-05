# 0016. Log errors by cause, not by status class

- **Date:** 2026-12-06 (0.14.7)
- **Status:** Accepted

## Context

Up to 0.14.6, `BerliozServlet` chose the log level of an error from its status class: `ERROR` for 500 and above, `WARN` for the rest. A client error thrown by a generator as an `HttpException` was logged twice as a warning, the second time with its stack trace.

On public sites, this made the log noisy and misleading:

- Scanners and WebDAV clients send methods Berlioz does not support, such as `PROPFIND`. Each request was logged at `ERROR`, which can trigger alerts, although the client caused it and nothing is broken on the server (found on 2026-11-25 on the PageSeeder Developer website).
- Every `404` for a path that no service matches, such as a bot trying URLs, was a warning.
- An application that answers "not found" or "invalid parameter" by throwing an `HttpException` got two warnings and a stack trace for its normal behavior.
- None of these lines said what was requested, so they could not be traced without the container's access log.

Changing the status codes instead was not an option. RFC 9110 (section 9.1) says a server SHOULD answer `501 Not Implemented` to a method it does not recognize, and `405 Method Not Allowed` to a method it supports but not for the resource. A `5xx` status means the server cannot perform the request, not that it is broken (section 15.6). The servlet API's `HttpServlet` makes the same choice.

The container's access log already records the status of every request, so the application log does not need to repeat it: it adds what the access log cannot tell, such as why an error happened.

## Decision

- **The level reflects who caused the error and whether an operator can act on it.** `WARN` is for what an operator could act on and is rare in legitimate traffic.
  - `ERROR`: server errors (5xx), with their exception and stack trace.
  - `WARN`: client errors that point to a misconfiguration or to probing: `405`, the `501` of an unknown method, and a redirect blocked as unsafe, which reveals an application bug or an open-redirect attempt. Also any generator exception other than an `HttpException` with a 4xx status.
  - `INFO`: other client errors (4xx). They are part of normal traffic: a `404` without a matching service, a malformed request, or a 4xx that a generator throws to answer a request it cannot fulfill.
  - `DEBUG`: the exception and stack trace of a client error.
- **Status codes follow HTTP, not logging.** An unknown method is still answered `501`. A `501` returned by the application, such as one thrown by a generator, is a server error and stays at `ERROR`.
- **Client-caused errors name the method and path of the request.** Values that come from the client are written safely: control characters, including Unicode line separators, are escaped so that they cannot forge log lines; values are truncated; the query string is left out. A redirect URL, which may be built from request parameters, is redacted (`Redaction.redactUriPattern`) before it is escaped. These values only go to the log, never into the message of the response.
- **One logger.** Errors are logged by `org.pageseeder.berlioz.servlet.BerliozServlet`. A separate logger for client errors was considered, so that a site could lower them without touching server errors, and left out to keep logging simple: no site needs it yet.

## Consequences

- Upgrading changes the log output but no API, so no deprecation path is needed. Alerts on `WARN` or `ERROR` see fewer events; dashboards that counted 4xx warnings in the application log should use the access log.
- To see why a generator threw a 4xx, set `BerliozServlet` to `DEBUG`.
- `405` stays a warning even where catch-all patterns such as `/{section}` make it frequent, because a `POST` to almost any path is then a `405` rather than a `404`. A site where it is too noisy deals with it in its own logging configuration or at its proxy.
- When the container renders the error page through Berlioz, the same error may be logged twice, once when it is sent and once when its page is rendered, at the same level.
- New log messages that include a value from the request follow the same rules, with the helpers of `BerliozServlet` (`safeForLog`, `requestLineForLog`, `redirectForLog`).
