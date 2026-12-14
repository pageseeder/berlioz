# 21. Startup Console

**Status:** Done · **Target:** 0.14.8

## Motivation

`AppInitializer` reports the startup and shutdown of a Berlioz application on standard output, as `[BERLIOZ_INIT]` and `[BERLIOZ_STOP]` lines. [Theme 20](20-console-colors.md) colors these lines, but the content itself is uneven, and color cannot fix that:

- **Sections end in different ways.** Sections close with `OK ----`, `FAIL ----`, `DONE ----`, `DONE (with errors) ----` or `OK (No listeners)`; *Config folder* and *Overlays* have no closing line. Archives unpacked from `WEB-INF/overlays/` are reported under *Overlays*, overlay JARs inside the *Services* check as "classpath overlays".
- **`(!)` means both warning and error.** A Log4j 1 deprecation notice looks the same as a missing `services.xml`. The marker's position varies: `(!) Logging: …`, `Lifecycle: (!) …`, or `(!) Unable to…` without a category.
- **The outcome is not reported.** `Done!` is printed even after a `FAIL` section.
- **The reported settings are arbitrary.** *Config* always prints the same five options, including the deprecated `berlioz.xml.header.version`, but not the security-relevant settings an application may have relaxed (`berlioz.errors.detail`, `berlioz.control.key`, `berlioz.control.network`). This goes against secure by default: a relaxed guard should be visible.
- **Key facts are missing:** the Java version, the servlet container (`ServletContext.getServerInfo()`) and how long startup took.
- **Exceptions are printed in full** at all times, frame by frame. When service discovery fails, the message says "see server logs" although logging is not configured yet at that point.
- **Shutdown is inconsistent with startup:** `Application Base` vs `Application base`, `(No listener)` vs `(No listeners)`, no result line after listeners stop, and a listener that fails to stop is reported without its exception.
- **Styling depends on wording.** `ConsoleStyle` recognises `OK`, `FAIL` and `(!)` lines with regular expressions, so rewording a message can silently change or lose its color.

Different deployments also want different amounts of output: a developer diagnosing configuration wants every file Berlioz looked at, while a production server with many contexts needs only the outcome and any problems.

## Proposal

### Structured console reporting

Replace `console(Phase, String)` with a small package-private helper that records the kind of each line:

| Kind | Meaning |
|---|---|
| `ok(section, summary)` | The section succeeded; the summary carries its key facts |
| `warn(section, message)` | Berlioz continues, but something should be looked at |
| `fail(section, message)` | The section failed; the application will not work as configured |
| `info(section, message)` | A deliberate choice to be aware of, such as a relaxed security default; shown at every level, not counted as a problem |
| `detail(section, message)` | Supporting fact, shown at `normal` and `verbose` |
| `verbose(section, message)` | Diagnostic fact, shown at `verbose` only |

Each init step returns its result instead of printing as it goes, so the section's status line comes first and its details follow, indented under it. The helper counts warnings and errors for the final line, applies the verbosity level, and styles each line from its kind, so the new format no longer styles lines from their wording; only the deprecated `legacy` level still does.

The sections are fixed and appear in startup order: *Mode*, *AppData*, *Overlays* (overlays and legacy overlays together, see below), *Services*, *Logging*, *Config*, *Lifecycle*. The config folder is reported as a detail of *Config* when it is not the default.

### Line format

```
[BERLIOZ_INIT] <status> <Section>   <summary or message>
[BERLIOZ_INIT]                      <detail>
```

- The section name is padded to a fixed-width column, which replaces the `----` trailers and makes the output readable without colors.
- Status markers are fixed-width: `OK  `, `WARN`, `FAIL`, `INFO` in plain output; `✓`, `!`, `✗`, `»` when symbols are enabled (see below).
- In color mode, the status and the section name are colored (bright green, bright yellow, red, and sky blue `38;5;75` from the 256-color palette), so that normal lines stand out as much as problems; the prefix stays gray (theme 20) and the message stays in the default color, except for values such as modes, property names and their values, which are lavender (`38;5;147`). Section names are neither bold nor italic: italics, like faint text, are ignored by several consoles.

### First and last lines

The first line names the version and the runtime; the last line gives the outcome:

```
[BERLIOZ_INIT] Starting Berlioz 0.14.8 · Java 17.0.13 · jetty/12.0.16
...
[BERLIOZ_INIT] Started in 412 ms with 1 warning
```

The second line, `Root`, is the folder of the application, which contains `WEB-INF`; its label has no status marker and is aligned with the section labels, at startup and at shutdown, where it tells which application stops when a container runs several. The servlet container is named as `ServletContext.getServerInfo()` returns it, such as `jetty/12.0.16`. The facts on the first line are separated by `·` when symbols are enabled (see below), and by a comma otherwise, so that plain output stays ASCII. The text of the last line is bold pink, like the title, so that the first and last lines frame the report. It has no status marker: the section lines above it give the details, and the words give the outcome. With no problems, the verb is followed by `successfully`, such as `Started successfully in 412 ms`; otherwise the number of errors (red) and warnings (yellow) follows, such as `Started in 412 ms with 1 error and 2 warnings`, with `with` and `and` in the default color. When an exception stops the startup, the whole line is red. Shutdown follows the same pattern, ending with `Stopped successfully in 8 ms` or `Stopped in 8 ms` and its problem count.

### What each level shows

A new option selects the amount of output:

| Level | Shows |
|---|---|
| `quiet` | One summary line (version, mode, duration, problem count), then every warning, error and `INFO` line |
| `normal` (default) | The first line, the root of the application, one status line per section with its key facts, warnings, errors and the last line |
| `verbose` | Everything in `normal`, plus every file looked at, where each setting came from, every option value, legacy overlay file counts and stack traces |
| `legacy` (deprecated) | The 0.14.7 format, unchanged; warnings, errors and information reported once logging is configured are logged instead; removed in 1.0 |

Errors, warnings and `INFO` lines are shown at every level. There is no silent level: a missing `services.xml` must never be invisible, and output can be discarded by redirecting standard output.

The option is read like `berlioz.mode` and `berlioz.logging`, before the first line is printed: servlet init-param `console`, context-param `berlioz.console`, system property `berlioz.console`, then environment variable `BERLIOZ_CONSOLE`. A missing or unknown value means `normal`; an unknown value is reported as a warning. It is not a `config.xml` option, because that file is loaded last.

### Overlays and legacy overlays

The console uses the same terms as the [overlays guide](../guide/overlays.md):

- **Overlay**: a JAR on the classpath that contributes `META-INF/berlioz/services.xml` ([ADR 0010](../decisions/0010-classpath-overlays-with-filesystem-precedence.md)). The console no longer says "classpath overlay".
- **Legacy overlay**: an archive in `WEB-INF/overlays/` that Berlioz unpacks on top of the application at startup. Legacy overlays are deprecated and will be removed in 1.0.

At `normal`, *Overlays* lists each overlay by name and version on its status line, or `none`. Each legacy overlay is a warning that names the archive and points to its replacement, for example `legacy overlay WEB-INF/overlays/search-1.2.zip is deprecated; package it as an overlay JAR`. The number of files unpacked is shown at `verbose`. Two versions of the same legacy overlay, or an archive that cannot be unpacked, remain warnings.

### What the Config section reports

At `normal`, *Config* reports the file used and the number of properties, then only the built-in options whose value differs from their default. Options that relax a security default are reported as `INFO`, in every mode, for example:

- `berlioz.errors.detail` other than `minimal`
- a `berlioz.control.network` other than `off`
- `berlioz.redirect.trust-forwarded-headers=true`, which is safe only if every request passes through a proxy that overwrites the forwarded headers

They are not repeated in the list of options that differ from their default. They are deliberate choices, typically for local development, so they are not counted as warnings, but they remain visible at every level: Berlioz does not guess from the mode name which environments are trusted. A `berlioz.control.key` is not reported: a strong key is the intended way to authorize control in production.

Deprecated option values are not logged while the report is printed, since the report already lists them; they are logged when the configuration is reloaded.

At `verbose`, every built-in option is listed with its value and origin. Deprecated options are reported as warnings when they are set, not printed when they are not.

### Exceptions

At `normal`, an exception is one line: its type and message, then the message of each cause. Stack frames are shown at `verbose`. Once logging is configured (*Lifecycle* onwards and at shutdown), the full exception is also logged through SLF4J, so the console line can point to the logs truthfully. An unexpected exception that stops the startup is not caught by any section: the lines not yet printed are printed, then a last line names the exception, which is rethrown.

### Unicode symbols

`✓` (U+2713), `✗` (U+2717), `!` and `»` (U+00BB) are used instead of `OK`, `FAIL`, `WARN` and `INFO` only when both are true:

- colors are on (`berlioz.color=always`, theme 20), so whatever started the JVM has decided that the console is interactive, and
- the standard output charset can encode them (from `stdout.encoding`, `sun.stdout.encoding`, or the default charset on Java 11).

Otherwise the output stays ASCII. No new option controls this.

### Examples

`normal`, with colors and symbols:

```
[BERLIOZ_INIT] Starting Berlioz 0.14.8 · Java 17.0.13 · jetty/12.0.16
[BERLIOZ_INIT]   Root        /work/app
[BERLIOZ_INIT] ✓ Mode        dev (system property berlioz.mode)
[BERLIOZ_INIT] ✓ AppData     [webinf] (default)
[BERLIOZ_INIT] ✓ Overlays    berlioz-admin 0.6.2
[BERLIOZ_INIT] ✓ Services    [webinf]/config/services.xml
[BERLIOZ_INIT] ✓ Logging     [webinf]/config/logback-dev.xml
[BERLIOZ_INIT] ✓ Config      [webinf]/config/config-dev.xml (14 properties)
[BERLIOZ_INIT]               berlioz.xslt.cache = auto
[BERLIOZ_INIT] » Config      berlioz.errors.detail = full: error responses include exception details
[BERLIOZ_INIT] ✓ Lifecycle   1 listener started
[BERLIOZ_INIT] Started successfully in 412 ms
```

The same startup at `quiet`, in plain output:

```
[BERLIOZ_INIT] Berlioz 0.14.8 started successfully in 412 ms (mode dev)
[BERLIOZ_INIT] INFO Config      berlioz.errors.detail = full: error responses include exception details
```

## Decisions

- **One status line per section, summary first.** The status line is what a reader scans for; details support it. Returning a result from each step, instead of printing during it, also makes the steps testable without capturing standard output.
- **The kind of line is explicit, not inferred from its text.** Styling, symbols, filtering and problem counts all depend on it.
- **`quiet` is one line plus problems**, not one line per section: when everything works one line is enough, and when it doesn't, the problems are what matter.
- **No silent level.** Errors are always reported (secure by default).
- **The new format is the default in 0.14.8, with a deprecated `legacy` level.** Tools may parse the banner, and behavior changes within 0.14.x keep a deprecated opt-out until 1.0. `berlioz.console=legacy` prints the 0.14.7 text, with colors from theme 20 when enabled, and is removed in 1.0. The upgrade guide documents the new format and the opt-out.
- **Symbols follow colors.** The starter that decides colors already knows the console is interactive; a separate switch would be a knob without a need. Words remain in plain output so `grep FAIL` keeps working and nothing relies on color alone. Emoji (`✅`, `❌`, `⚠️`) are not used: they are double-width and render inconsistently.
- **No italics or bold for section names.** Support varies across consoles, and column alignment gives the same structure in every console, colored or not.
- **"Overlay" means the JAR mechanism, and the old one is "legacy overlay".** This matches the overlays guide and ADR 0010. "Module" was considered and rejected: it is easily confused with Java modules (`module-info.java`) and with Gradle modules. Other terms ("plugin", "extension") suggest an API that overlays don't have.
- **Report deviations, not a fixed list.** What differs from the defaults is what affects the application; relaxed security settings are reported as `INFO` in every mode, not as warnings.
- **A missing `config.xml` is a warning.** Berlioz runs on its defaults without one; a file that exists but cannot be loaded remains an error.
- **Configuration validation is left to [theme 5](05-configuration-validation.md).** When it is implemented, requirement violations will be reported as *Config* warnings and errors using the kinds introduced here; nothing is reserved for them in 0.14.8.
- **Services reports sources, not a service count.** The status line names the filesystem `services.xml` and the overlays that contribute services, which discovery already provides. Loading the registry at startup to count services is left to the admin diagnostics.
- **berlioz-dev will expose the level.** A `berliozDev.console` setting, like the one for `berlioz.color`, is follow-up work in the berlioz-dev plugin; until then `-Dberlioz.console` works.
