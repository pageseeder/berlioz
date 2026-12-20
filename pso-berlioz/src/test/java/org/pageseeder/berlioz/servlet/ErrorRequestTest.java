package org.pageseeder.berlioz.servlet;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.servlet.DispatcherType;
import javax.servlet.RequestDispatcher;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletRequestWrapper;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ErrorRequestTest {

  @Test
  void wrapIfError_noError_returnsSameRequest() {
    HttpServletRequest req = ServletTestSupport.request().query("a=1").build();
    assertSame(req, ErrorRequest.wrapIfError(req));
  }

  @Test
  void exposesOnlyQueryStringParameters() {
    // The form field is exposed by the container, as for a POST
    HttpServletRequest req = error("a=1&b=x+y%C3%A9&a=2&flag&&empty=", "field");
    assertEquals(List.of("a", "b", "flag", "empty"), Collections.list(req.getParameterNames()));
    assertArrayEquals(new String[]{"1", "2"}, req.getParameterValues("a"));
    assertEquals("1", req.getParameter("a"));
    assertEquals("x y\u00e9", req.getParameter("b"));
    assertEquals("", req.getParameter("flag"));
    assertEquals("", req.getParameter("empty"));
    assertNull(req.getParameter("field"));
    assertNull(req.getParameterValues("field"));
    assertEquals(4, req.getParameterMap().size());
  }

  @Test
  void leavesOutMalformedParameters() {
    HttpServletRequest req = error("a=%zz&%=1&b=2", "field");
    assertEquals(List.of("b"), Collections.list(req.getParameterNames()));
  }

  @Test
  void leavesOutParametersOverLimit() {
    HttpServletRequest atLimit = error("a=1&".repeat(999) + "last=1", "field");
    assertEquals(999, atLimit.getParameterValues("a").length);
    assertEquals("1", atLimit.getParameter("last"));
    HttpServletRequest overLimit = error("a=1&".repeat(1_000) + "last=1", "field");
    assertEquals(1_000, overLimit.getParameterValues("a").length);
    assertNull(overLimit.getParameter("last"));
  }

  @Test
  void errorPageWithQuery_limitIsShared() {
    HttpServletRequest req = forwarded("extra=1", "task=1&".repeat(1_000));
    assertEquals("1", req.getParameter("extra"));
    assertEquals(999, req.getParameterValues("task").length);
  }

  @Test
  void noQueryString_hasNoParameters() {
    assertTrue(error(null, "field").getParameterMap().isEmpty());
    assertTrue(error("", "field").getParameterMap().isEmpty());
  }

  @Test
  void errorPageWithQuery_originalValuesFollow() {
    HttpServletRequest req = forwarded("extra=1&task=9", "task=1&task=2");
    assertEquals(List.of("extra", "task"), Collections.list(req.getParameterNames()));
    assertArrayEquals(new String[]{"9", "1", "2"}, req.getParameterValues("task"));
    assertEquals("9", req.getParameter("task"));
    assertEquals("extra=1&task=9", req.getQueryString());
  }

  @Test
  void errorPageWithoutQuery_originalValuesAreNotRepeated() {
    // The container keeps the original query string, and also sets it as the attribute
    HttpServletRequest req = forwarded("task=1&task=2", "task=1&task=2");
    assertArrayEquals(new String[]{"1", "2"}, req.getParameterValues("task"));
  }

  @Test
  void errorPageWithQuery_noOriginalQuery() {
    HttpServletRequest req = forwarded("extra=1", null);
    assertEquals(List.of("extra"), Collections.list(req.getParameterNames()));
    assertArrayEquals(new String[]{"1"}, req.getParameterValues("extra"));
  }

  /** Deliberate: see docs/decisions/0021-error-pages-see-only-the-query-string.md. */
  @Test
  void filterChangingOnlyParameters_isIgnored() {
    // The filter removed the first 'task' of the query string: the last value is from the form, but
    // nothing in the parameters tells so
    HttpServletRequest req = ErrorRequest.wrapIfError(failed("task=1&task=2&xsl-a=raw").method("POST")
        .parameter("task", "2", "form").parameter("xsl-a", "clean").parameter("field", "value").build());
    assertEquals(List.of("task", "xsl-a"), Collections.list(req.getParameterNames()));
    assertArrayEquals(new String[]{"1", "2"}, req.getParameterValues("task"));
    assertEquals("raw", req.getParameter("xsl-a"));
  }

  @Test
  void filterChangingQueryString_isApplied() {
    HttpServletRequest req = ErrorRequest.wrapIfError(new HttpServletRequestWrapper(
        failed("secret=x&xsl-a=raw").build()) {
      @Override
      public String getQueryString() {
        return "xsl-a=clean";
      }
    });
    assertEquals(List.of("xsl-a"), Collections.list(req.getParameterNames()));
    assertEquals("clean", req.getParameter("xsl-a"));
  }

  @ParameterizedTest
  @EnumSource(value = DispatcherType.class, names = {"REQUEST", "FORWARD", "ERROR"})
  void neverReadsParametersOfRequest(DispatcherType type) {
    HttpServletRequest req = ErrorRequest.wrapIfError(new HttpServletRequestWrapper(
        failed("task=1").dispatcherType(type).build()) {
      @Override
      public String getParameter(String name) {
        throw new AssertionError("The parameters must not be read");
      }

      @Override
      public Map<String, String[]> getParameterMap() {
        throw new AssertionError("The parameters must not be read");
      }

      @Override
      public Enumeration<String> getParameterNames() {
        throw new AssertionError("The parameters must not be read");
      }

      @Override
      public String[] getParameterValues(String name) {
        throw new AssertionError("The parameters must not be read");
      }
    });
    assertEquals("1", req.getParameter("task"));
    assertArrayEquals(new String[]{"1"}, req.getParameterValues("task"));
    assertEquals(List.of("task"), Collections.list(req.getParameterNames()));
    assertEquals(1, req.getParameterMap().size());
  }

  private static ServletTestSupport.RequestBuilder failed(String query) {
    return ServletTestSupport.request().query(query).attribute(RequestDispatcher.ERROR_STATUS_CODE, 404);
  }

  private static HttpServletRequest error(String query, String field) {
    return ErrorRequest.wrapIfError(ServletTestSupport.request().method("POST").query(query)
        .parameter(field, "value").attribute(RequestDispatcher.ERROR_STATUS_CODE, 404)
        .dispatcherType(DispatcherType.ERROR).build());
  }

  private static HttpServletRequest forwarded(String query, String original) {
    return ErrorRequest.wrapIfError(ServletTestSupport.request().method("POST").query(query)
        .attribute(RequestDispatcher.FORWARD_QUERY_STRING, original)
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 404)
        .dispatcherType(DispatcherType.ERROR).build());
  }

}
