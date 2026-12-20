package org.pageseeder.berlioz.servlet;

import org.junit.jupiter.api.Test;
import org.pageseeder.berlioz.furi.URIPattern;
import org.pageseeder.berlioz.furi.URIResolver;
import org.pageseeder.berlioz.util.Redaction;

import javax.servlet.RequestDispatcher;
import javax.servlet.ServletInputStream;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletRequestWrapper;

import java.util.List;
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

  // toParameters()

  @Test
  void testToParameters_repeatedParameter_keepsAllValues() {
    HttpServletRequest req = ServletTestSupport.request().parameter("task", "1", "2").build();
    assertEquals(List.of("1", "2"), toParameters(req, "/tasks", "/tasks").get("task"));
  }

  @Test
  void testToParameters_uriVariable_replacesAllValues() {
    // The URI variable has the same value as the first one submitted
    HttpServletRequest req = ServletTestSupport.request().parameter("task", "1", "2").build();
    assertEquals(List.of("1"), toParameters(req, "/tasks/{task}", "/tasks/1").get("task"));
  }

  @Test
  void testToParameters_queryBody_valuesFollowThoseOfQueryString() {
    HttpServletRequest req = ServletTestSupport.request()
        .method("QUERY")
        .query("q=url").parameter("q", "url")
        .contentType("application/x-www-form-urlencoded")
        .body("q=first&q=last&page=2")
        .build();
    Map<String, List<String>> parameters = toParameters(req, "/search", "/search");
    assertEquals(List.of("url", "first", "last"), parameters.get("q"));
    assertEquals(List.of("2"), parameters.get("page"));
  }

  @Test
  void testToParameters_nativeQueryBody_isNotParsedAgain() {
    HttpServletRequest req = ServletTestSupport.request()
        .method("QUERY")
        .contentType("application/x-www-form-urlencoded")
        .body("q=raw-body-should-be-ignored")
        .parameter("q", "first", "last")
        .build();
    assertEquals(List.of("first", "last"), toParameters(req, "/search", "/search").get("q"));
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
    assertEquals(Map.of("page", List.of("2")), toParameters(ErrorRequest.wrapIfError(req), "/search", "/search"));
  }

  private static Map<String, List<String>> toParameters(HttpServletRequest req, String pattern, String path) {
    return HttpRequestWrapper.toParameters(req, new URIResolver(path).resolve(new URIPattern(pattern)));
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
