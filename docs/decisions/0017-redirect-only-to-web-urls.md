# 0017. Redirect only to web URLs, without downgrade

- **Date:** 2026-12-06 (0.14.7)
- **Status:** Accepted

## Context

`HttpRequests.isSafeRedirectURL` decides whether `BerliozServlet` and `RedirectFilter` may send a redirect. Up to 0.14.6, it checked the host of an absolute URL but not its scheme, and treated an omitted port as matching any port. From an HTTPS request on `example.org:8443`, it accepted `javascript://example.org/…`, `ftp://example.org/…`, `http://example.org/…` and `https://example.org/…` (port 443). Yet `mailto:` and `tel:` were rejected, because they have no host.

Other schemes are not invalid in a `Location` header: RFC 9110 allows any URI reference. A native application can register a custom-scheme redirect URI, such as `com.example.app:/oauth2redirect`, or a loopback one, such as `http://127.0.0.1:{port}/` (RFC 8252), which an HTTPS authorization server reaches by downgrading to HTTP. RFC 8252 requires such URIs to be matched exactly.

## Decision

- **Only `http` and `https` targets are safe.** Relative URLs are unchanged. Any other scheme is rejected, whatever its host.
- **An omitted port is the default port of the scheme.** A same-host target must be on the request's port, except for an HTTP-to-HTTPS upgrade, which is permitted on any port, as before.
- **HTTPS-to-HTTP downgrades are rejected,** for the request's own host and for the hosts in `berlioz.redirect.allowed-hosts`, which names hosts, not schemes. Only a `RedirectPolicy` can permit one to an external host, such as a loopback redirect URI, because it is code written for that purpose and can match the target exactly.
- **No support for custom schemes yet.** `RedirectPolicy` still only receives `http` and `https` targets with a host, so existing policies need no change. If an application needs a custom-scheme redirect, the plan is an allowlist of exact URIs, which matches RFC 8252, rather than a scheme or a pattern.
- **`isSafeRedirectURL` does not log.** Its callers already log, with the URL redacted, what it rejects.

## Consequences

- A redirect to an absolute same-host URL without a port fails when the server runs on a non-default port. Such a URL pointed to a different origin; it should include the port or be relative.
- No deprecated opt-out is kept (see [ADR 0004](0004-secure-defaults-with-deprecated-opt-outs.md)): the targets now rejected were unsafe or pointed elsewhere than intended.
- An application behind a proxy that terminates TLS, without forwarded headers configured, sees HTTP requests, so the downgrade rule does not apply to it.
