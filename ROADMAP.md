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

The next release, 0.14.9, is a maintenance release that fixes error pages and repeated parameters, and tidies up logging. The remaining 0.14.x work is configuration validation. After that, we will assess readiness for 1.0, which completes the core runtime (raw output, content negotiation, authorization guards) and removes the APIs deprecated during 0.14.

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
| **0.14.9** | **Error page, parameter and logging fixes** | **Next** |
| 0.14.x | Configuration requirements and validation | Planned |
| 1.0 | Core runtime completion; removal of 0.14 deprecations | Planned |
| 1.1+ | Optional integrations, additional formats, Jakarta | Exploratory |

### 0.14.8: Console Improvements

Color the startup and shutdown banner, and the Logback fallback console pattern, when the `berlioz.color` system property is `always`, as set by the berlioz-dev Gradle plugin for local development ([theme 20](docs/design/20-console-colors.md)).

Make the startup and shutdown report consistent and easier to scan: one status line per section, warnings distinguished from errors, a final line with the outcome and problem count, and `quiet`, `normal` and `verbose` levels selected with `berlioz.console`. The Config section reports settings that differ from their defaults and warns about relaxed security settings. Overlays are listed by name; legacy overlays, unpacked from `WEB-INF/overlays/`, are deprecated and reported as warnings ([theme 21](docs/design/21-startup-console.md)).

### 0.14.9: Error Page, Parameter And Logging Fixes

Keep the status of the original error when the body of the failed request cannot be read. On Jetty 12, the error page of a `POST` sent with `Expect: 100-continue` can answer `500`, and that of a form over the container's size limit `400`. While an error is rendered, Berlioz will expose only the query string parameters and no longer read the request body.

Return every value of a repeated parameter from `Request.parameterValues`, as documented, instead of only the first. `getParameter` still returns the first value, and URI variables and parameters configured on a generator still take precedence.

Report the built-in JSON writer at `INFO`, like the other JSON providers, instead of warning that no JSON library was found: it is a supported choice, not a problem to fix.

Log file paths relative to `[webinf]` or `[appdata]`, as the startup report does, and to `[webroot]` for files elsewhere in the web application, such as bundled scripts and styles. Files outside these folders, exception stack traces and the `Root` line of the startup report keep full paths.

### 0.14.x: Configuration Requirements And Validation

Let applications declare the global properties they need in `WEB-INF/config/config-requirements.xml`, validate them on every load, and inspect the result through a diagnostic generator. Violations are reported by default; applications can choose to reject a configuration with errors, in which case a reload keeps the last valid configuration. See [theme 5](docs/design/05-configuration-validation.md).

Add optional Log4j 2 mode-based XML configuration using the same location precedence as Logback, after the logging diagnostics and configuration ownership changes in 0.14.6 ([theme 19](docs/design/19-logging-configuration.md)).

### 1.0

Complete the core runtime without turning Berlioz into a broad application framework:

- Raw output dispatch for `RawGenerator` ([theme 6](docs/design/06-raw-output.md)).
- `Accept`-header content negotiation and `406 Not Acceptable` ([theme 7](docs/design/07-content-negotiation.md)).
- Authorization guards for services and generators, with `401`/`403` Problem Details ([theme 8](docs/design/08-authorization-guards.md)).
- A decision on interceptor hooks in core ([theme 9](docs/design/09-interceptors-observability.md)).
- A stable `ListRuntimeServices` schema, including per-mapping `cache-control` and its origin ([theme 16](docs/design/16-admin-diagnostics.md)).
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
| 5 | [Configuration requirements and validation](docs/design/05-configuration-validation.md) | 0.14.x | Designed |
| 6 | [Raw output](docs/design/06-raw-output.md) | 1.0 | Proposed |
| 7 | [Content negotiation](docs/design/07-content-negotiation.md) | 1.0 | Proposed |
| 8 | [Authorization guards](docs/design/08-authorization-guards.md) | 1.0 | Exploring |
| 9 | [Interceptors and observability](docs/design/09-interceptors-observability.md) | 1.0 | Exploring |
| 10 | [Optional integration modules](docs/design/10-integration-modules.md) | 1.1+ | Exploring |
| 11 | [Binary serialization module](docs/design/11-binary-serialization.md) | 1.1+ | Exploring |
| 12 | [Jakarta Servlet support](docs/design/12-jakarta.md) | Undecided | Deferred |
| 13 | [HTTP `QUERY` method](docs/design/13-http-query.md) | 0.14.1 | ✓ Done; body-aware caching open |
| 14 | [Format-neutral output snapshots](docs/design/14-output-snapshots.md) | Undecided | Proposed |
| 15 | [Minimal default XML exposure](docs/design/15-minimal-xml-exposure.md) | 0.14.5 | ✓ Done |
| 16 | [Admin diagnostics](docs/design/16-admin-diagnostics.md) | 0.14.5 / 1.0 | ✓ 0.14.5 part done |
| 17 | [Scoped `berlioz-reload`](docs/design/17-scoped-reload.md) | 0.14.5 / 1.0 | ✓ 0.14.5 part done |
| 18 | [Admin overlay upstreaming](docs/design/18-admin-overlay-upstreaming.md) | 0.14.5 / 0.14.6 / 1.0 | ✓ 0.14.5 and 0.14.6 parts done |
| 19 | [Logging configuration and diagnostics](docs/design/19-logging-configuration.md) | 0.14.6 / 0.14.x / 1.0 | ✓ 0.14.6 part done |
| 20 | [Console colors](docs/design/20-console-colors.md) | 0.14.8 | ✓ Done |
| 21 | [Startup console](docs/design/21-startup-console.md) | 0.14.8 | ✓ Done |

Status values: **Exploring** (problem understood, approach open), **Proposed** (approach sketched), **Designed** (ready to implement), **Done**.

## Open Questions

Questions that affect the direction of the project. Questions specific to a theme are in its design document. Feedback is welcome in [GitHub issues](https://github.com/pageseeder/berlioz/issues).

- Should Jakarta support be a breaking major release, a parallel artifact, or a later 1.x line?
- Should the `javax.servlet` line become maintenance-only once Jakarta ships, or stay active until applications have migrated?
- Which integrations are valuable enough to maintain as official modules?
- Should interceptor hooks be added to core, or wait for optional observability modules?
