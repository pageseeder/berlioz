# HTTP Caching

Whenever it can, Berlioz generates [entity tags](https://www.rfc-editor.org/rfc/rfc9110#name-etag) (ETags) so that clients and proxies can cache responses and Berlioz can answer `304 Not Modified` without running the generators.

## Is a service cacheable?

A service is cacheable when every generator in it implements `Cacheable` and returns an ETag:

```java
public final class GetArticle implements Generator, Cacheable {

  @Override
  public @Nullable String getETag(Request req) {
    // For example, the last modified date of the source document
    return Long.toString(lastModified(req.getParameter("id", "")));
  }

  @Override
  public Response generate(Request req, OutputWriter out) {
    // ...
  }
}
```

The ETag does not need to be specific: the last modified date of a file, database or index is fine, as long as it changes whenever the output would. It must be fast to compute, because it runs on every request; if it isn't comfortably under 10 ms, there may be no point in computing one. The `berlioz-profile` control parameter reports the time taken (see [administration](administration.md)).

Returning `null` makes the response non-cacheable for that request, which is useful when a generator can only sometimes produce a cacheable response. If `getETag` throws, Berlioz logs the failure and treats the response as non-cacheable. Checks that must run on every request, such as authorization, must not rely on content generation, since a matching ETag skips it.

Legacy `ContentGenerator` implementations override `getETag(ContentRequest)` instead, which is deprecated.

Only `GET` and `HEAD` requests use ETags. `QUERY` responses are never cached, since the ETag does not take the request body into account.

## How Berlioz computes the ETag

For a cacheable service, Berlioz combines:

- the ETag seed created at startup;
- the ETag of the XSLT templates, when the response is transformed;
- the ETag of each generator.

So the ETag changes when the application restarts, when a stylesheet changes, or when any generator returns a different ETag. It does not include the service definitions: after changing services, reload with `berlioz-reload=services,etags` so that clients revalidate ([administration](administration.md)).

## How Berlioz sets `Cache-Control`

For a cacheable response, Berlioz sends `ETag`, `Expires` and `Cache-Control`. The `Cache-Control` value is the first of:

1. The `cache-control` attribute of the service in `services.xml`.
2. The `cache-control` init parameter of the Berlioz servlet.
3. The global `berlioz.http.cache-control` setting.
4. `private, no-cache`.

An explicitly empty global setting or servlet init parameter also uses `private, no-cache`.

The default lets a private cache, such as the browser, store the response but requires it to
revalidate before reuse; a shared cache, such as a CDN or reverse proxy, must not store it. The
ETag does not depend on the user and Berlioz does not send `Vary: Cookie`, so a shared cache that
revalidated a stored response could otherwise receive a `304` for one user and serve the page it
stored for another. Set `cache-control="public, max-age=…"` on a service only when its output is
the same for everyone, and use `no-store` when even the browser must not store it.

A response that is not cacheable, because a generator is not `Cacheable` or returns no ETag, is
sent with `Cache-Control: private, no-cache` and `Expires: 0`, whatever the settings above; error
responses are sent with `no-store`.

The `BerliozSource` servlet of the kickstart fragment (`*.src`) sets its own `cache-control` init
parameter, `private, max-age=0, must-revalidate`, so it is not affected by the global setting.

### Service

```xml
<service id="article" method="get" cache-control="public, max-age=300">
  ...
</service>
```

### Servlet

```xml
<servlet>
  <servlet-name>BerliozHTML</servlet-name>
  <servlet-class>org.pageseeder.berlioz.servlet.BerliozServlet</servlet-class>
  <init-param>
    <param-name>cache-control</param-name>
    <param-value>private, max-age=60</param-value>
  </init-param>
</servlet>
```

### Global configuration

The built-in default is `private, no-cache`. Override it globally when the application needs a
different policy, for example to prevent storage even in private caches:

```xml
<global>
  <berlioz>
    <http cache-control="no-store"/>
  </berlioz>
</global>
```

In development, the default `private, no-cache` ensures that browsers revalidate pages.
