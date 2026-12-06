# 0018. Trust forwarded headers only by opt-in, without a deprecated opt-out

- **Date:** 2026-12-06 (0.14.7)
- **Status:** Accepted

## Context

[ADR 0004](0004-secure-defaults-with-deprecated-opt-outs.md) makes the secure behavior the default within 0.14 and keeps the former behavior behind a deprecated opt-out until 1.0, so that applications can migrate at their own pace.

`X-Forwarded-Proto` and `X-Forwarded-Host` come from the client unless a proxy overwrites them. Up to 0.14.6, `HttpLocation.toBaseURL` always took the scheme of the base URL from `X-Forwarded-Proto`, and its port from `X-Forwarded-Host` when `X-Forwarded-Proto` was present, but its host from the container. Any client could choose the scheme and port of the URLs that an application built from it, such as `http://` links or redirects from an HTTPS page, and a cache could serve them to other users. `RedirectFilter` used it for every redirect rule.

0.14.3 already stopped redirect validation from trusting these headers by default, with `berlioz.redirect.trust-forwarded-headers` to trust them behind a proxy that overwrites them. [ADR 0017](0017-redirect-only-to-web-urls.md) rejected unsafe redirect targets without an opt-out.

## Decision

- **Berlioz trusts `X-Forwarded-Proto` and `X-Forwarded-Host` only when `berlioz.redirect.trust-forwarded-headers` is enabled**, wherever it reads them: redirect validation, `HttpRequests.baseURL` and the deprecated `HttpLocation.toBaseURL`. They are read in one place, `HttpRequests`.
- **No deprecated opt-out restores the former behavior.** This is an exception to ADR 0004 for behavior that lets an untrusted client control what Berlioz produces for the application, such as the scheme of a URL. A deprecated opt-out would keep the vulnerability available, and Berlioz would have to maintain it until 1.0.
- **The supported path is an explicit opt-in that is safe when its conditions hold:** forwarded-header support in the servlet container (Jetty's `ForwardedRequestCustomizer`, Tomcat's `RemoteIpValve`), or `berlioz.redirect.trust-forwarded-headers=true` when every request passes through a proxy that overwrites the headers. It is not identical to the former behavior: it also takes the host from `X-Forwarded-Host`, which is the public host behind such a proxy.
- **A change made under this exception warns when the old behavior would have applied**, once, without logging the untrusted value, so that an affected application does not fail silently. `HttpLocation.toBaseURL` logs a warning the first time it ignores `X-Forwarded-Proto`.

## Consequences

- Behind a proxy that terminates TLS, an application that calls `HttpLocation.toBaseURL` without forwarded headers configured gets `http://` URLs until it configures them. The warning names the option.
- The exception is narrow: a behavior change within 0.14 that is not about an untrusted client controlling the output still keeps a deprecated opt-out, as ADR 0004 requires.
- Each such change is listed in the [upgrade guide](../upgrading.md) with the symptom an application would see.
