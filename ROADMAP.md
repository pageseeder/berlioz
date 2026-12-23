# Berlioz Roadmap

Berlioz is a lightweight Java web framework built around URI templates, generator-based content, XML, JSON, and XSLT rendering.

This page describes where Berlioz is heading and the status of each release. What changed in past releases is in the [changelog](CHANGELOG.md), how to upgrade is in the [upgrade guide](docs/upgrading.md), and the details of each theme are in its [design document](docs/design/). Design decisions are recorded in [`docs/decisions/`](docs/decisions/).

## Guiding Principles

- Keep Berlioz simple, explicit, and easy to reason about.
- Keep the core annotation-free. Annotation-based programming can be useful, but it should live in optional modules.
- Preserve URI templates as the primary request-matching model.
- Preserve XML and XSLT as first-class mechanisms for generating XML and HTML responses.
- Keep JSON support direct and practical without weakening the XML/XSLT pipeline.
- Prefer small extension points over large framework dependencies.
- Keep optional integrations optional.
- Maintain source compatibility for existing `ContentGenerator` applications where feasible.
- Treat security hardening as part of the core framework contract, not as an optional add-on.

## Where We Are

The 0.13 line introduced output-aware generators, direct JSON responses, and RFC 9457 Problem Details. The 0.14 line moved Berlioz to secure defaults and made it easier to package and operate: reusable overlays as ordinary JARs, runtime diagnostics, and finer administration controls.

0.14.10 closes the 0.14 line with API cleanup and fixes on Java 11. Development then moves directly to 0.15. The aim is to give applications a chance to migrate and try the new authorization hooks before the public API settles in 1.0.

## Release Plan

| Release | Focus | Status |
|---|---|---|
| 0.13.5 | Problem Details and error handling pipeline (final 0.13) | Released 2026-07-03 |
| 0.14.0 | Secure defaults | Released 2026-07-21 |
| 0.14.1 | Runtime introspection and HTTP `QUERY` | Released 2026-07-25 |
| 0.14.2 | Session creation hotfix | Released 2026-09-04 |
| 0.14.3 | Classpath overlay discovery | Released 2026-10-16 |
| 0.14.4 | Stub-free group stylesheet overlays | Released 2026-10-20 |
| 0.14.5 | Security improvements, scoped reload, admin diagnostics | Released 2026-10-29 |
| 0.14.6 | Fixes and diagnostics for admin tools | Released 2026-11-13 |
| 0.14.7 | Redirect hardening and safe logging | Released 2026-12-06 |
| 0.14.8 | Console improvements | Released 2026-12-14 |
| 0.14.9 | Error pages, repeated parameters, HTTP headers and logging | Released 2026-12-21 |
| **0.14.10** | **API cleanup and fixes (final 0.14)** | **Next** |
| 0.15.0 | Runtime requirements and servlet mapping changes | Planned |
| Early 0.15.x | Service and generator authorization guards | Proposed |
| Later 0.15.x | Configuration validation and optional Log4j 2 loading | Planned |
| 1.0 | Core runtime completion; removal of 0.14 deprecations | Planned |
| 1.1+ | Optional integrations, additional formats, Jakarta | Exploratory |

### 0.14.9: Request handling and logging

Error pages now read parameters only from the query string, so an unreadable request body cannot mask the original error. Generators can read every value of a repeated parameter. When several generators set the same response header with different capitalization, the last name and value win.

Log messages use application-relative paths where possible. The built-in JSON writer is reported at `INFO` and XML file parsing at `DEBUG`. See the [upgrade guide](docs/upgrading.md#upgrading-to-0149) for changes to filters, generators and log monitoring.

### 0.14.10: API Cleanup

Clarify which APIs applications can rely on, and give them time to migrate before 1.0:

- Define what `@Beta` means, show it in the Javadoc, and let administration tools detect it at runtime. See [API stability](docs/upgrading.md#api-stability).
- Remove `@Beta` from APIs that have settled.
- Deprecate redundant convenience methods that have a direct replacement.
- Rename the error options and warn when `berlioz.errors.inline` is unspecified. Its default stays `true` throughout 0.14.

### 0.15.0 — Migration to the new runtime and routing rules

- Target Java 17 while keeping `javax.servlet` 4.0. Verify existing generators compiled for Java 11 on the new runtime. [Jakarta Servlet](docs/design/12-jakarta.md) remains a separate decision.
- Use the container's mapping for routing. Cover bare prefixes, compound extensions where supported, exact paths, default and context-root mappings, and error forwarding in one migration guide.
- Review older deprecations individually. Keep the [removals promised for 1.0](docs/upgrading.md#planned-removals-in-10) on that schedule.
- Change the default of `berlioz.errors.inline` to `false`. Applications can set it to `true` to keep generator errors within the page. See the [upgrade guide](docs/upgrading.md#default-changes-in-0150).

### Early 0.15.x — Authorization guards

Design [service and generator guards](docs/design/08-authorization-guards.md) alongside the routing work. Give them priority in the first feature release after 0.15.0. Validate the proposal with [Berlioz Admin](docs/design/18-admin-overlay-upstreaming.md) and an application that authorizes access to individual resources. Both should be able to reuse the same checks across output formats.

### Later 0.15.x — Configuration and logging

- Let applications declare required global properties, validate them on every load and inspect violations through a diagnostic generator ([theme 5](docs/design/05-configuration-validation.md)).
- Add optional Log4j 2 mode-based XML configuration using the same location precedence as Logback ([theme 19](docs/design/19-logging-configuration.md)).

### 1.0

Complete the core runtime without turning Berlioz into a broad application framework:

- Raw output dispatch for `RawGenerator` ([theme 6](docs/design/06-raw-output.md)).
- `Accept`-header content negotiation and `406 Not Acceptable` ([theme 7](docs/design/07-content-negotiation.md)).
- Stabilize the [authorization API](docs/design/08-authorization-guards.md) using feedback from 0.15 deployments. Apply the same checks to new output formats.
- A decision on interceptor hooks in core ([theme 9](docs/design/09-interceptors-observability.md)).
- A stable `ListRuntimeServices` schema, including per-mapping `cache-control` and its origin ([theme 16](docs/design/16-admin-diagnostics.md)).
- Remove `berlioz.errors.generator-catch`. Warn if a configuration still uses that name, including when an application skips 0.14.10.
- Removal of APIs deprecated in 0.14: the legacy error XML format, `resource:` XSLT prefix, `GetLiveServices`, `GetCPUTime`, and the `reload-services`, `clear-xsl-cache` and `reset-etags` parameters. The [upgrade guide](docs/upgrading.md) lists replacements.

### 1.1 And Later

Optional integration modules (Spring, CDI, metrics, tracing), a binary serialization module, and Jakarta Servlet support. These stay outside the core and are driven by demand.

Revisit an adapter for the JSON API of the JDK ([JEP 540](https://openjdk.org/jeps/540), incubating in JDK 28) once that API is final. It builds documents in memory and has no streaming writer, so it offers no clear benefit over the built-in writer for producing JSON; it would be more useful if Berlioz needs to parse JSON.

## Themes

Themes are long-running areas of work. Each has a design document with its motivation, planned shape, decisions and open questions. Numbers are stable identifiers, not priorities.

| # | Theme | Target | Status |
|---|---|---|---|
| 2 | [Error handling pipeline](docs/design/02-error-handling.md) | 0.14.0 | ✓ Done |
| 3 | [Service metadata and diagnostics](docs/design/03-service-diagnostics.md) | 0.14.1 | ✓ Done |
| 4 | [Classpath overlay discovery](docs/design/04-classpath-overlays.md) | 0.14.3 | ✓ Done |
| 5 | [Configuration requirements and validation](docs/design/05-configuration-validation.md) | 0.15.x | Designed |
| 6 | [Raw output](docs/design/06-raw-output.md) | 1.0 | Proposed |
| 7 | [Content negotiation](docs/design/07-content-negotiation.md) | 1.0 | Proposed |
| 8 | [Authorization guards](docs/design/08-authorization-guards.md) | Early 0.15.x / 1.0 | Proposed |
| 9 | [Interceptors and observability](docs/design/09-interceptors-observability.md) | 1.0 | Exploring |
| 10 | [Optional integration modules](docs/design/10-integration-modules.md) | 1.1+ | Exploring |
| 11 | [Binary serialization module](docs/design/11-binary-serialization.md) | 1.1+ | Exploring |
| 12 | [Jakarta Servlet support](docs/design/12-jakarta.md) | Undecided | Deferred |
| 13 | [HTTP `QUERY` method](docs/design/13-http-query.md) | 0.14.1 | ✓ Done; body-aware caching open |
| 14 | [Format-neutral output snapshots](docs/design/14-output-snapshots.md) | Undecided | Proposed |
| 15 | [Minimal default XML exposure](docs/design/15-minimal-xml-exposure.md) | 0.14.5 | ✓ Done |
| 16 | [Admin diagnostics](docs/design/16-admin-diagnostics.md) | 0.14.5 / 1.0 | ✓ 0.14.5 part done |
| 17 | [Scoped `berlioz-reload`](docs/design/17-scoped-reload.md) | 0.14.5 / 1.0 | ✓ 0.14.5 part done |
| 18 | [Admin overlay upstreaming](docs/design/18-admin-overlay-upstreaming.md) | 0.14.5 / 0.14.6 / 0.15.x | ✓ 0.14.5 and 0.14.6 parts done |
| 19 | [Logging configuration and diagnostics](docs/design/19-logging-configuration.md) | 0.14.6 / 0.15.x / 1.0 | ✓ 0.14.6 part done |
| 20 | [Console colors](docs/design/20-console-colors.md) | 0.14.8 | ✓ Done |
| 21 | [Startup console](docs/design/21-startup-console.md) | 0.14.8 | ✓ Done |

Status values: **Exploring** (problem understood, approach open), **Proposed** (approach sketched), **Designed** (ready to implement), **Done**.

## Open Questions

Questions that affect the direction of the project. Questions specific to a theme are in its design document. Feedback is welcome in [GitHub issues](https://github.com/pageseeder/berlioz/issues).

- Should Jakarta support be a breaking major release, a parallel artifact, or a later 1.x line?
- Should the `javax.servlet` line become maintenance-only once Jakarta ships, or stay active until applications have migrated?
- Which integrations are valuable enough to maintain as official modules?
- Should interceptor hooks be added to core, or wait for optional observability modules?
