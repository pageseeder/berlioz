package org.pageseeder.berlioz.servlet;

import org.junit.jupiter.api.Test;

import javax.servlet.DispatcherType;
import javax.servlet.RequestDispatcher;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletRequestWrapper;
import java.util.Collections;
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

  @Test
  void internalError_keepsChangesOfFilter() {
    // The filter removed 'secret' and changed 'xsl-a'
    HttpServletRequest req = ErrorRequest.wrapIfError(internal("secret=x&xsl-a=%3Cb%3E&task=1&task=2")
        .parameter("xsl-a", "b").parameter("task", "1", "2").build());
    assertEquals(List.of("xsl-a", "task"), Collections.list(req.getParameterNames()));
    assertNull(req.getParameter("secret"));
    assertNull(req.getParameterValues("secret"));
    assertEquals("b", req.getParameter("xsl-a"));
    assertArrayEquals(new String[]{"b"}, req.getParameterMap().get("xsl-a"));
    assertArrayEquals(new String[]{"1", "2"}, req.getParameterValues("task"));
  }

  @Test
  void internalError_keepsChangesOfFilterOverridingOnlyGetParameter() {
    HttpServletRequest req = ErrorRequest.wrapIfError(new HttpServletRequestWrapper(
        internal("xsl-a=raw").parameter("xsl-a", "raw").build()) {
      @Override
      public String getParameter(String name) {
        return "clean";
      }
    });
    assertEquals("clean", req.getParameter("xsl-a"));
    assertArrayEquals(new String[]{"clean"}, req.getParameterValues("xsl-a"));
    assertArrayEquals(new String[]{"clean"}, req.getParameterMap().get("xsl-a"));
    assertNull(req.getParameter("other"));
  }

  @Test
  void internalError_keepsChangesOfFilterOverridingOnlyGetParameterMap() {
    HttpServletRequest req = ErrorRequest.wrapIfError(new HttpServletRequestWrapper(
        internal("xsl-a=raw&removed=raw").parameter("xsl-a", "raw").parameter("removed", "raw").build()) {
      @Override
      public Map<String, String[]> getParameterMap() {
        return Map.of("xsl-a", new String[]{"clean"});
      }
    });
    assertEquals("clean", req.getParameter("xsl-a"));
    assertArrayEquals(new String[]{"clean"}, req.getParameterValues("xsl-a"));
    assertArrayEquals(new String[]{"clean"}, req.getParameterMap().get("xsl-a"));
    assertEquals(List.of("xsl-a"), Collections.list(req.getParameterNames()));
    assertNull(req.getParameter("removed"));
  }

  @Test
  void internalError_leavesOutParameterRemovedOnlyFromGetParameter() {
    HttpServletRequest req = ErrorRequest.wrapIfError(new HttpServletRequestWrapper(
        internal("xsl-a=raw").parameter("xsl-a", "raw").build()) {
      @Override
      public String getParameter(String name) {
        return null;
      }
    });
    assertNull(req.getParameter("xsl-a"));
    assertNull(req.getParameterValues("xsl-a"));
    assertTrue(req.getParameterMap().isEmpty());
  }

  @Test
  void internalError_leavesOutFormFields() {
    // As for a POST: the values of the form follow those of the query string
    HttpServletRequest req = ErrorRequest.wrapIfError(internal("task=1").method("POST")
        .parameter("task", "1", "form").parameter("field", "value").build());
    assertEquals(List.of("task"), Collections.list(req.getParameterNames()));
    assertArrayEquals(new String[]{"1"}, req.getParameterValues("task"));
    assertNull(req.getParameter("field"));
  }

  @Test
  void internalError_unreadableParameters_hasNoParameters() {
    HttpServletRequest req = ErrorRequest.wrapIfError(new HttpServletRequestWrapper(internal("task=1").build()) {
      @Override
      public Map<String, String[]> getParameterMap() {
        throw new IllegalStateException("Form too large");
      }
    });
    assertTrue(req.getParameterMap().isEmpty());
    assertNull(req.getParameter("task"));
  }

  @Test
  void containerError_doesNotReadParameters() {
    HttpServletRequest req = ErrorRequest.wrapIfError(new HttpServletRequestWrapper(
        internal("task=1").dispatcherType(DispatcherType.ERROR).build()) {
      @Override
      public Map<String, String[]> getParameterMap() {
        throw new AssertionError("The parameters must not be read");
      }

      @Override
      public String getParameter(String name) {
        throw new AssertionError("The parameters must not be read");
      }
    });
    assertEquals("1", req.getParameter("task"));
  }

  private static ServletTestSupport.RequestBuilder internal(String query) {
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
