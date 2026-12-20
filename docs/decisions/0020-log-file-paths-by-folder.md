# 0020. Log file paths by folder, and exceptions as they are

- **Date:** 2026-12-20 (0.14.9)
- **Status:** Accepted

## Context

Up to 0.14.8, log messages showed most files by their full path or `file:` URL. The part that matters, such as `config/services.xml`, came after a long prefix that differs between deployments. The startup report already showed paths relative to `[webinf]` and `[appdata]`.

Shortening paths has a cost. A log message is often read because something is wrong, so it must not hide where a file really is, nor change what a parser or the operating system reported. Code that only serves logging should also not add processing, state or failures of its own.

A first version also recognized the canonical path of each folder, replaced the folders inside exception messages with regular expressions, and cached both. It was simplified before release: the cache sped up work that was mostly not needed, a log call updated shared state, and the messages no longer showed what was reported.

## Decision

- **Above `DEBUG`, a file is logged relative to the folder of the application that contains it:** `[webinf]`, `[appdata]`, or `[webroot]` for the rest of the web application. A file outside these folders is logged with its full path.
- **At `DEBUG`, the full path is logged.** `DEBUG` is switched on to investigate, when the full path is useful. The file is passed to the logger as it is, so no guard is needed.
- **A stylesheet location is logged by its logical path at every level** (`StylesheetLocation.logicalPath()`). It is already short, and also identifies a stylesheet that is not a file, such as a `classpath:` resource. The exception is a missing stylesheet file: the message shows where to create it, so the file is logged with its label, as any other file.
- **Exceptions are logged as they are.** Folders are not replaced in their messages or stack traces.
- **Labelling a path only compares paths.** `FilePaths.forLog` keeps no state, does not access the file system, and does not throw when a path is invalid. It escapes control characters, as [0016](0016-log-errors-by-cause.md) does for values from the request.
- **`FilePaths.forLog` is called directly in the log statement, without a guard.** It is cheap, `INFO` and above are usually enabled, and these messages go with reading a file or reporting a failure. The Sonar rule against it (`java:S2629`) is suppressed on the method. The fluent API of SLF4J and arguments evaluated lazily were considered, and left out: they add more code than they save.

## Consequences

- A file reached through a symbolic link may be logged with its full path, which is longer but correct.
- Labels make the log easier to read; they are not a security measure. Logs still contain full paths and must be protected accordingly.
- The same file may appear in two forms, with a label in a message and with its full path in the exception that follows.
- Suppressing `java:S2629` covers the whole method: a review must catch an expensive argument added to another of its log statements.
- A message logged often, such as one for each file parsed, belongs at `DEBUG`, where it can be switched on by its logger.
