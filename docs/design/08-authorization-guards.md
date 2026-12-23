# 8. Service and generator authorization guards

**Status:** Proposed · **Target:** Early 0.15.x for a beta API, 1.0 for stabilization

## What applications need

[Berlioz Admin](18-admin-overlay-upstreaming.md) wraps each generator to check an admin verdict. A new service should inherit the check automatically, even when it uses a built-in generator or a direct handler. A missing verdict must deny access.

A document application may allow a user to read a document but restrict access to its revision history. A service guard can check the matched document ID. A generator guard can require an additional permission when that service includes history. The same rules must apply to HTML, XML and JSON.

Authentication stays with the application, servlet container or filter. Berlioz supplies a place to enforce the application's decision. It does not manage identities, login flows, roles or credentials.

## Proposed contract

Start with one application-provided policy for the web application. Resolve named checks when loading services. Evaluate them for each dispatch. Keep the Java API small and mark it `@Beta` throughout the trial.

- **Group** — Apply a common requirement to every service in a group, including services added later. Let the host require a check for a group across all sources, including override files.
- **Service** — Apply a check to every URL of the selected service and every representation.
- **Generator or handler** — Add a check to that declaration. The same generator class may appear twice with different requirements.

All applicable checks must allow execution. A more specific declaration can add a requirement but cannot cancel an inherited one. Existing services without requirements retain their current behavior. Keep `requires-control` and `ControlAuthorization` independent. Neither a successful guard nor control access grants the other permission.

The following example illustrates proposed syntax. It is not valid in the current services DTD.

```xml
<services group="documents" guard="signed-in">
  <service id="document-history" method="get" guard="read-document">
    <url pattern="/documents/{id}/history"/>
    <generator name="document" class="example.Document"/>
    <generator name="history" class="example.History" guard="read-history"/>
  </service>
</services>
```

Give checks a read-only view of the authenticated principal or trusted request attributes, the incoming and matched HTTP methods, service identity, matched URI variables and, where relevant, generator identity. Do not create a session or parse a body to construct the guard context.

In the example, `read-document` and both generators must use the same document ID. Expose the same immutable route bindings to each. A query parameter, form field or configured generator parameter named `id` must not change those bindings. Test this explicitly because generator parameters can replace values in the ordinary parameter map. Applications remain responsible for using the authorized identifier when loading the document.

## Execution and failures

1. Keep servlet control checks in their existing positions. After routing, check the group and service, then each generator or handler in declaration order. Stop at the first denial. Re-evaluate on each dispatch, including forwards and error pages.
2. Finish all checks before exposing service metadata, computing an ETag, returning a conditional response or invoking any generator. If the history check fails, neither generator runs. A denial ends the request regardless of `berlioz.errors.inline` or service response-code rules. An application that needs optional page fragments can split them into separate services.
3. Support allow, authentication required and forbidden. Require a valid application-supplied `WWW-Authenticate` challenge for [401](https://www.rfc-editor.org/rfc/rfc9110.html#section-15.5.2). Return [403](https://www.rfc-editor.org/rfc/rfc9110.html#section-15.5.4) for insufficient permission. A thrown exception, invalid result or missing required challenge fails closed with a generic server error. Keep policy internals out of public responses.
4. Use the existing Problem Details and HTML error handling. Preserve the challenge across response resets, omit the body for `HEAD` and prevent recursive dispatch if an error page itself denies access. For the first version, use [`Cache-Control: no-store`](https://www.rfc-editor.org/rfc/rfc9111.html#section-5.2.2.5) on guarded responses, including denials, and skip ETag generation and reuse. Leave unguarded caching unchanged.

## Implementation sequence

1. **Service checks.** Prototype group and service checks against the final merged registrations. Bind them to the same registry snapshot used for dispatch. Reject unknown requirements, a missing policy for a required check and overrides that silently remove protection. Fail initial loading or [retain the last valid registry on reload](../decisions/0011-keep-last-valid-state-on-failed-reload.md). Verify that a new admin service is covered without a wrapper.
2. **Generator checks.** Extend the same decision path to generators and direct handlers. Validate the declarations in the service descriptor. Keep checks ahead of both the XML and JSON pipelines. Test that denial by the last generator leaves all generator and ETag invocation counts at zero.
3. **Deployment trials.** Provide mock support and Jetty tests for each mapping type, multiple URLs, direct output, XSLT, `HEAD`, `QUERY`, method fallback, conditional requests, error dispatch and failed reloads. Test anonymous, authorized and forbidden requests across representations. Confirm that one user's result cannot affect another request. Exercise both example applications before stabilizing the API.

## Decisions before the beta

- How should a host register its policy and declare mandatory group checks so that a filesystem replacement cannot drop them? Decide how to handle a replacement that moves a route to a different group.
- Which descriptor version should introduce guard attributes? Verify that an older runtime rejects a guarded descriptor rather than ignoring a requirement.
- What should `OPTIONS` and `405 Allow` disclose about guarded methods? Define this consistently, including preflight requests, before shipping.
- Can both pilot applications supply their decisions through the same minimal context? Keep annotations, general interceptors and identity-provider integrations outside the initial scope.
