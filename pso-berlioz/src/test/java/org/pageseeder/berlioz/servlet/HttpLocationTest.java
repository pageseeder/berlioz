package org.pageseeder.berlioz.servlet;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.pageseeder.berlioz.xml.XmlStringBuilder;

import javax.servlet.http.HttpServletRequest;

@SuppressWarnings("removal") // toBaseURL() is deprecated
class HttpLocationTest {

  // build() tests
  // ---------------------------------------------------------------------------

  @Test
  void testBuildExtractsSchemeHostPort() {
    HttpServletRequest req = ServletTestSupport.request()
        .scheme("http").host("example.org").port(8080)
        .uri("/page.html").query(null)
        .contextPath("").servletPath("/page.html").pathInfo(null)
        .build();
    HttpLocation loc = HttpLocation.build(req);
    Assertions.assertEquals("http", loc.scheme());
    Assertions.assertEquals("example.org", loc.host());
    Assertions.assertEquals(8080, loc.port());
  }

  @Test
  void testBuildExtractsPathAndQuery() {
    HttpServletRequest req = ServletTestSupport.request()
        .scheme("https").host("example.org").port(443)
        .uri("/search").query("q=berlioz&page=2")
        .contextPath("").servletPath("/search.html").pathInfo(null)
        .build();
    HttpLocation loc = HttpLocation.build(req);
    Assertions.assertEquals("/search", loc.path());
    Assertions.assertEquals("q=berlioz&page=2", loc.query());
  }

  @Test
  void testBuildNullQueryBecomesEmpty() {
    HttpServletRequest req = ServletTestSupport.request()
        .scheme("http").host("example.org").port(80)
        .uri("/page").query(null)
        .contextPath("").servletPath("/page.html").pathInfo(null)
        .build();
    HttpLocation loc = HttpLocation.build(req);
    Assertions.assertEquals("", loc.query());
  }

  @Test
  void testBuildPathInfoIsPopulated() {
    HttpServletRequest req = ServletTestSupport.request()
        .scheme("http").host("example.org").port(80)
        .uri("/api/users").query(null)
        .contextPath("").servletPath("/api").pathInfo("/users")
        .build();
    HttpLocation loc = HttpLocation.build(req);
    Assertions.assertNotNull(loc.info());
    Assertions.assertEquals("/users", loc.info().path());
    Assertions.assertEquals("/api", loc.info().prefix());
  }

  // toBaseURL() — default port suppression
  // ---------------------------------------------------------------------------

  @Test
  void testToBaseUrlDefaultHttpPort() {
    HttpServletRequest req = ServletTestSupport.request()
        .scheme("http").host("example.org").port(80).uri("/").build();
    Assertions.assertEquals("http://example.org", HttpLocation.toBaseURL(req).toString());
  }

  @Test
  void testToBaseUrlNonDefaultHttpPort() {
    HttpServletRequest req = ServletTestSupport.request()
        .scheme("http").host("example.org").port(8080).uri("/").build();
    Assertions.assertEquals("http://example.org:8080", HttpLocation.toBaseURL(req).toString());
  }

  @Test
  void testToBaseUrlDefaultHttpsPort() {
    HttpServletRequest req = ServletTestSupport.request()
        .scheme("https").host("secure.example.org").port(443).uri("/").build();
    Assertions.assertEquals("https://secure.example.org", HttpLocation.toBaseURL(req).toString());
  }

  @Test
  void testToBaseUrlNonDefaultHttpsPort() {
    HttpServletRequest req = ServletTestSupport.request()
        .scheme("https").host("secure.example.org").port(8443).uri("/").build();
    Assertions.assertEquals("https://secure.example.org:8443", HttpLocation.toBaseURL(req).toString());
  }

  // toBaseURL() — forwarded headers (see HttpRequestsTest for the trusted case)
  // ---------------------------------------------------------------------------

  @Test
  void testToBaseUrlIgnoresForwardedHeadersByDefault() {
    HttpServletRequest req = ServletTestSupport.request()
        .scheme("https").host("example.org").port(443)
        .header("X-Forwarded-Proto", "http")
        .header("X-Forwarded-Host", "example.org:8080")
        .build();
    Assertions.assertEquals("https://example.org", HttpLocation.toBaseURL(req).toString());
  }

  // toXML()
  // ---------------------------------------------------------------------------

  @Test
  void testToXmlContainsSchemeHostPort() {
    HttpServletRequest req = ServletTestSupport.request()
        .scheme("http").host("example.org").port(8080)
        .uri("/page.html").query("a=1")
        .contextPath("").servletPath("/page.html").pathInfo(null)
        .build();
    HttpLocation loc = HttpLocation.build(req);
    XmlStringBuilder xml = new XmlStringBuilder();
    loc.toXml(xml);
    String out = xml.toString();
    Assertions.assertTrue(out.contains("scheme=\"http\""));
    Assertions.assertTrue(out.contains("host=\"example.org\""));
    Assertions.assertTrue(out.contains("port=\"8080\""));
    Assertions.assertTrue(out.contains("query=\"a=1\""));
    Assertions.assertTrue(out.contains("base=\"http://example.org:8080\""));
    Assertions.assertTrue(out.contains("http://example.org:8080/page.html?a=1"));
  }

  @Test
  void testToXmlOmitsPortFromBaseWhenDefault() {
    HttpServletRequest req = ServletTestSupport.request()
        .scheme("http").host("example.org").port(80)
        .uri("/page.html").query(null)
        .contextPath("").servletPath("/page.html").pathInfo(null)
        .build();
    HttpLocation loc = HttpLocation.build(req);
    XmlStringBuilder xml = new XmlStringBuilder();
    loc.toXml(xml);
    String out = xml.toString();
    Assertions.assertTrue(out.contains("base=\"http://example.org\""));
    Assertions.assertFalse(out.contains(":80"), "Base URL should not contain :80");
  }
}
