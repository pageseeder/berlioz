# Configuration

A Berlioz application relies on a few configuration files besides the web descriptor:

| File | Location | Usage |
|---|---|---|
| `web.xml` | `WEB-INF/` | Web descriptor; optional with `pso-berlioz-kickstart` |
| `services.xml` | `WEB-INF/config/` | Maps URLs to generators ([services](services.md)) |
| `services!<group>.xml` | `WEB-INF/config/` | Additional service files, loaded after `services.xml` |
| `config.xml` | `WEB-INF/config/` | Global settings |
| `config-<mode>.xml` | `WEB-INF/config/` | Global settings for one mode, overriding `config.xml` |
| `logback-<mode>.xml` | `WEB-INF/config/` | Logging configuration (optional, see [logging](logging.md)) |
| `redirect.xml` | `WEB-INF/config/` | Redirect rules for `RedirectFilter` (optional, see [redirects](#redirects)) |

Global settings can also be written as `.properties` files instead of XML.

## Setting up Berlioz

1. Add `pso-berlioz-kickstart` to the application. Its web fragment registers the Berlioz servlets and maps `*.html`, `*.xml`, `*.json` and `*.src`. Without it, declare the Berlioz servlets in `web.xml`.
2. Choose a mode for each environment.
3. Add the global configuration in `WEB-INF/config/`.
4. Add the services configuration in `WEB-INF/config/`.

The [getting started](../../README.md#getting-started) section walks through a complete example.

Berlioz reads its configuration from files in `WEB-INF`, so the web application must be unpacked. Most containers unpack a WAR by default; a container that serves it without unpacking it (Jetty `extractWAR=false`, Tomcat `unpackWARs="false"`) gives no folder, and Berlioz fails to start with a message saying so.

## Modes

The mode identifies the environment, such as `local`, `dev` or `production`. It is set with the `berlioz.mode` system property, for example `-Dberlioz.mode=local`, and is reported in the `header/berlioz/@mode` of the output.

Berlioz loads `config.xml` first, then `config-<mode>.xml`, whose values override those of `config.xml`. Logging configuration is also selected by mode.

A separate application data directory can be set with `-Dberlioz.appdata=<path>`. Mode-specific configuration files in its `config` folder are used before those in `WEB-INF/config/`, which keeps environment-specific settings out of the WAR.

### Startup console

When it starts and stops, Berlioz prints a report on standard output, before logging is configured. Each line starts with `[BERLIOZ_INIT]` or `[BERLIOZ_STOP]`. There is one status line per section, in startup order (*Mode*, *AppData*, *Overlays*, *Services*, *Logging*, *Config*, *Lifecycle*), and a last line with the outcome and the number of problems:

```
[BERLIOZ_INIT] Starting Berlioz 0.14.8, Java 17.0.13, jetty/12.0.16
[BERLIOZ_INIT]      Root        /work/app
[BERLIOZ_INIT] OK   Mode        dev (system property berlioz.mode)
[BERLIOZ_INIT] OK   AppData     [webinf] (default)
[BERLIOZ_INIT] OK   Overlays    berlioz-admin 0.6.2
[BERLIOZ_INIT] OK   Services    [webinf]/config/services.xml
[BERLIOZ_INIT] OK   Logging     [webinf]/config/logback-dev.xml
[BERLIOZ_INIT] OK   Config      [webinf]/config/config-dev.xml (14 properties)
[BERLIOZ_INIT]                  berlioz.xslt.cache = auto
[BERLIOZ_INIT] INFO Config      berlioz.errors.detail = full: error responses include exception details
[BERLIOZ_INIT] OK   Lifecycle   1 listener started
[BERLIOZ_INIT] Started successfully in 412 ms
```

`WARN` means that Berlioz continues but something should be looked at, such as a deprecated option. `INFO` reports a deliberate choice to be aware of, such as a setting that relaxes a security default for local development; it is reported in every mode but is not counted as a warning. `FAIL` means that the application will not work as configured, such as a missing service configuration. The *Config* section lists the built-in options that differ from their default.

The amount of output is set with `berlioz.console`:

| Value | Shows |
|---|---|
| `quiet` | One summary line, then every warning, error and `INFO` line |
| `normal` (default) | One status line per section with its key facts, warnings, errors and `INFO` lines |
| `verbose` | Also every file looked at, every built-in option with its origin, and stack traces |
| `legacy` | The 0.14.7 text, unchanged; warnings, errors and `INFO` lines reported once logging is configured, such as those of *Config*, are logged instead. Deprecated, removed in 1.0 |

If an unexpected exception stops the startup, the lines not yet printed are printed, followed by a last line naming the exception. The first source that defines the option is used:

1. Servlet init parameter `console`;
2. Context parameter `berlioz.console`;
3. System property `berlioz.console`;
4. Environment variable `BERLIOZ_CONSOLE`.

An unknown value prints a warning and `normal` is used. The option is not read from `config.xml`, which is loaded after the report starts.

### Listener output

Use the `ListenerOutput` [beta API](../upgrading.md#api-stability) from a lifecycle listener's `start()` or `stop()` method. Berlioz formats each message according to `berlioz.console`.

| Level | `ListenerOutput.info(String)` | `ListenerOutput.warn(String)` |
|---|---|---|
| `quiet` | Hidden | Shown with the listener name after the summary and included in its warning count |
| `normal`, `verbose` | Shown under *Lifecycle* | Shown with the listener name and counted in the summary |
| `legacy` | Printed with the phase prefix | Printed with the phase prefix and `(!)`, without the listener name or a warning count |

For example, this listener reports its progress during shutdown.

```java
public boolean stop() {
  ListenerOutput.info("Closing Flint indexes");
  return true;
}
```

```
[BERLIOZ_STOP] OK   Lifecycle   1 listener stopped
[BERLIOZ_STOP]                  Closing Flint indexes
```

In `legacy` mode the same call prints `[BERLIOZ_STOP] Closing Flint indexes`. The startup prefix is `[BERLIOZ_INIT]`.

Call these methods on the thread running the listener. Messages sent from another thread or outside a listener callback go to SLF4J at `INFO` or `WARN` in every console mode. Berlioz leaves direct writes to `System.out` unchanged.

### Console colors

Berlioz colors the startup and shutdown report when the `berlioz.color` system property is `always`: the status and section name are green (`OK`), bright yellow (`WARN`), red (`FAIL`) or sky blue (`INFO`), and on the last line, the number of errors is red and the number of warnings yellow. The `Starting Berlioz` and `Stopping Berlioz` title of the first line and the `Started` or `Stopped` text of the last line are bold pink; the last line is red when an exception stopped the startup. Modes, property names and their accepted values, bare file names, class and header names, and listener and overlay names are lavender, including the property name in where a setting came from, such as `(system property berlioz.mode)`; paths are not colored. These colors and the sky blue of `INFO` come from the 256-color palette and suit dark backgrounds best. When standard output can encode them, the statuses are the symbols `✓`, `!`, `✗` and `»`, and the facts on the first line are separated by `·`. Any other value, or no value, means `never`, and a non-empty `NO_COLOR` environment variable turns colors off.

Berlioz cannot tell whether the console shows colors, so whatever starts the server decides: the berlioz-dev Gradle plugin sets `-Dberlioz.color=always` when its console supports colors. Production servers and tests need no setting. When Berlioz applies its own console logging, because no logging configuration file loads, it colors the level and logger name as well; an application's own logging configuration can use the property too (see [logging](logging.md#colors-in-development)).

## Global settings

Settings are grouped under `<berlioz>`; attributes and nested elements combine into dot-separated property names. For example, the following sets `berlioz.errors.inline`, `berlioz.errors.detail` and `berlioz.control.network`:

```xml
<global>
  <berlioz>
    <errors inline="false" detail="full"/>
    <control network="loopback"/>
  </berlioz>
</global>
```

The defaults are meant for production. A typical development configuration (`config-local.xml`) changes a few of them:

```xml
<global>
  <berlioz>
    <errors inline="false" detail="full"/>
    <xslt cache="auto"/>
    <control network="loopback"/>
  </berlioz>
</global>
```

Every Berlioz option is documented in the [`BerliozOption` Javadoc](https://javadoc.io/doc/org.pageseeder.berlioz/pso-berlioz), with its default and recommended development and production values. At runtime, the `ListBerliozOptions` generator lists them (see [administration](administration.md)).

### Application settings

Settings under `<app>` are for the application itself. They are available to generators through `GlobalSettings`, and appear as attributes of `header/app` in the output:

```xml
<global>
  <berlioz>
    <app version="1.2.0" date="2026-10-29"/>
  </berlioz>
</global>
```

### Variables

Values may contain `${name}` tokens, resolved against system properties and environment variables, with an optional default: `${name:default}`.

```xml
<global>
  <berlioz>
    <control key="${BERLIOZ_CONTROL_KEY}"/>
  </berlioz>
</global>
```

### Reloading

The configuration can be reloaded at runtime with `berlioz-reload=config` (see [administration](administration.md)). A reload that fails keeps the last valid configuration.

## Redirects

`RedirectFilter` redirects requests whose path matches a rule, using the file named by its `config` init parameter, relative to `WEB-INF`, such as `config/redirect.xml`. Rules are URI patterns: variables matched by `from` are expanded in `to`. The first matching rule applies.

```xml
<redirect-mapping>
  <redirect from="/"             to="/html/home"/>
  <redirect from="/{+path}.psml" to="/html/{+path}" status="301"/>
  <redirect from="/api/v1/{+p}"  to="/api/v2/{+p}"  status="308"/>
  <redirect from="/maintenance"  to="/html/status"  status="307"/>
</redirect-mapping>
```

`status` sets the HTTP status of the redirect:

| Status | Meaning | Method of the next request |
|---|---|---|
| `301` | Moved permanently | Clients may change `POST` to `GET` |
| `302` | Found (temporary) | Clients may change `POST` to `GET` |
| `307` | Temporary redirect | Unchanged, with its body |
| `308` | Permanent redirect | Unchanged, with its body |

A target starting with `/` is sent as is, as `Location: /html/home`: the client resolves it against the URL it requested, so the redirect keeps its scheme, host and port, even behind a reverse proxy. A target relative to the current path, such as `home` or `../home`, is rejected. To change the scheme or host, write an absolute URL, which must pass [redirect validation](../decisions/0017-redirect-only-to-web-urls.md).

Without `status`, the redirect is temporary (`302`). Any other value fails validation, and the filter has no rules until the file is fixed. Prefer `307` or `308` when a redirected path receives requests other than `GET` or `HEAD`. Browsers cache permanent redirects (`301` and `308`), so test a rule as temporary first. Rules are reloaded with `berlioz-reload=redirects` (see [administration](administration.md)).

The `permanent` attribute is deprecated since 0.14.6 and will be removed in 1.0. Berlioz still reads it when `status` is absent (`permanent="yes"` gives `301`), ignores it when `status` is present, and logs a warning when a file uses it. Replace `permanent="yes"` with `status="301"` and remove `permanent="no"`.
