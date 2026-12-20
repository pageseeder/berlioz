package org.pageseeder.berlioz.http;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import javax.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.pageseeder.berlioz.error.HttpException;

class QueryBodyParametersTest {

  @Test
  void testParseAll_notQueryMethod_returnsEmpty() {
    HttpServletRequest req = HttpTestSupport.request()
        .method("POST")
        .contentType("application/x-www-form-urlencoded")
        .body("q=hello")
        .build();
    assertTrue(QueryBodyParameters.parseAll(req).isEmpty());
  }

  @Test
  void testParseAll_wrongContentType_returnsEmpty() {
    HttpServletRequest req = HttpTestSupport.request()
        .method("QUERY")
        .contentType("application/json")
        .body("{\"q\":\"hello\"}")
        .build();
    assertTrue(QueryBodyParameters.parseAll(req).isEmpty());
  }

  @Test
  void testParseAll_noContentType_returnsEmpty() {
    HttpServletRequest req = HttpTestSupport.request()
        .method("QUERY")
        .body("q=hello")
        .build();
    assertTrue(QueryBodyParameters.parseAll(req).isEmpty());
  }

  @Test
  void testParseAll_parsesFormUrlEncodedBody() {
    HttpServletRequest req = HttpTestSupport.request()
        .method("QUERY")
        .contentType("application/x-www-form-urlencoded;charset=UTF-8")
        .body("q=hello+world&page=2")
        .build();

    Map<String, List<String>> params = QueryBodyParameters.parseAll(req);

    assertEquals(List.of("hello world"), params.get("q"));
    assertEquals(List.of("2"), params.get("page"));
  }

  @Test
  void testParseAll_repeatedBodyParameter_keepsValuesInOrder() {
    HttpServletRequest req = HttpTestSupport.request()
        .method("QUERY")
        .contentType("application/x-www-form-urlencoded")
        .body("q=first&q=last")
        .build();

    Map<String, List<String>> params = QueryBodyParameters.parseAll(req);

    assertEquals(List.of("first", "last"), params.get("q"));
    assertEquals(1, params.size());
  }

  @Test
  void testParse_returnsFirstValueOfEachParameter() {
    HttpServletRequest req = HttpTestSupport.request()
        .method("QUERY")
        .contentType("application/x-www-form-urlencoded")
        .body("q=first&page=2&q=last")
        .build();

    Map<String, String> params = QueryBodyParameters.parse(req);

    assertEquals(Map.of("q", "first", "page", "2"), params);
  }

  @Test
  void testParse_notQuery_returnsEmptyMap() {
    HttpServletRequest req = HttpTestSupport.request()
        .method("POST")
        .contentType("application/x-www-form-urlencoded")
        .body("q=hello")
        .build();

    assertTrue(QueryBodyParameters.parse(req).isEmpty());
  }

  @Test
  void testParseAll_engineAlreadyExposesBody_bodyIsNotParsed() {
    // Simulates a container with native QUERY support: getParameterMap() already contains a
    // parameter that the (empty) URL query string does not account for.
    HttpServletRequest req = HttpTestSupport.request()
        .method("QUERY")
        .contentType("application/x-www-form-urlencoded")
        .parameter("q", "already-exposed-by-container")
        .body("q=raw-body-should-be-ignored")
        .build();

    assertTrue(QueryBodyParameters.parseAll(req).isEmpty());
  }

  @Test
  void testParseAll_parameterMapMatchesQueryStringOnly_bodyIsStillParsed() {
    // getParameterMap() contains exactly what the URL query string alone would produce, so the
    // container has not parsed the body — Berlioz should still parse it itself.
    HttpServletRequest req = HttpTestSupport.request()
        .method("QUERY")
        .queryString("page=2")
        .parameter("page", "2")
        .contentType("application/x-www-form-urlencoded")
        .body("q=hello")
        .build();

    Map<String, List<String>> params = QueryBodyParameters.parseAll(req);

    assertEquals(List.of("hello"), params.get("q"));
  }

  @Test
  void testParseAll_repeatedQueryStringParameter_bodyIsStillParsed() {
    // A URL query string with a repeated key (e.g. "?tag=a&tag=b") legitimately produces a
    // multi-valued getParameterMap() entry with no body involved at all; that must not be
    // mistaken for the container having parsed the QUERY body.
    HttpServletRequest req = HttpTestSupport.request()
        .method("QUERY")
        .queryString("tag=a&tag=b")
        .parameter("tag", "a", "b")
        .contentType("application/x-www-form-urlencoded")
        .body("q=hello")
        .build();

    Map<String, List<String>> params = QueryBodyParameters.parseAll(req);

    assertEquals(List.of("hello"), params.get("q"));
  }

  @Test
  void testParseAll_containerUsesDifferentQueryValueEncoding_bodyIsStillParsed() {
    // The raw query is UTF-8 for "é", while the simulated container decoded the same bytes as
    // ISO-8859-1. A decoded-value comparison would mistake that difference for a body parameter.
    HttpServletRequest req = HttpTestSupport.request()
        .method("QUERY")
        .queryString("city=%C3%A9")
        .parameter("city", "Ã©")
        .contentType("application/x-www-form-urlencoded")
        .body("q=hello")
        .build();

    Map<String, List<String>> params = QueryBodyParameters.parseAll(req);

    assertEquals(List.of("hello"), params.get("q"));
  }

  @Test
  void testParseAll_containerUsesDifferentQueryNameEncoding_bodyIsStillParsed() {
    HttpServletRequest req = HttpTestSupport.request()
        .method("QUERY")
        .queryString("caf%C3%A9=value")
        .parameter("cafÃ©", "value")
        .contentType("application/x-www-form-urlencoded")
        .body("q=hello")
        .build();

    Map<String, List<String>> params = QueryBodyParameters.parseAll(req);

    assertEquals(List.of("hello"), params.get("q"));
  }

  @Test
  void testParseAll_engineAggregatesBodyWithSameNamedQueryParameter_bodyIsNotParsed() {
    HttpServletRequest req = HttpTestSupport.request()
        .method("QUERY")
        .queryString("q=query")
        .parameter("q", "query", "already-exposed-body")
        .contentType("application/x-www-form-urlencoded")
        .body("q=raw-body-should-be-ignored")
        .build();

    assertTrue(QueryBodyParameters.parseAll(req).isEmpty());
  }

  @Test
  void testParseAll_oversizedBody_throwsPayloadTooLarge() {
    String hugeValue = "x".repeat(2 * 1024 * 1024);
    HttpServletRequest req = HttpTestSupport.request()
        .method("QUERY")
        .contentType("application/x-www-form-urlencoded")
        .contentLength(-1)
        .body("q=" + hugeValue)
        .build();

    HttpException ex = assertThrows(HttpException.class, () -> QueryBodyParameters.parseAll(req));
    assertEquals(413, ex.getHttpCode());
  }

  @Test
  void testParseAll_declaredOversizedBody_rejectedBeforeReadingStream() {
    HttpTestSupport.RequestBuilder builder = HttpTestSupport.request()
        .method("QUERY")
        .contentType("application/x-www-form-urlencoded")
        .contentLength((long) Integer.MAX_VALUE + 1)
        .body("q=small");
    HttpServletRequest req = builder.build();

    HttpException ex = assertThrows(HttpException.class,
        () -> QueryBodyParameters.parseAll(req));

    assertEquals(413, ex.getHttpCode());
    assertFalse(builder.inputStreamAccessed());
  }

  @Test
  void testParseAll_maximumParameterOccurrences_succeeds() {
    HttpServletRequest req = HttpTestSupport.request()
        .method("QUERY")
        .contentType("application/x-www-form-urlencoded")
        .body(formParameters(1_000, false))
        .build();

    Map<String, List<String>> params = QueryBodyParameters.parseAll(req);

    assertEquals(1_000, params.size());
    assertEquals(List.of("999"), params.get("p999"));
  }

  @Test
  void testParseAll_tooManyDistinctParameters_throwsPayloadTooLarge() {
    HttpServletRequest req = HttpTestSupport.request()
        .method("QUERY")
        .contentType("application/x-www-form-urlencoded")
        .body(formParameters(1_001, false))
        .build();

    HttpException ex = assertThrows(HttpException.class, () -> QueryBodyParameters.parseAll(req));
    assertEquals(413, ex.getHttpCode());
  }

  @Test
  void testParseAll_tooManyRepeatedParameters_throwsPayloadTooLarge() {
    HttpServletRequest req = HttpTestSupport.request()
        .method("QUERY")
        .contentType("application/x-www-form-urlencoded")
        .body(formParameters(1_001, true))
        .build();

    HttpException ex = assertThrows(HttpException.class, () -> QueryBodyParameters.parseAll(req));
    assertEquals(413, ex.getHttpCode());
  }

  @Test
  void testParseAll_malformedExcessParameter_rejectedBeforeDecoding() {
    HttpServletRequest req = HttpTestSupport.request()
        .method("QUERY")
        .contentType("application/x-www-form-urlencoded")
        .body(formParameters(1_000, false) + "&bad=%")
        .build();

    HttpException ex = assertThrows(HttpException.class, () -> QueryBodyParameters.parseAll(req));
    assertEquals(413, ex.getHttpCode());
  }

  @ParameterizedTest(name = "{2}")
  @MethodSource("badRequestCases")
  void testParseAll_malformedInput_throwsBadRequest(String contentType, String body, String description) {
    HttpServletRequest req = HttpTestSupport.request()
        .method("QUERY")
        .contentType(contentType)
        .body(body)
        .build();

    HttpException ex = assertThrows(HttpException.class, () -> QueryBodyParameters.parseAll(req));
    assertEquals(400, ex.getHttpCode());
  }

  private static Stream<Arguments> badRequestCases() {
    return Stream.of(
        Arguments.of("application/x-www-form-urlencoded", "q=%2", "malformed percent escape"),
        Arguments.of("application/x-www-form-urlencoded;charset=ISO-8859-1", "q=hello", "declared non-UTF-8 charset"),
        Arguments.of("application/x-www-form-urlencoded;charset=not-a-real-charset", "q=hello", "unrecognised charset"),
        Arguments.of("application/x-www-form-urlencoded;charset=\"UTF-8", "q=hello", "malformed Content-Type"),
        Arguments.of("application/x-www-form-urlencoded;charset=UTF-8;CHARSET=UTF-8", "q=hello",
            "duplicate charset")
    );
  }

  @ParameterizedTest(name = "{1}")
  @MethodSource("utf8CharsetCases")
  void testParseAll_utf8CompatibleContentType_bodyIsParsed(String contentType, String description) {
    HttpServletRequest req = HttpTestSupport.request()
        .method("QUERY")
        .contentType(contentType)
        .body("q=hello")
        .build();

    Map<String, List<String>> params = QueryBodyParameters.parseAll(req);

    assertEquals(List.of("hello"), params.get("q"));
  }

  private static Stream<Arguments> utf8CharsetCases() {
    return Stream.of(
        Arguments.of("application/x-www-form-urlencoded;charset=utf8", "declared UTF-8 charset"),
        Arguments.of("application/x-www-form-urlencoded; charset = UTF-8", "charset with optional whitespace"),
        Arguments.of("application/x-www-form-urlencoded;note=\"charset=ISO-8859-1\"",
            "charset text in another parameter")
    );
  }

  @Test
  void testParseAll_malformedQueryString_throwsBadRequest() {
    HttpServletRequest req = HttpTestSupport.request()
        .method("QUERY")
        .queryString("page=%2")
        .contentType("application/x-www-form-urlencoded")
        .body("q=hello")
        .build();

    HttpException ex = assertThrows(HttpException.class, () -> QueryBodyParameters.parseAll(req));
    assertEquals(400, ex.getHttpCode());
  }

  private static String formParameters(int count, boolean repeatedName) {
    StringBuilder form = new StringBuilder(count * 10);
    for (int i = 0; i < count; i++) {
      if (i > 0) form.append('&');
      form.append(repeatedName ? "p" : "p" + i).append('=').append(i);
    }
    return form.toString();
  }
}
