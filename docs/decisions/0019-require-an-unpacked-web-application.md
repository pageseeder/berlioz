# 0019. Require an unpacked web application

- **Date:** 2026-12-14 (0.14.8)
- **Status:** Accepted

## Context

Berlioz locates the web application with `ServletContext.getRealPath("/")`. A container that serves a WAR without unpacking it, such as Jetty with `extractWAR=false` or Tomcat with `unpackWARs="false"`, returns `null`, and Berlioz failed at startup with a `NullPointerException` before printing anything.

Berlioz has always run from a folder, and much of it depends on one:

- the public API returns files: `GlobalSettings.getWebInf()`, `getAppData()`, `getConfig()`, `getDirProperty()` and `getFileProperty()`, which applications and their generators use to find their own files;
- the global configuration, the services configuration, the logging configuration and the redirect and relocation rules are read as files from `WEB-INF/config`, and reloads are based on those files;
- the stylesheets of the application are read from `WEB-INF/xslt`;
- some features write or inspect files: the bundler writes bundles and compares modification times, legacy overlays are unpacked into `WEB-INF`, and entity tags are computed from the size and modification time of files.

Reading every configuration file and stylesheet with `ServletContext.getResource()` would let Berlioz start from a packed WAR, but it would change how reloads detect changes, require resource-based replacements for the `File` methods of `GlobalSettings`, and still leave the features that write files without a place to write them.

## Decision

- **An unpacked web application is required**: the servlet context must have a real path, the folder that contains `WEB-INF`.
- **The failure is explicit**: when the servlet context has no real path, Berlioz fails to start with a message saying that it requires an unpacked web application, naming the context and the container settings to change. `InitServlet`, `BerliozServlet` and the redirect and relocation filters perform the same check.
- **Resources from the classpath remain the way to ship read-only content**: overlays contribute services and stylesheets from JARs ([0010](0010-classpath-overlays-with-filesystem-precedence.md)), and `berlioz.appdata` keeps environment-specific configuration outside the application.

## Consequences

- Tomcat and Jetty unpack WARs by default, and a container image can ship the unpacked folder, so most deployments are unaffected.
- A deployment that does not unpack the WAR gets a clear error instead of a `NullPointerException`, and the guide states the requirement.
- The `File` methods of `GlobalSettings`, file-based reloads and the features that write files keep working as they are.
- Supporting packed WARs would need resource-based loading and a change to the public API; it can be reconsidered for 1.0 if a concrete need appears.
