package org.pageseeder.berlioz.servlet;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.pageseeder.berlioz.BerliozErrorID;
import org.pageseeder.berlioz.BerliozException;
import org.pageseeder.berlioz.content.BerliozGenerator;
import org.pageseeder.berlioz.content.MatchingService;
import org.pageseeder.berlioz.content.Parameter;
import org.pageseeder.berlioz.content.Service;
import org.pageseeder.berlioz.content.ServiceTestHelper;
import org.pageseeder.berlioz.content.ServiceTestHelper.EqualGenerator;
import org.pageseeder.berlioz.error.InvalidParameterException;
import org.pageseeder.berlioz.error.UpstreamException;
import org.pageseeder.berlioz.content.Response;
import org.pageseeder.berlioz.furi.URIPattern;
import org.pageseeder.berlioz.furi.URIResolver;
import org.pageseeder.berlioz.generator.NoContent;

import java.io.File;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class GeneratorDispatchTest {

  // FRAMEWORK_HEADERS ----------------------------------------------------------------------------

  @Test
  void frameworkHeaders_containsKnownHeaders() {
    assertTrue(GeneratorDispatch.FRAMEWORK_HEADERS.contains("Location"));
    assertTrue(GeneratorDispatch.FRAMEWORK_HEADERS.contains("ETag"));
    assertTrue(GeneratorDispatch.FRAMEWORK_HEADERS.contains("Cache-Control"));
    assertTrue(GeneratorDispatch.FRAMEWORK_HEADERS.contains("Set-Cookie"));
    assertTrue(GeneratorDispatch.FRAMEWORK_HEADERS.contains("Date"));
    assertTrue(GeneratorDispatch.FRAMEWORK_HEADERS.contains("Content-Length"));
  }

  @Test
  void frameworkHeaders_isCaseInsensitive() {
    assertTrue(GeneratorDispatch.FRAMEWORK_HEADERS.contains("location"));
    assertTrue(GeneratorDispatch.FRAMEWORK_HEADERS.contains("ETAG"));
    assertTrue(GeneratorDispatch.FRAMEWORK_HEADERS.contains("cache-control"));
  }

  @Test
  void frameworkHeaders_doesNotContainCustomHeader() {
    assertFalse(GeneratorDispatch.FRAMEWORK_HEADERS.contains("X-Custom-Header"));
    assertFalse(GeneratorDispatch.FRAMEWORK_HEADERS.contains("Content-Type"));
  }

  // configure ------------------------------------------------------------------------------------

  @ParameterizedTest
  @ValueSource(ints = {0, 1})
  void configure_keepsUriBindingsAndGeneratorOverridesSeparate(int configuredIndex) {
    Service service = ServiceTestHelper.buildWithParametersOn("books", List.of(new EqualGenerator(), new EqualGenerator()),
        configuredIndex, new Parameter("id", "display"), new Parameter("original", "{id}"));
    URIPattern pattern = new URIPattern("/books/{id}");
    MatchingService match = new MatchingService(service, pattern, new URIResolver("/books/42").resolve(pattern));
    CoreHttpRequest core = new CoreHttpRequest(
        ServletTestSupport.request().parameter("id", "7").parameter("tag", "history", "science").build(),
        ServletTestSupport.response().build(), new HttpEnvironment(new File("."), new File("."), "no-cache"));

    List<HttpContentRequest> requests = GeneratorDispatch.configure(core, match);
    HttpContentRequest ordinary = requests.get(1 - configuredIndex);
    HttpContentRequest overridden = requests.get(configuredIndex);
    assertEquals(configuredIndex, overridden.order());
    assertEquals("42", ordinary.getParameter("id"));
    assertEquals(List.of("42"), ordinary.parameterValues("id"));
    assertNull(ordinary.getParameter("original"));
    assertEquals("display", overridden.getParameter("id"));
    assertEquals(List.of("display"), overridden.parameterValues("id"));
    assertEquals("42", overridden.getParameter("original"));
    for (HttpContentRequest request : requests) {
      assertEquals("history", request.getParameter("tag"));
      assertEquals(List.of("history", "science"), request.parameterValues("tag"));
    }
    assertEquals(Set.of("id"), match.result().names());
    assertEquals("42", match.result().get("id"));
    assertEquals("7", core.request().getParameter("id"));
    assertNull(core.request().getParameter("original"));
    assertArrayEquals(new String[]{"history", "science"}, core.request().getParameterValues("tag"));
  }

  @Test
  void configure_configuredParameter_replacesValuesAndKeepsOthers() {
    Service service = ServiceTestHelper.buildWithParameters("tasks", new NoContent(),
        new Parameter("alpha", "configured"), new Parameter("added", "{zeta}"));
    URIPattern pattern = new URIPattern("/tasks");
    MatchingService match = new MatchingService(service, pattern, new URIResolver("/tasks").resolve(pattern));
    CoreHttpRequest core = new CoreHttpRequest(
        ServletTestSupport.request().parameter("zeta", "1", "2").parameter("alpha", "3", "4").parameter("mid", "5").build(),
        ServletTestSupport.response().build(), new HttpEnvironment(new File("."), new File("."), "no-cache"));

    HttpContentRequest request = GeneratorDispatch.configure(core, match).get(0);

    assertEquals(Set.of("zeta", "alpha", "mid", "added"), Set.copyOf(request.parameterNames()));
    assertEquals(List.of("1", "2"), request.parameterValues("zeta"));
    assertEquals(List.of("configured"), request.parameterValues("alpha"));
    assertEquals(List.of("1"), request.parameterValues("added"));
  }

  // toBerliozException ---------------------------------------------------------------------------

  @Test
  void toBerliozException_berliozExceptionPassThrough() {
    BerliozException original = new BerliozException("test", BerliozErrorID.GENERATOR_ERROR_UNFORCED);
    BerliozException result = GeneratorDispatch.toBerliozException(original);
    assertSame(original, result);
  }

  @Test
  void toBerliozException_berliozExceptionWithNullId_assignsDefault() {
    BerliozException original = new BerliozException("test", (BerliozErrorID) null);
    BerliozException result = GeneratorDispatch.toBerliozException(original);
    assertSame(original, result);
    assertEquals(BerliozErrorID.GENERATOR_ERROR_UNFORCED, result.id());
  }

  @Test
  void toBerliozException_invalidParameterException_wrapsWithCorrectId() {
    InvalidParameterException ipe = InvalidParameterException.required("myParam");
    BerliozException result = GeneratorDispatch.toBerliozException(ipe);
    assertNotNull(result);
    assertEquals(BerliozErrorID.INVALID_PARAMETER, result.id());
    assertTrue(result.getMessage().contains("myParam"));
    assertSame(ipe, result.getCause());
  }

  @Test
  void toBerliozException_upstreamException_wrapsWithUpstreamErrorId() {
    UpstreamException ue = new UpstreamException("connection refused");
    BerliozException result = GeneratorDispatch.toBerliozException(ue);
    assertNotNull(result);
    assertEquals(BerliozErrorID.UPSTREAM_ERROR, result.id());
    assertSame(ue, result.getCause());
    assertTrue(result.getMessage().contains("connection refused"));
  }

  @Test
  void toBerliozException_upstreamExceptionWithService_includesServiceName() {
    UpstreamException ue = new UpstreamException("timeout", "search-api");
    BerliozException result = GeneratorDispatch.toBerliozException(ue);
    assertNotNull(result);
    assertEquals(BerliozErrorID.UPSTREAM_ERROR, result.id());
    assertTrue(result.getMessage().contains("search-api"));
  }

  @Test
  void toBerliozException_genericException_wrapsWithUncheckedId() {
    RuntimeException ex = new RuntimeException("boom");
    BerliozException result = GeneratorDispatch.toBerliozException(ex);
    assertNotNull(result);
    assertEquals(BerliozErrorID.GENERATOR_ERROR_UNCHECKED, result.id());
    assertSame(ex, result.getCause());
  }

  // accumulateHeaders ----------------------------------------------------------------------------

  @Test
  void accumulateHeaders_nonFrameworkHeader_isAdded() {
    BerliozGenerator generator = new NoContent();
    Response response = Response.ok().header("X-Custom", "value");
    Map<String, String> target = new HashMap<>();

    GeneratorDispatch.accumulateHeaders(generator, response, target);

    assertEquals("value", target.get("X-Custom"));
  }

  @Test
  void accumulateHeaders_frameworkHeader_isDropped() {
    BerliozGenerator generator = new NoContent();
    Response response = Response.ok().header("Location", "/somewhere");
    Map<String, String> target = new HashMap<>();

    GeneratorDispatch.accumulateHeaders(generator, response, target);

    assertFalse(target.containsKey("Location"));
  }

  @Test
  void accumulateHeaders_frameworkHeaderCaseInsensitive_isDropped() {
    BerliozGenerator generator = new NoContent();
    Response response = Response.ok().header("cache-control", "no-cache");
    Map<String, String> target = new HashMap<>();

    GeneratorDispatch.accumulateHeaders(generator, response, target);

    assertFalse(target.containsKey("cache-control"));
  }

  @Test
  void accumulateHeaders_emptyResponse_targetUnchanged() {
    BerliozGenerator generator = new NoContent();
    Response response = Response.ok();
    Map<String, String> target = new HashMap<>();

    GeneratorDispatch.accumulateHeaders(generator, response, target);

    assertTrue(target.isEmpty());
  }

  @Test
  void accumulateHeaders_mixedHeaders_onlyCustomHeadersAdded() {
    BerliozGenerator generator = new NoContent();
    Response response = Response.ok()
        .header("X-App-Version", "1.0")
        .header("ETag", "abc123")
        .header("X-Request-Id", "xyz");
    Map<String, String> target = new HashMap<>();

    GeneratorDispatch.accumulateHeaders(generator, response, target);

    assertEquals("1.0", target.get("X-App-Version"));
    assertEquals("xyz", target.get("X-Request-Id"));
    assertFalse(target.containsKey("ETag"));
  }
}
