# berlioz-kickstart
Simple jar for Servlet 3.0 to make it easier to configure a Berlioz site

This jar simply defines a Web fragment and some fallback templates to make it easier
to start your Berlioz project.

## Berlioz mapping

The Web fragment maps the extensions below to some Berlioz XSLT

    *.html -> /xslt/html/[group].xsl
    *.xml  -> /xslt/xml/[group].xsl   (fallback XSLT if undefined)
    *.json -> /xslt/json/[group].xsl  (fallback XSLT if undefined)
    *.src  -> Raw Berlioz XML (requires Berlioz control authorization)
    *.jsp, *.jspf, *.jspx, *.xsp (and upper case) -> 404

The XML fallback reduces information disclosure by default (since 0.14.5): it only
keeps `root/@service`, `root/@group`, `root/@flags`, `content/@name`, `content/@target`,
`content/@status` and the generator payload. The `<header>` is replaced by a comment
noting its removal. Applications should generally provide their own
`/xslt/xml/[group].xsl` template; use `*.src` to inspect the full envelope.

The JSON fallback returns an empty object.

The `*.src` mapping shows developers the raw Berlioz XML before XSLT. Since 0.14.5, it only
serves requests authorized for Berlioz control (`berlioz.control.network`,
`berlioz.control.key`, or the delegated request attribute); other requests receive a 404.
For local development, set `berlioz.control.network=loopback`.

Since 0.14.8, the JSP extensions are mapped to `NotFoundServlet`, which answers 404:
Jetty's default descriptor maps them to its JSP servlet, which answers 500 without JSP
support, and the default servlet would serve the source of such a file.

These mappings are added at startup by `JspNotFoundListener`, declared by the fragment, one
extension at a time and only if the application has not mapped it already:

| The application wants                    | It does                                                                          |
|------------------------------------------|----------------------------------------------------------------------------------|
| A 404 for every JSP extension            | Nothing                                                                          |
| Its own handling for some extensions     | Maps them to any servlet in its `web.xml`; the others still get a 404            |
| Another servlet for all of them          | Declares a servlet named `NotFound` with its own class in its `web.xml`          |
| No JSP mapping at all                    | Sets the context parameter `org.pageseeder.berlioz.kickstart.jsp-not-found` to `false` |

## Usage

Simply include the berlioz kickstart jar in your classpath and your webapp will be Berlioz-enabled with the extensions defined above.
