package org.pageseeder.berlioz.servlet;

import org.junit.jupiter.api.Test;
import org.pageseeder.berlioz.furi.URIPattern;
import org.pageseeder.berlioz.furi.URIResolveResult;
import org.pageseeder.berlioz.furi.URIResolver;
import org.pageseeder.berlioz.util.Redaction;

import javax.servlet.RequestDispatcher;
import javax.servlet.ServletInputStream;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletRequestWrapper;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class HttpRequestWrapperTest {

  // getBerliozPath() — prefix mapping (pathInfo present)

  @Test
  void testGetBerliozPath_prefixMapping_returnsPathInfo() {
    HttpServletRequest req = ServletTestSupport.request()
        .servletPath("/html")
        .pathInfo("/home/index")
        .build();
    assertEquals("/home/index", HttpRequestWrapper.getBerliozPath(req));
  }

  @Test
  void testGetBerliozPath_prefixMapping_rootPathInfo() {
    HttpServletRequest req = ServletTestSupport.request()
        .servletPath("/api")
        .pathInfo("/")
        .build();
    assertEquals("/", HttpRequestWrapper.getBerliozPath(req));
  }

  // getBerliozPath() — suffix mapping (no pathInfo, strip extension)

  @Test
  void testGetBerliozPath_suffixMapping_stripsExtension() {
    HttpServletRequest req = ServletTestSupport.request()
        .servletPath("/home/index.html")
        .pathInfo(null)
        .build();
    assertEquals("/home/index", HttpRequestWrapper.getBerliozPath(req));
  }

  @Test
  void testGetBerliozPath_suffixMapping_noExtension() {
    HttpServletRequest req = ServletTestSupport.request()
        .servletPath("/home/index")
        .pathInfo(null)
        .build();
    assertEquals("/home/index", HttpRequestWrapper.getBerliozPath(req));
  }

  @Test
  void testGetBerliozPath_suffixMapping_xmlExtension() {
    HttpServletRequest req = ServletTestSupport.request()
        .servletPath("/service/data.xml")
        .pathInfo(null)
        .build();
    assertEquals("/service/data", HttpRequestWrapper.getBerliozPath(req));
  }

  @Test
  void testGetBerliozPath_suffixMapping_jsonExtension() {
    HttpServletRequest req = ServletTestSupport.request()
        .servletPath("/api/users.json")
        .pathInfo(null)
        .build();
    assertEquals("/api/users", HttpRequestWrapper.getBerliozPath(req));
  }

  @Test
  void testToParameters_nativeRepeatedBodyParameter_firstValueWins() {
    HttpServletRequest base = ServletTestSupport.request()
        .method("QUERY")
        .contentType("application/x-www-form-urlencoded")
        .body("q=raw-body-should-be-ignored")
        .build();
    HttpServletRequest req = new HttpServletRequestWrapper(base) {
      @Override
      public Map<String, String[]> getParameterMap() {
        return Map.of("q", new String[]{"first", "last"});
      }
    };
    URIPattern pattern = new URIPattern("/search");
    URIResolveResult result = new URIResolver("/search").resolve(pattern);

    assertEquals("first", HttpRequestWrapper.toParameters(req, result).get("q"));
  }

  @Test
  void testToParameters_queryError_doesNotReadBody() {
    HttpServletRequest req = new HttpServletRequestWrapper(ServletTestSupport.request()
        .method("QUERY")
        .contentType("application/x-www-form-urlencoded")
        .query("page=2").parameter("page", "2")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 404)
        .build()) {
      @Override
      public ServletInputStream getInputStream() {
        throw new AssertionError("The body must not be read");
      }
    };
    URIResolveResult result = new URIResolver("/search").resolve(new URIPattern("/search"));

    assertEquals(Map.of("page", "2"), HttpRequestWrapper.toParameters(ErrorRequest.wrapIfError(req), result));
  }

  @Test
  void parseFailureForLog_escapesRedactsAndLimitsLength() {
    NumberFormatException forged = new NumberFormatException("For input string: \"12\nERROR forged\"");
    assertEquals("For input string: \"12\\u000aERROR forged\"", HttpRequestWrapper.parseFailureForLog("page", forged));
    assertEquals(Redaction.REDACTED, HttpRequestWrapper.parseFailureForLog("token", forged));
    NumberFormatException longer = new NumberFormatException("1".repeat(200));
    assertEquals(128 + "...".length(), HttpRequestWrapper.parseFailureForLog("page", longer).length());
    assertEquals("null", HttpRequestWrapper.parseFailureForLog("page", new NumberFormatException()));
  }

}
