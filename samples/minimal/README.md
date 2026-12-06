# Minimal Berlioz Sample

This module is a small WAR application that demonstrates the minimum pieces of a Berlioz site:

- `pso-berlioz-kickstart` on the classpath for servlet mappings and fallback transforms.
- `WEB-INF/config/services.xml` for URI-to-generator mapping.
- `WEB-INF/config/config.xml` plus `config-local.xml` for base and local-mode settings.
- `WEB-INF/xslt/html/default.xsl` for HTML rendering.
- `WEB-INF/xslt/xml/default.xsl` and `WEB-INF/xslt/json/default.xsl` for simple format checks.
- `WEB-INF/web.xml` sets `index.html` as the welcome file. Since `*.html` is mapped to Berlioz, that
  resolves to the `index` service (an `org.pageseeder.berlioz.generator.NoContent` generator, whose
  only job is to be picked up by `default.xsl`); a static `index.html` file would never be reached.
- `favicon.svg` / `favicon.ico` are genuinely static files — no extension mapping intercepts them.

Run it locally:

```bash
./gradlew :samples:minimal:appRun
```

Press ENTER to stop the server.

Then open http://localhost:8999/ for a welcome page linking to every route below, or try them directly:

- http://localhost:8999/hello.html
- http://localhost:8999/hello.xml
- http://localhost:8999/hello.src
- http://localhost:8999/hello.json
- http://localhost:8999/api/note.json
- https://localhost:8444/hello.html

The server is the [`org.pageseeder.berlioz-dev`](https://github.com/pageseeder/berlioz-dev) Gradle plugin:
embedded Jetty 12 (EE8), which needs a Java 17 toolchain; the sample code still compiles for Java 11.
It runs with `berlioz.mode=local` and `berlioz.appdata=local/appdata`, so `config-local.xml` overrides
the base configuration during local development. XSLT, configuration and static files are applied
without a restart, and the plugin replaces `@APP_VERSION@` and `@APP_DATE@` in `config.xml`.
Use `appRunDebug` to attach a debugger on port 5005, or `appRunWar` to run the packaged WAR.

`hello.src` shows the raw Berlioz XML before XSLT. It requires Berlioz control authorization, which
`config-local.xml` grants to loopback requests with `berlioz.control.network=loopback`.

The API sample uses direct JSON generators:

```bash
curl http://localhost:8999/api/note.json
curl -X POST 'http://localhost:8999/api/note.json?text=Hello%20Berlioz'
curl http://localhost:8999/api/note.json
```
