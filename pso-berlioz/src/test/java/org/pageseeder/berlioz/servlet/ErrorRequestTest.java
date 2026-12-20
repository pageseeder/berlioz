package org.pageseeder.berlioz.servlet;

import org.junit.jupiter.api.Test;

import javax.servlet.RequestDispatcher;
import javax.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.List;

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

  private static HttpServletRequest error(String query, String field) {
    return ErrorRequest.wrapIfError(ServletTestSupport.request().method("POST").query(query)
        .parameter(field, "value").attribute(RequestDispatcher.ERROR_STATUS_CODE, 404).build());
  }

  private static HttpServletRequest forwarded(String query, String original) {
    return ErrorRequest.wrapIfError(ServletTestSupport.request().method("POST").query(query)
        .attribute(RequestDispatcher.FORWARD_QUERY_STRING, original)
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 404).build());
  }

}
