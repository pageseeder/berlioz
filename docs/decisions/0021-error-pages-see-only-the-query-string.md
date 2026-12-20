# 0021. Error pages see only the query string

- **Date:** 2026-12-20 (0.14.9)
- **Status:** Accepted

## Context

Reading any parameter of a request can make the container read its form body. When the request failed, the body may not be readable: the client may still wait for `100 Continue`, or the form may be over the size limit of the container. On Jetty 12, the failure then replaced the status of the original error.

Few things use parameters while an error is rendered: the services and stylesheets of an error page served by Berlioz (`http-parameters`, `xsl-` parameters), and the deprecated legacy error format at full detail. Problem Details and the built-in error stylesheet do not.

A first version parsed the query string only when the container dispatched the error. When Berlioz handled the error within the request that failed, it read the parameters through the request, to keep the changes made by application filters, and used the query string to leave out the form fields. It was removed before release, for two reasons:

- **It could expose form fields.** The Servlet API merges the values of the query string and of the form, and does not tell them apart. Counting the values in the query string is not enough: if a filter removes one of them, a form value takes its place. No other rule both keeps the changes of a filter and reliably leaves out the form.
- **It still read the body**, usually for values that nothing used.

## Decision

- **While an error is rendered, the parameters are always parsed from the query string** returned by `getQueryString()`. If `javax.servlet.forward.query_string` contains a different query string, its parameters follow those of the current query string. The parameter methods of the request that failed are never called.
- **The rule is the same** whether Berlioz or the container handles the error, whatever the dispatcher type.
- **Changes that a filter makes only to the parameter methods are ignored.** A filter that removes or sanitizes parameters must apply the same changes to the value returned by `getQueryString()` and to the `javax.servlet.forward.query_string` attribute when present.
- **No deprecated opt-out restores the former behavior.** This is an exception to [ADR 0004](0004-secure-defaults-with-deprecated-opt-outs.md), separate from that of [ADR 0018](0018-trust-forwarded-headers-only-by-opt-in.md): the former behavior is the defect itself. An opt-out would read the body of the request that failed again, so it could replace the status of the original error and expose form fields.

## Consequences

- Form fields are never exposed by the parameters of an error page, and rendering an error does not read the body through them.
- A query parameter that a filter removed or sanitized only in the parameter methods appears on error pages as submitted, including `xsl-` parameters passed to stylesheets. This is a known and accepted limit, not a defect: the values come from the URL of the client, the XML header already contains the raw `query-string`, and stylesheets must escape request input anyway. The legacy error format still redacts the values of parameters with a sensitive name.
- An error page that needs a submitted form value must receive it through a request attribute, set before the error.
- Applications that relied on the former behavior must adapt when they upgrade to 0.14.9, as they cannot switch it back on. The [upgrade guide](../upgrading.md#upgrading-to-0149) describes what to change.
- Merging the parameters of the request again would bring back the two problems above.
