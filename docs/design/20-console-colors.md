# 20. Console Colors

**Status:** Done · **Target:** 0.14.8

## Motivation

Berlioz reports its startup and shutdown on the console (`[BERLIOZ_INIT]` and `[BERLIOZ_STOP]` lines from `AppInitializer`). The banner is plain text, so problems (`(!)` lines, `FAIL` sections) look like every other line. They get lost among the container's and the application's output.

A web application cannot tell whether its console supports colors: under a servlet container, standard output is a pipe or a file, and `System.console()` says nothing useful. The process that starts the container has to decide. For local development, that is the berlioz-dev Gradle plugin (`org.pageseeder.berlioz-dev`). It works out whether the developer's console shows colors (from Gradle's console mode, `NO_COLOR` and its `berliozDev.color` setting) and tells the server JVM.

## Proposal

### The `berlioz.color` system property

Berlioz defines one system property, `berlioz.color`, with the values `always` and `never`. It is read like `berlioz.mode`, and starters set it like `berlioz.mode`, as `-Dberlioz.color=always`.

- A missing or unknown value means `never`: production, WAR deployments and tests stay plain without any configuration.
- When the environment variable `NO_COLOR` (no-color.org) is set and not empty, `always` is ignored.
- `auto` is not a value: Berlioz cannot detect a terminal, so whatever starts the JVM decides.
- The property is JVM-wide, so the application's logging configuration can use it as well (see below).

berlioz-dev sets the property on every server it starts, to `always` or `never`. Older Berlioz versions ignore it.

### Startup and shutdown banner

When `berlioz.color` is `always`, `ConsoleStyle` styles the lines with the basic ANSI colors, resetting at the end of each line. This table describes the 0.14.7 text, still printed with `berlioz.console=legacy`; the new report format of [theme 21](21-startup-console.md) styles each line from its kind instead:

| Line | Style |
|---|---|
| `[BERLIOZ_INIT]` / `[BERLIOZ_STOP]` prefix and the `=====` rules | bright black (gray) |
| `(!) …` | yellow |
| `… OK ---…`, `Lifecycle: OK …`, `Done!`, `Bye now!` | green |
| `… FAIL ---…` | red |
| other lines | unchanged |

The palette is the same as berlioz-dev's, so the whole local console reads as one system. Gray is bright black (`ESC[90m`) rather than faint (`ESC[2m`): IntelliJ's run console ignores faint and would show those lines in the default color. The few constants are copied, not shared: berlioz-dev and Berlioz never share a classpath. The text, the prefixes and the stream (`System.out`) don't change, so anything that parses the banner keeps working once escape codes are stripped, and is unaffected when colors are off.

### Logback fallback pattern

When no logging configuration file loads, `LogbackSetup` logs to the console with `CONSOLE_PATTERN`. When `berlioz.color` is `always`, it uses `%highlight(%-5level)` and `%gray(%logger{36})` in that pattern.

### Application logging configurations

Berlioz does not change an application's own logging configuration. The guide shows how a mode configuration (typically `logback-local.xml`) can choose its pattern from the property with logback's nested variable substitution, without Janino or `<if>`:

```xml
<property name="PATTERN_always" value="%highlight(%-5level) %gray(%logger{30}) - %msg%n"/>
<property name="PATTERN_never"  value="%-5level %logger{30} - %msg%n"/>

<appender name="STDOUT" class="ch.qos.logback.core.ConsoleAppender">
  <encoder>
    <pattern>${PATTERN_${berlioz.color:-never}}</pattern>
  </encoder>
</appender>
```

## Decisions

- **A system property, not `FORCE_COLOR`/`CLICOLOR_FORCE`**: the meaning of those variables varies between tools (Node uses levels 0–3), and a `berlioz.` property sits next to `berlioz.mode` and `berlioz.appdata`. `NO_COLOR` is honoured because it is the one widely shared convention, and it can only turn colors off.
- **`always`/`never` rather than a boolean**: the same values as `--color` in GNU tools and git, Maven's `style.color` and Spring Boot's `spring.output.ansi.enabled`. The `auto` resolution belongs to the starter.
- **Logback's `%highlight` keeps its colors** (WARN red, ERROR bold red, INFO blue), even though the banner and berlioz-dev show warnings in yellow. Matching them would need a custom converter in every application.
- **No dependency** (Jansi, JLine): the escape codes are a few constants.

## Implementation

- `pso-berlioz`: `ConsoleStyle`, a package-private helper next to `AppInitializer`. It reads `berlioz.color` and `NO_COLOR` once, and styles legacy lines by their content (prefix, `(!)`, `OK`, `FAIL`); the report of theme 21 styles them by kind. Unit tests cover the styling on and off.
- `LogbackSetup`: choose `CONSOLE_PATTERN` or a colored variant from the same helper.
- Documentation: `berlioz.color` in `docs/guide/configuration.md` next to `berlioz.mode`, with the logback snippet in the logging guide. Changelog entry.

## Open Questions

- Should the logging startup snapshot (theme 19) report whether colors are on?
