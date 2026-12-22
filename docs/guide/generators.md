# Generators

A generator reads the request and writes data. Berlioz combines the output of a service's generators and transforms it with XSLT, or sends a handler's output directly ([services](services.md)).

## Generator types

| Interface | Writes with | Output |
|---|---|---|
| `Generator` | `OutputWriter` | XML or JSON, depending on the request |
| `XmlGenerator` | `XmlWriter` | XML only |
| `JsonGenerator` | `JsonWriter` | JSON only |
| `ContentGenerator` | `XMLWriter` (`pso-xmlwriter`) | XML only; the original API, still supported |

All are in `org.pageseeder.berlioz.content`. Prefer `Generator` for new code: the same class can serve an HTML page through XSLT and a JSON API.

```java
public final class HelloGenerator implements Generator {

  @Override
  public Response generate(Request req, OutputWriter out) {
    String name = req.getParameter("name", "world");
    out.startObject("hello")
      .field("name", name)
      .field("message", "Hello " + name, OutputWriter.FieldOption.XML_ELEMENT)
      .endObject();
    return Response.ok();
  }
}
```

In XML, fields become attributes unless they use `FieldOption.XML_ELEMENT`; the output above is:

```xml
<hello name="world"><message>Hello world</message></hello>
```

A generator returns a `Response`: `Response.ok()`, a status, a redirect, headers, or a problem.

A redirect is sent only if its URL is relative, or an `http` or `https` URL on the application's own origin (an upgrade from HTTP to HTTPS is allowed) or on a host listed in `berlioz.redirect.allowed-hosts`. Other targets, such as `javascript:` URLs or a downgrade from HTTPS to HTTP, are answered `400 Bad Request`. An application that must redirect to other hosts, or to an HTTP loopback URI from HTTPS, registers a `RedirectPolicy` through `META-INF/services`.

A service whose generators cannot produce the requested format (for example a JSON request to a service with an `XmlGenerator`) is transformed with the group's XSLT instead.

## Reading parameters

`Request` gives access to HTTP parameters and to the variables of the matched URI pattern, by name. Typed parameters validate and convert values, and throw an `InvalidParameterException` (`400 Bad Request`) when a value is missing or invalid:

```java
int page       = req.parameter("page").asInt().clamp(1, 10000).defaultValue(1);
LocalDate from = req.parameter("from").asLocalDate().optional();
String sort    = req.parameter("sort").oneOf("name", "date", "title").required();
```

For other types, `as` takes a parser, which rejects a value by throwing an exception or returning `null`:

```java
UUID token = req.parameter("token").as(UUID.class, UUID::fromString).required();
```

The last method decides what to do when a value is missing or invalid: for example, `optional()` accepts a missing value but not an invalid one, and `defaultValue(def)` replaces both. The Javadoc of `TypedParameter` lists them all.

`ParameterSpec<T>` defines a parameter once so that several generators can reuse it.

For a repeated parameter such as `?task=1&task=2`, `getParameter` and `parameter` use the first value. An empty first value counts as absent, even if another value follows. `parameterValues` returns all effective values in order, including empty strings, and an empty list for a missing parameter. Validate every value you use.

| Source, in processing order | Effect on values of the same name |
|---|---|
| Query string | Keeps all values in order |
| Form body | Appends values after the query string values |
| Resolved URI variable | Replaces all submitted values with one value |
| Configured generator parameter | Replaces all values for this generator alone |

Each generator declaration in `services.xml` has its own parameters, name and target, even when two instances of the same class compare equal.

The effective values carry no source labels. All configured placeholders use the first values after URI resolution, before any generator-specific replacements. Use distinct names for resource identifiers and display values. For example, a generator handling `/books/{id}` can declare a separate label.

```xml
<parameter name="label" value="Book {id}"/>
```

For `/books/42.xml`, this gives the generator `label=Book 42` and leaves `id=42` available to every generator. If book identifiers must be positive integers, use `req.parameter("id").asLong().inRange(1L, Long.MAX_VALUE).required()`. The overload `required(def)` substitutes a default for invalid input.

## Errors

Throw an `HttpException`, such as `InvalidParameterException` or `UpstreamException`, or return `Response.problem(…)`. Berlioz turns it into an RFC 9457 Problem Details response; see [error handling](error-handling.md).

## Caching

A generator that implements `Cacheable` returns an ETag, which lets Berlioz answer `304 Not Modified`; see [HTTP caching](caching.md).

## Logging

Generators log through SLF4J; see [logging](logging.md).

## Legacy `ContentGenerator`

Existing applications implement `ContentGenerator`:

```java
public final class HelloWorld implements ContentGenerator {

  @Override
  public void process(ContentRequest req, XMLWriter xml) throws BerliozException, IOException {
    String hello = req.getParameter("message", "Hello World");
    xml.openElement("message");
    xml.writeText(hello);
    xml.closeElement();
  }
}
```

`ContentGenerator` remains supported. Converting to `Generator` adds JSON output and the `Response` model.
