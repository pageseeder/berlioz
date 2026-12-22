package org.pageseeder.berlioz.servlet;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import javax.servlet.RequestDispatcher;
import javax.servlet.ServletConfig;
import javax.servlet.ServletContext;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletRequestWrapper;
import javax.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.pageseeder.berlioz.GlobalSettings;
import org.pageseeder.berlioz.content.ServiceLoader;
import org.pageseeder.berlioz.http.HttpHeaders;
import org.pageseeder.berlioz.http.HttpMethod;
import org.pageseeder.berlioz.security.ControlAuthorization;
import org.pageseeder.berlioz.xslt.XsltTransformException;
import org.pageseeder.berlioz.content.JsonGenerator;
import org.pageseeder.berlioz.content.Request;
import org.pageseeder.berlioz.content.Response;
import org.pageseeder.berlioz.content.XmlGenerator;
import org.pageseeder.berlioz.error.HttpException;
import org.pageseeder.berlioz.error.InvalidParameterException;
import org.pageseeder.berlioz.error.ProblemDetails;
import org.pageseeder.berlioz.json.JsonWriter;
import org.pageseeder.berlioz.xml.XmlWriter;
import org.pageseeder.berlioz.servlet.fixtures.CacheableXmlGenerator;
import org.pageseeder.berlioz.servlet.fixtures.DirectJsonGenerator;
import org.pageseeder.berlioz.servlet.fixtures.EchoXmlGenerator;
import org.pageseeder.berlioz.servlet.fixtures.FailingEtagXmlGenerator;
import org.pageseeder.berlioz.servlet.fixtures.NextRedirectXmlGenerator;
import org.pageseeder.berlioz.servlet.fixtures.NotFoundJsonGenerator;
import org.pageseeder.berlioz.servlet.fixtures.NotImplementedJsonGenerator;
import org.pageseeder.berlioz.servlet.fixtures.ParameterEchoXmlGenerator;
import org.pageseeder.berlioz.servlet.fixtures.RedirectXmlGenerator;
import org.pageseeder.berlioz.servlet.fixtures.RetryAfterJsonGenerator;

import static org.junit.jupiter.api.Assertions.*;

class BerliozServletTest {

  private static final String ECHO_XML = EchoXmlGenerator.class.getName();
  private static final String CACHEABLE_XML = CacheableXmlGenerator.class.getName();
  private static final String FAILING_ETAG_XML = FailingEtagXmlGenerator.class.getName();
  private static final String RETRY_AFTER_JSON = RetryAfterJsonGenerator.class.getName();
  private static final String REDIRECT_XML = RedirectXmlGenerator.class.getName();
  private static final String DIRECT_JSON = DirectJsonGenerator.class.getName();
  private static final String PARAMETER_ECHO_XML = ParameterEchoXmlGenerator.class.getName();

  @TempDir
  Path temp;

  private Path webRoot;
  private Path webInf;
  private BerliozServlet servlet;

  @BeforeEach
  void setup() throws IOException {
    ServletTestSupport.clearMappingFilters();
    this.webRoot = this.temp.resolve("webapp");
    this.webInf = this.webRoot.resolve("WEB-INF");
    Files.createDirectories(this.webInf.resolve("config"));
    writeConfig();
    ServiceLoader.getInstance().clear();
    GlobalSettings.setup(this.webInf.toFile());
  }

  @AfterEach
  void cleanup() {
    if (this.servlet != null) {
      this.servlet.destroy();
      this.servlet = null;
    }
    ServiceLoader.getInstance().clear();
    XsltTransformer.clearAllCache();
  }

  @Test
  void failedReloadKeepsServingGetAndOptionsAndCanRecover() throws Exception {
    writeServices(service("hello", "get", "/hello", "handler", ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    ServletTestSupport.ResponseRecorder initial = ServletTestSupport.response();
    this.servlet.doGet(request("GET", "/hello.xml"), initial.build());
    assertEquals(200, initial.status);

    writeServices("<service-config>");
    ServiceLoader.getInstance().requestReload();
    ServletTestSupport.ResponseRecorder retained = ServletTestSupport.response();
    this.servlet.doGet(request("GET", "/hello.xml"), retained.build());
    assertEquals(200, retained.status);
    assertTrue(retained.content().contains("hello"));
    assertEquals("reload-failed", ServiceLoader.getInstance().getLoadStatus());
    ServletTestSupport.ResponseRecorder options = ServletTestSupport.response();
    this.servlet.doOptions(request("OPTIONS", "/hello.xml"), options.build());
    assertEquals(200, options.status);
    assertTrue(options.header(HttpHeaders.ALLOW).contains("GET"));

    writeServices(service("recovered", "get", "/recovered", "handler", ECHO_XML));
    ServiceLoader.getInstance().requestReload();
    ServletTestSupport.ResponseRecorder recovered = ServletTestSupport.response();
    this.servlet.doGet(request("GET", "/recovered.xml"), recovered.build());
    assertEquals(200, recovered.status);
    assertEquals("ready", ServiceLoader.getInstance().getLoadStatus());
    assertNull(ServiceLoader.getInstance().getDefaultRegistry().get("/hello", HttpMethod.GET));
  }

  @Test
  void malformedStartupReturnsServiceUnavailable() throws Exception {
    writeServices("<service-config>");
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    ServletTestSupport.ResponseRecorder response = ServletTestSupport.response();
    this.servlet.doGet(request("GET", "/hello.xml"), response.build());
    assertEquals(503, response.status);
    assertEquals("startup-failed", ServiceLoader.getInstance().getLoadStatus());
  }

  @Test
  void doGet_matchingXmlServiceTransformsContent() throws Exception {
    writeServices(service("hello", "get", "/hello", "generator", ECHO_XML));
    writeStylesheet();
    initServlet(Map.of("stylesheet", "transform.xsl", "content-type", "text/html;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request("GET", "/hello.html"), recorder.build());

    assertEquals(200, recorder.status);
    assertEquals("text/plain;charset=UTF-8", recorder.contentType);
    assertTrue(recorder.content().contains("transformed:hello"), recorder.content());
  }

  @Test
  void doGet_directXmlServiceBypassesEnvelopeAndStylesheet() throws Exception {
    writeServices(service("direct", "get", "/direct", "handler", ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request("GET", "/direct.xml"), recorder.build());

    assertEquals(200, recorder.status);
    assertEquals("application/xml;charset=UTF-8", recorder.contentType);
    assertTrue(recorder.content().contains("<message path=\"/direct\">hello</message>"), recorder.content());
    assertFalse(recorder.content().contains("<root"), recorder.content());
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void doPost_getOnlyPathRespectsDeprecatedFallback(boolean enabled) throws Exception {
    writeConfig(false, true, enabled);
    GlobalSettings.setup(this.webInf.toFile());
    writeServices(service("books", "get", "/books/{id}", "handler", ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doPost(request("POST", "/books/42.xml"), recorder.build());

    if (enabled) {
      assertEquals(HttpServletResponse.SC_OK, recorder.status);
      assertTrue(recorder.content().contains("path=\"/books/42\""), recorder.content());
    } else {
      assertEquals(HttpServletResponse.SC_METHOD_NOT_ALLOWED, recorder.status);
      assertTrue(recorder.header(HttpHeaders.ALLOW).contains("GET"));
    }
  }

  @Test
  void doHead_matchingServiceSetsLengthWithoutBody() throws Exception {
    writeServices(service("head", "get", "/head", "handler", ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doHead(request("HEAD", "/head.xml"), recorder.build());

    assertEquals(200, recorder.status);
    assertEquals("", recorder.content());
    assertNotNull(recorder.header(HttpHeaders.CONTENT_LENGTH));
    assertTrue(Integer.parseInt(recorder.header(HttpHeaders.CONTENT_LENGTH)) > 0);
  }

  @Test
  void doOptions_firstRequestReturnsAllowHeader() throws Exception {
    writeServices(String.join("\n",
        serviceConfigStart(),
        "  <services group=\"default\">",
        serviceElement("options-get", "get", "/options", "generator", ECHO_XML),
        serviceElement("options-post", "post", "/options", "generator", ECHO_XML),
        "  </services>",
        "</service-config>"));
    initServlet(Collections.emptyMap());
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doOptions(request("OPTIONS", "/options.xml"), recorder.build());

    String allow = recorder.header(HttpHeaders.ALLOW);
    assertNotNull(allow);
    assertTrue(allow.contains("GET"), allow);
    assertTrue(allow.contains("HEAD"), allow);
    assertTrue(allow.contains("POST"), allow);
  }

  @Test
  void requiresControl_unauthorizedGetSendsNotFoundWithoutGenerating() throws Exception {
    writeServices(service("hello", "get", "/hello", "generator", ECHO_XML));
    initServlet(Map.of("requires-control", "true", "content-type", "application/xml;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request("GET", "/hello.src"), recorder.build());

    assertEquals(404, recorder.status);
    assertEquals("Resource not found", recorder.errorMessage);
    assertFalse(recorder.content().contains("hello"), recorder.content());
  }

  @Test
  void requiresControl_unauthorizedOptionsSendsNotFoundWithoutAllowHeader() throws Exception {
    writeServices(service("hello", "get", "/hello", "generator", ECHO_XML));
    initServlet(Map.of("requires-control", "true"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doOptions(request("OPTIONS", "/hello.src"), recorder.build());

    assertEquals(404, recorder.status);
    assertNull(recorder.header(HttpHeaders.ALLOW));
  }

  @Test
  void requiresControl_delegatedAuthorizationServesContent() throws Exception {
    writeServices(service("hello", "get", "/hello", "generator", ECHO_XML));
    initServlet(Map.of("requires-control", "true", "content-type", "application/xml;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();
    HttpServletRequest req = request("GET", "/hello.src");
    req.setAttribute(ControlAuthorization.CONTROL_AUTHORIZED_ATTRIBUTE, Boolean.TRUE);

    this.servlet.doGet(req, recorder.build());

    assertEquals(200, recorder.status);
    assertTrue(recorder.content().contains("hello"), recorder.content());
  }

  @Test
  void requiresControl_controlKeyServesContent() throws Exception {
    Files.write(this.webInf.resolve("config").resolve("config.xml"), String.join("\n",
        "<?xml version=\"1.0\"?>",
        "<global>",
        "  <berlioz>",
        "    <control key=\"s3cr3t\"/>",
        "    <http compression=\"false\"/>",
        "  </berlioz>",
        "</global>").getBytes(StandardCharsets.UTF_8));
    GlobalSettings.setup(this.webInf.toFile());
    writeServices(service("hello", "get", "/hello", "generator", ECHO_XML));
    initServlet(Map.of("requires-control", "true", "content-type", "application/xml;charset=utf-8"));

    ServletTestSupport.ResponseRecorder denied = ServletTestSupport.response();
    this.servlet.doGet(request("GET", "/hello.src", Map.of("Authorization", "Berlioz wrong")), denied.build());
    assertEquals(404, denied.status);

    ServletTestSupport.ResponseRecorder allowed = ServletTestSupport.response();
    this.servlet.doGet(request("GET", "/hello.src", Map.of("Authorization", "Berlioz s3cr3t")), allowed.build());
    assertEquals(200, allowed.status);
    assertTrue(allowed.content().contains("hello"), allowed.content());
  }

  @Test
  void reload_servicesScopeReloadsServicesAndReportsScopes() throws Exception {
    writeServices(service("hello", "get", "/hello", "generator", ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    this.servlet.doGet(request("GET", "/hello.xml"), ServletTestSupport.response().build());
    writeServices(service("recovered", "get", "/recovered", "generator", ECHO_XML));

    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();
    this.servlet.doGet(controlRequest("/recovered.xml", true, Map.of("berlioz-reload", "services")), recorder.build());

    assertEquals(200, recorder.status);
    assertEquals("services", recorder.header(ReloadScope.HEADER));
  }

  @Test
  void reload_unknownScopeAppliesNothing() throws Exception {
    writeServices(service("hello", "get", "/hello", "generator", ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    this.servlet.doGet(request("GET", "/hello.xml"), ServletTestSupport.response().build());
    writeServices(service("recovered", "get", "/recovered", "generator", ECHO_XML));

    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();
    this.servlet.doGet(controlRequest("/recovered.xml", true, Map.of("berlioz-reload", "services,bogus")), recorder.build());

    assertEquals(404, recorder.status);
    assertNull(recorder.header(ReloadScope.HEADER));
  }

  @Test
  void reload_unauthorizedRequestIsIgnored() throws Exception {
    writeServices(service("hello", "get", "/hello", "generator", ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    this.servlet.doGet(request("GET", "/hello.xml"), ServletTestSupport.response().build());
    writeServices(service("recovered", "get", "/recovered", "generator", ECHO_XML));

    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();
    this.servlet.doGet(controlRequest("/recovered.xml", false, Map.of("berlioz-reload", "true")), recorder.build());

    assertEquals(404, recorder.status);
    assertNull(recorder.header(ReloadScope.HEADER));
  }

  @Test
  void reload_deprecatedAliasReloadsItsScope() throws Exception {
    writeServices(service("hello", "get", "/hello", "generator", ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    this.servlet.doGet(request("GET", "/hello.xml"), ServletTestSupport.response().build());
    writeServices(service("recovered", "get", "/recovered", "generator", ECHO_XML));

    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();
    this.servlet.doGet(controlRequest("/recovered.xml", true, Map.of("reload-services", "true")), recorder.build());

    assertEquals(200, recorder.status);
    assertEquals("services", recorder.header(ReloadScope.HEADER));
  }

  @Test
  void reload_trueWithoutFiltersReportsOnlyServletScopes() throws Exception {
    writeServices(service("hello", "get", "/hello", "generator", ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));

    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();
    this.servlet.doGet(controlRequest("/hello.xml", true, Map.of("berlioz-reload", "true")), recorder.build());

    assertEquals(200, recorder.status);
    assertEquals("config, services, xslt, etags", recorder.header(ReloadScope.HEADER));
  }

  @Test
  void reload_trueAccumulatesFilterAndServletScopes() throws Exception {
    writeServices(service("hello", "get", "/hello", "generator", ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    Files.writeString(this.webInf.resolve("redirect.xml"), "<redirect-mapping/>");
    Files.writeString(this.webInf.resolve("relocation.xml"), "<relocation-mapping/>");
    RedirectFilter redirects = new RedirectFilter();
    redirects.init(ServletTestSupport.filterConfig(this.webRoot.toString(), Map.of("config", "redirect.xml")));
    RelocationFilter relocations = new RelocationFilter();
    relocations.init(ServletTestSupport.filterConfig(this.webRoot.toString(), Map.of("config", "relocation.xml")));
    HttpServletRequest req = controlRequest("/hello.xml", true, Map.of("berlioz-reload", "true"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();
    HttpServletResponse res = recorder.build();

    redirects.doHTTPFilter(req, res, (r, s) ->
        relocations.doHTTPFilter(req, res, (forwardedRequest, forwardedResponse) -> this.servlet.doGet(req, res)));

    assertEquals(200, recorder.status);
    assertEquals("config, services, xslt, etags, redirects", recorder.header(ReloadScope.HEADER));
  }

  @Test
  void doGet_unknownPathSendsNotFound() throws Exception {
    writeServices(service("known", "get", "/known", "generator", ECHO_XML));
    initServlet(Collections.emptyMap());
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request("GET", "/missing.xml"), recorder.build());

    assertEquals(404, recorder.status);
    assertEquals("Resource not found", recorder.errorMessage);
  }

  @Test
  void doPut_getOnlyPathSendsMethodNotAllowed() throws Exception {
    writeServices(service("get-only", "get", "/get-only", "generator", ECHO_XML));
    initServlet(Collections.emptyMap());
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doPut(request("PUT", "/get-only.xml"), recorder.build());

    assertEquals(405, recorder.status);
    assertTrue(recorder.header(HttpHeaders.ALLOW).contains("GET"));
    assertTrue(recorder.header(HttpHeaders.ALLOW).contains("HEAD"));
  }

  @Test
  void service_unknownMethodSendsNotImplemented() throws Exception {
    writeServices(service("known", "get", "/known", "generator", ECHO_XML));
    initServlet(Collections.emptyMap());
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.service(request("PROPFIND", "/known.xml"), recorder.build());

    assertEquals(501, recorder.status);
    assertEquals("Unsupported HTTP method", recorder.errorMessage);
  }

  @Test
  void service_unknownMethodIsLoggedAsWarningWithMethodAndPath_sentToContainer() throws Exception {
    assertUnknownMethodLogged(false, "application/xml;charset=utf-8", null, "/known.xml",
        "Berlioz sending error to Web container");
  }

  @Test
  void service_unknownMethodIsLoggedAsWarningWithMethodAndPath_problemJson() throws Exception {
    assertUnknownMethodLogged(true, "application/json;charset=utf-8", null, "/known.json",
        "Berlioz sending problem JSON");
  }

  @Test
  void service_unknownMethodIsLoggedAsWarningWithMethodAndPath_errorHandler() throws Exception {
    RequestDispatcher handler = new RequestDispatcher() {
      @Override
      public void forward(ServletRequest request, ServletResponse response) {
        // the error page is not rendered by this test
      }
      @Override
      public void include(ServletRequest request, ServletResponse response) {
        // not used by this test
      }
    };
    assertUnknownMethodLogged(true, "application/xml;charset=utf-8", handler, "/known.xml",
        "Berlioz forwarding error");
  }

  @Test
  void service_unknownMethodIsLoggedAsWarningWithMethodAndPath_internal() throws Exception {
    assertUnknownMethodLogged(true, "application/xml;charset=utf-8", null, "/known.xml",
        "Berlioz handling error");
  }

  @Test
  void doPut_methodNotAllowedIsLoggedAsWarningWithMethodAndPath() throws Exception {
    writeServices(service("get-only", "get", "/get-only", "generator", ECHO_XML));
    initServlet(Collections.emptyMap());
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();
    HttpServletRequest req = ServletTestSupport.request().method("PUT")
        .servletPath("/get-only.xml").uri("/get-only.xml").query("token=secret").build();

    String log = captureStderr(() -> this.servlet.doPut(req, recorder.build()));

    assertEquals(405, recorder.status);
    String line = logLine(log, "[405]");
    assertTrue(line.contains(" WARN "), line);
    assertTrue(line.contains("(PUT /get-only.xml) [405]"), line);
    assertFalse(line.contains("secret"), "The query string must not be logged: " + line);
  }

  @Test
  void doGet_notImplementedFromGeneratorIsStillLoggedAsError() throws Exception {
    writeServices(service("not-implemented", "get", "/not-implemented", "handler",
        NotImplementedJsonGenerator.class.getName()));
    initServlet(Map.of("content-type", "application/json;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    String log = captureStderr(() -> this.servlet.doGet(request("GET", "/not-implemented.json"), recorder.build()));

    assertEquals(501, recorder.status);
    String line = logLine(log, "[501]");
    assertTrue(line.contains(" ERROR "), line);
    assertFalse(line.contains("/not-implemented.json"), line);
    assertTrue(log.contains("\tat "), "A server error is logged with its stack trace:\n" + log);
    String handling = logLine(log, GeneratorOutcome.class, "thrown by " + NotImplementedJsonGenerator.class.getName());
    assertTrue(handling.contains(" WARN "), handling);
  }

  @Test
  void doGet_clientErrorFromGeneratorIsLoggedAsInfoWithoutStackTrace() throws Exception {
    writeServices(service("not-found", "get", "/not-found", "handler", NotFoundJsonGenerator.class.getName()));
    initServlet(Map.of("content-type", "application/json;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    String log = captureStderr(() -> this.servlet.doGet(request("GET", "/not-found.json"), recorder.build()));

    assertEquals(404, recorder.status);
    String line = logLine(log, "[404]");
    assertTrue(line.contains(" INFO "), line);
    assertTrue(line.contains("(GET /not-found.json) [404]"), line);
    String handling = logLine(log, GeneratorOutcome.class, "thrown by " + NotFoundJsonGenerator.class.getName());
    assertTrue(handling.contains(" INFO "), handling);
    assertTrue(handling.contains("[404]"), handling);
    assertFalse(log.contains(" WARN "), log);
    assertFalse(log.contains("\tat "), "The stack trace of a client error is only logged at DEBUG:\n" + log);
  }

  @Test
  void doGet_unknownPathIsLoggedAsInfoWithMethodAndPath() throws Exception {
    writeServices(service("known", "get", "/known", "generator", ECHO_XML));
    initServlet(Collections.emptyMap());
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    String log = captureStderr(() -> this.servlet.doGet(request("GET", "/missing.xml"), recorder.build()));

    assertEquals(404, recorder.status);
    String line = logLine(log, "[404]");
    assertTrue(line.contains(" INFO "), line);
    assertTrue(line.contains("Resource not found (GET /missing.xml) [404]"), line);
  }

  @Test
  void query_withoutContentTypeIsLoggedAsInfo() throws Exception {
    writeServices(service("search", "query", "/search", "handler", ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    String log = captureStderr(() -> this.servlet.service(request("QUERY", "/search.xml"), recorder.build()));

    assertEquals(400, recorder.status);
    String line = logLine(log, "[400]");
    assertTrue(line.contains(" INFO "), line);
    assertTrue(line.contains("(QUERY /search.xml) [400]"), line);
  }

  @Test
  void requestLineForLog_escapesControlCharactersAndLimitsLength() {
    HttpServletRequest forged = ServletTestSupport.request().method("PROP\r\nFIND")
        .uri("/a\nERROR forged line\u0085.xml").build();
    assertEquals("PROP\\u000d\\u000aFIND /a\\u000aERROR forged\\u2028line\\u0085.xml",
        BerliozServlet.requestLineForLog(forged));

    HttpServletRequest longRequest = ServletTestSupport.request().method("M".repeat(40))
        .uri("/" + "p".repeat(300)).build();
    String line = BerliozServlet.requestLineForLog(longRequest);
    assertEquals("M".repeat(32) + "... /" + "p".repeat(255) + "...", line);
  }

  @Test
  void requestLineForLog_redactsSessionIdInPathParameters() {
    HttpServletRequest req = ServletTestSupport.request().method("GET")
        .uri("/missing.html;jsessionid=ABC123").build();
    assertEquals("GET /missing.html;[REDACTED]", BerliozServlet.requestLineForLog(req));
  }

  @Test
  void service_illegalArgumentDuringProcessingIsNotReportedAsUnsupportedMethod() throws Exception {
    writeServices(service("known", "get", "/known", "generator", ECHO_XML));
    initServlet(Collections.emptyMap());
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();
    IllegalArgumentException failure = new IllegalArgumentException("Thrown while processing");
    HttpServletRequest req = new HttpServletRequestWrapper(request("GET", "/known.xml")) {
      @Override
      public String getHeader(String name) {
        if (HttpHeaders.RANGE.equals(name)) throw failure;
        return super.getHeader(name);
      }
    };
    HttpServletResponse res = recorder.build();

    IllegalArgumentException thrown = assertThrows(IllegalArgumentException.class, () -> this.servlet.service(req, res));

    assertSame(failure, thrown, "The exception must reach the container with its cause");
    assertNotEquals(501, recorder.status);
    assertNull(recorder.errorMessage);
  }

  @Test
  void doPut_getOnlyPathKeepsAllowHeaderWhenBerliozHandlesErrors() throws Exception {
    writeConfig(true);
    GlobalSettings.setup(this.webInf.toFile());
    writeServices(service("get-only", "get", "/get-only", "generator", ECHO_XML));
    initServlet(Collections.emptyMap());
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doPut(request("PUT", "/get-only.xml"), recorder.build());

    assertEquals(405, recorder.status);
    assertNotNull(recorder.header(HttpHeaders.ALLOW), "The error page must keep the Allow header of a 405");
    assertTrue(recorder.header(HttpHeaders.ALLOW).contains("GET"));
  }

  @Test
  void reload_redirectsThroughServletReachesFilterNotOnPath() throws Exception {
    writeServices(service("hello", "get", "/hello", "generator", ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    Files.writeString(this.webInf.resolve("redirect.xml"),
        "<redirect-mapping><redirect from=\"/old\" to=\"/new\"/></redirect-mapping>");
    RedirectFilter redirects = new RedirectFilter();
    redirects.init(ServletTestSupport.filterConfig(this.webRoot.toString(), Map.of("config", "redirect.xml")));
    ServletTestSupport.ResponseRecorder before = ServletTestSupport.response();
    redirects.doHTTPFilter(controlRequest("/old", false, Map.of()), before.build(), (r, s) -> {});
    assertTrue(before.header(HttpHeaders.LOCATION).endsWith("/new"));
    Files.writeString(this.webInf.resolve("redirect.xml"),
        "<redirect-mapping><redirect from=\"/old\" to=\"/newer\"/></redirect-mapping>");

    // The reload request does not pass through the filter
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();
    this.servlet.doGet(controlRequest("/hello.xml", true, Map.of("berlioz-reload", "redirects")), recorder.build());
    assertEquals(200, recorder.status);
    assertEquals("redirects", recorder.header(ReloadScope.HEADER));

    ServletTestSupport.ResponseRecorder after = ServletTestSupport.response();
    redirects.doHTTPFilter(controlRequest("/old", false, Map.of()), after.build(), (r, s) -> {});
    assertTrue(after.header(HttpHeaders.LOCATION).endsWith("/newer"));
    redirects.destroy();
  }

  @Test
  void reload_errorDispatchDoesNotApplyControlAgain() throws Exception {
    writeConfig(false, true, false);
    GlobalSettings.setup(this.webInf.toFile());
    writeServices(service("error-503", "get", "/error/503", "handler", ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    this.servlet.doGet(request("GET", "/error/503.xml"), ServletTestSupport.response().build());
    writeServices(service("recovered", "get", "/recovered", "generator", ECHO_XML));
    Files.writeString(this.webInf.resolve("redirect.xml"), "<redirect-mapping/>");
    Files.writeString(this.webInf.resolve("relocation.xml"), "<relocation-mapping/>");
    RedirectFilter redirects = new RedirectFilter();
    redirects.init(ServletTestSupport.filterConfig(this.webRoot.toString(), Map.of("config", "redirect.xml")));
    RelocationFilter relocations = new RelocationFilter();
    relocations.init(ServletTestSupport.filterConfig(this.webRoot.toString(), Map.of("config", "relocation.xml")));

    // The error dispatch of an authorized request carries its control parameters
    HttpServletRequest req = ServletTestSupport.request()
        .method("POST").uri("/error/503.xml").servletPath("/error/503.xml")
        .parameter("berlioz-reload", "true")
        .attribute(ControlAuthorization.CONTROL_AUTHORIZED_ATTRIBUTE, Boolean.TRUE)
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 503)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "Service configuration Error")
        .build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();
    HttpServletResponse res = recorder.build();

    redirects.doHTTPFilter(req, res, (r, s) ->
        relocations.doHTTPFilter(req, res, (forwardedRequest, forwardedResponse) -> this.servlet.service(req, res)));

    // The services were not reloaded: the error page is still found
    assertEquals(503, recorder.status);
    assertTrue(recorder.content().contains("hello"), recorder.content());
    assertNull(recorder.header(ReloadScope.HEADER));
  }

  @Test
  void errorDispatch_findsGetErrorPageWhateverTheMethod() throws Exception {
    writeConfig(false, true, false);
    GlobalSettings.setup(this.webInf.toFile());
    writeServices(service("error-401", "get", "/error/401", "handler", ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));

    for (String method : new String[]{"POST", "PUT", "DELETE", "PATCH", "QUERY"}) {
      HttpServletRequest req = ServletTestSupport.request()
          .method(method).uri("/error/401.xml").servletPath("/error/401.xml")
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 401)
          .attribute(RequestDispatcher.ERROR_MESSAGE, "Unauthorized")
          .build();
      ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();
      recorder.headers.put(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"test\"");

      this.servlet.service(req, recorder.build());

      assertEquals(401, recorder.status, method);
      assertTrue(recorder.content().contains("hello"), method + ": " + recorder.content());
      assertNull(recorder.header(HttpHeaders.ALLOW), method);
      assertEquals("Basic realm=\"test\"", recorder.header(HttpHeaders.WWW_AUTHENTICATE), method);
      assertEquals("Unauthorized", req.getAttribute(RequestDispatcher.ERROR_MESSAGE), method);
    }
  }

  @Test
  void query_matchingServiceDispatchesAndReturnsContent() throws Exception {
    writeServices(service("search", "query", "/search", "handler", ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.service(queryRequest("/search.xml", "application/octet-stream"), recorder.build());

    assertEquals(200, recorder.status);
    assertTrue(recorder.content().contains("<message path=\"/search\">hello</message>"), recorder.content());
  }

  @Test
  void query_matchingServiceWithoutContentTypeSendsBadRequest() throws Exception {
    writeServices(service("search", "query", "/search", "handler", ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.service(request("QUERY", "/search.xml"), recorder.build());

    assertEquals(400, recorder.status);
    assertEquals("QUERY requests require a Content-Type header", recorder.errorMessage);
  }

  @Test
  void query_matchingXmlServiceWithoutContentTypeWritesProblemXml() throws Exception {
    writeConfig(true);
    GlobalSettings.setup(this.webInf.toFile());
    writeServices(service("search", "query", "/search", "handler", ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.service(request("QUERY", "/search.xml"), recorder.build());

    assertEquals(400, recorder.status);
    assertEquals("application/xml;charset=UTF-8", recorder.contentType);
    assertTrue(recorder.content().contains("<problem"), recorder.content());
    assertTrue(recorder.content().contains("<status>400</status>"), recorder.content());
  }

  @Test
  void query_matchingJsonServiceWithoutContentTypeWritesProblemJson() throws Exception {
    writeConfig(true);
    GlobalSettings.setup(this.webInf.toFile());
    writeServices(service("search", "query", "/search", "handler", ECHO_XML));
    initServlet(Map.of("content-type", "application/json;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.service(request("QUERY", "/search.json"), recorder.build());

    assertEquals(400, recorder.status);
    assertEquals("application/problem+json;charset=UTF-8", recorder.contentType);
    assertTrue(recorder.content().contains("\"status\":400"), recorder.content());
    assertTrue(recorder.content().contains("QUERY requests require a Content-Type header"), recorder.content());
  }

  @Test
  void query_unknownPathSendsNotFound() throws Exception {
    writeServices(service("known", "get", "/known", "generator", ECHO_XML));
    initServlet(Collections.emptyMap());
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.service(request("QUERY", "/missing.xml"), recorder.build());

    assertEquals(404, recorder.status);
  }

  @Test
  void query_pathKnownOnlyForGetStillSendsNotFound() throws Exception {
    // QUERY is treated as a safe/idempotent method like GET/HEAD: a miss is a plain 404,
    // it does not probe other registered methods for a 405.
    writeServices(service("get-only", "get", "/get-only", "generator", ECHO_XML));
    initServlet(Collections.emptyMap());
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.service(request("QUERY", "/get-only.xml"), recorder.build());

    assertEquals(404, recorder.status);
  }

  @Test
  void doPut_queryOnlyPathSendsMethodNotAllowedIncludingQuery() throws Exception {
    writeServices(service("search", "query", "/search", "handler", ECHO_XML));
    initServlet(Collections.emptyMap());
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doPut(request("PUT", "/search.xml"), recorder.build());

    assertEquals(405, recorder.status);
    assertTrue(recorder.header(HttpHeaders.ALLOW).contains("QUERY"), recorder.header(HttpHeaders.ALLOW));
  }

  @Test
  void doOptions_includesQueryInAllowHeader() throws Exception {
    writeServices(service("search", "query", "/search", "handler", ECHO_XML));
    initServlet(Collections.emptyMap());
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doOptions(request("OPTIONS", "/search.xml"), recorder.build());

    assertTrue(recorder.header(HttpHeaders.ALLOW).contains("QUERY"), recorder.header(HttpHeaders.ALLOW));
  }

  @Test
  void query_bodyParametersEmulatedForFormUrlEncodedBody() throws Exception {
    writeServices(service("search", "query", "/search", "handler", PARAMETER_ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    HttpServletRequest request = ServletTestSupport.request()
        .method("QUERY").servletPath("/search.xml").uri("/search.xml")
        .contentType("application/x-www-form-urlencoded")
        .body("q=hello+world")
        .build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.service(request, recorder.build());

    assertEquals(200, recorder.status);
    assertTrue(recorder.content().contains("q=\"hello world\""), recorder.content());
  }

  @Test
  void query_bodyParametersNotParsedForNonFormContentType() throws Exception {
    writeServices(service("search", "query", "/search", "handler", PARAMETER_ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    HttpServletRequest request = ServletTestSupport.request()
        .method("QUERY").servletPath("/search.xml").uri("/search.xml")
        .contentType("application/json")
        .body("{\"q\":\"hello\"}")
        .build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.service(request, recorder.build());

    assertEquals(200, recorder.status);
    assertTrue(recorder.content().contains("q=\"\""), recorder.content());
  }

  @Test
  void query_malformedFormBodySendsBadRequest() throws Exception {
    writeServices(service("search", "query", "/search", "handler", PARAMETER_ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    HttpServletRequest request = ServletTestSupport.request()
        .method("QUERY").servletPath("/search.xml").uri("/search.xml")
        .contentType("application/x-www-form-urlencoded")
        .body("q=%2")
        .build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.service(request, recorder.build());

    assertEquals(400, recorder.status);
    assertEquals("Malformed application/x-www-form-urlencoded QUERY request body", recorder.errorMessage);
    assertNull(request.getAttribute(RequestDispatcher.ERROR_EXCEPTION));
    assertNotNull(request.getAttribute(ErrorHandlerServlet.BERLIOZ_ERROR_EXCEPTION));
  }

  @Test
  void query_oversizedFormBodySendsPayloadTooLarge() throws Exception {
    writeServices(service("search", "query", "/search", "handler", PARAMETER_ECHO_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    HttpServletRequest request = ServletTestSupport.request()
        .method("QUERY").servletPath("/search.xml").uri("/search.xml")
        .contentType("application/x-www-form-urlencoded")
        .body("q=" + "x".repeat(1024 * 1024))
        .build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.service(request, recorder.build());

    assertEquals(413, recorder.status);
    assertEquals("QUERY request body exceeds 1048576 bytes", recorder.errorMessage);
  }

  @Test
  void query_cacheableServiceIsNotCachedOrGivenAnEtag() throws Exception {
    writeServices(service("cached", "query", "/cached", "generator", CACHEABLE_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.service(queryRequest("/cached.xml", "application/octet-stream"), recorder.build());

    assertEquals(200, recorder.status);
    assertNull(recorder.header(HttpHeaders.ETAG));
    assertEquals("private, no-cache", recorder.header(HttpHeaders.CACHE_CONTROL));
  }

  @Test
  void doGet_cacheableServiceSupportsConditionalRequest() throws Exception {
    writeServices(service("cached", "get", "/cached", "generator", CACHEABLE_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    ServletTestSupport.ResponseRecorder first = ServletTestSupport.response();

    this.servlet.doGet(request("GET", "/cached.xml"), first.build());

    String etag = first.header(HttpHeaders.ETAG);
    assertEquals(200, first.status);
    assertNotNull(etag);
    assertEquals("private, no-cache", first.header(HttpHeaders.CACHE_CONTROL));

    ServletTestSupport.ResponseRecorder second = ServletTestSupport.response();
    this.servlet.doGet(request("GET", "/cached.xml", Map.of(HttpHeaders.IF_NONE_MATCH, etag)), second.build());

    assertEquals(304, second.status);
    assertEquals("", second.content());
  }

  @Test
  void doGet_etagCallbackThrowsHttpException_generatesUncachedJson() throws Exception {
    assertEtagFailureGeneratesUncachedResponse("json", "application/json;charset=utf-8",
        "\"message\":\"generated\"");
  }

  @Test
  void doGet_etagCallbackThrowsHttpException_generatesUncachedXml() throws Exception {
    assertEtagFailureGeneratesUncachedResponse("xml", "application/xml;charset=utf-8",
        "<result message=\"generated\"/>");
  }

  private void assertEtagFailureGeneratesUncachedResponse(String extension, String contentType,
                                                        String expectedContent) throws Exception {
    writeConfig(true);
    GlobalSettings.setup(this.webInf.toFile());
    writeServices(service("failing-etag", "get", "/failing-etag", "generator", FAILING_ETAG_XML));
    initServlet(Map.of("content-type", contentType));
    HttpServletRequest request = request("GET", "/failing-etag." + extension,
        Map.of(HttpHeaders.IF_NONE_MATCH, "\"previous-etag\""));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request, recorder.build());

    assertEquals(200, recorder.status);
    assertTrue(recorder.content().contains(expectedContent), recorder.content());
    assertNull(recorder.header(HttpHeaders.ETAG));
    assertEquals("private, no-cache", recorder.header(HttpHeaders.CACHE_CONTROL));
    assertNull(recorder.header("Retry-After"));
    assertNull(request.getAttribute(RequestDispatcher.ERROR_EXCEPTION));
  }

  @Test
  void doGet_directJsonServiceReturnsJson() throws Exception {
    writeServices(service("json", "get", "/json", "handler", DIRECT_JSON));
    initServlet(Map.of("content-type", "application/json;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request("GET", "/json.json"), recorder.build());

    assertEquals(200, recorder.status);
    assertEquals("application/json;charset=UTF-8", recorder.contentType);
    assertTrue(recorder.content().contains("\"message\""), recorder.content());
    assertTrue(recorder.content().contains("\"hello\""), recorder.content());
    assertTrue(recorder.content().contains("\"path\""), recorder.content());
  }

  @Test
  void doGet_jsonServletServiceLoadErrorWritesProblemJson() throws Exception {
    writeConfig(true);
    GlobalSettings.setup(this.webInf.toFile());
    writeServices(String.join("\n",
        "<?xml version=\"1.0\" encoding=\"utf-8\"?>",
        "<service-config version=\"1.0\">",
        "  <services group=\"default\">",
        "    <service id=\"broken\" method=\"get\">"));
    initServlet(Map.of("content-type", "application/json;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request("GET", "/broken.json"), recorder.build());

    String body = recorder.content();
    assertEquals(503, recorder.status);
    assertEquals("application/problem+json;charset=UTF-8", recorder.contentType);
    assertTrue(body.contains("\"type\":\"urn:berlioz:problem:services-malformed\""), body);
    assertTrue(body.contains("\"status\":503"), body);
  }

  @Test
  @SuppressWarnings("removal") // ERROR_PROBLEM_FORMAT removed in 1.0; covers legacy migration path
  void doGet_jsonServletServiceLoadError_legacyFormatStillWritesProblemJson() throws Exception {
    // The deprecated berlioz.errors.problem=false escape hatch only restores the legacy XML/HTML
    // output; there was never a legacy JSON representation, so the direct-error shortcut in
    // BerliozServlet.sendError() must keep emitting problem+json regardless of the flag.
    writeConfig(true, false);
    GlobalSettings.setup(this.webInf.toFile());
    writeServices(String.join("\n",
        "<?xml version=\"1.0\" encoding=\"utf-8\"?>",
        "<service-config version=\"1.0\">",
        "  <services group=\"default\">",
        "    <service id=\"broken\" method=\"get\">"));
    initServlet(Map.of("content-type", "application/json;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request("GET", "/broken.json"), recorder.build());

    String body = recorder.content();
    assertEquals(503, recorder.status);
    assertEquals("application/problem+json;charset=UTF-8", recorder.contentType);
    assertTrue(body.contains("\"type\":\"urn:berlioz:problem:services-malformed\""), body);
    assertTrue(body.contains("\"status\":503"), body);
  }

  @Test
  void doGet_jsonOnlyHandlerOnXmlServletReturnsNotFound() throws Exception {
    writeServices(service("json-only", "get", "/json-only", "handler", DIRECT_JSON));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request("GET", "/json-only.xml"), recorder.build());

    assertEquals(404, recorder.status);
  }

  @Test
  void doGet_xmlOnlyGeneratorOnJsonServletFallsBackToXslt() throws Exception {
    writeServices(service("xml-only", "get", "/xml-only", "generator", ECHO_XML));
    writeStylesheet();
    initServlet(Map.of("stylesheet", "transform.xsl", "content-type", "application/json;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request("GET", "/xml-only.json"), recorder.build());

    assertEquals(200, recorder.status);
    assertTrue(recorder.content().contains("transformed:hello"), recorder.content());
  }

  @Test
  void doGet_staticXsltFailure_delegatesToContainerOnce() throws Exception {
    writeServices(service("broken", "get", "/broken", "generator", ECHO_XML));
    writeBrokenStylesheet();
    initServlet(Map.of("stylesheet", "transform.xsl", "content-type", "text/html;charset=utf-8"));
    HttpServletRequest request = request("GET", "/broken.html");
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request, recorder.build());

    assertEquals(500, recorder.status);
    assertEquals("The service failed during XSLT transformation", recorder.errorMessage);
    assertEquals(1, request.getAttribute(ErrorHandlerServlet.ERROR_RENDERING_DEPTH));
    assertNull(request.getAttribute(RequestDispatcher.ERROR_EXCEPTION));
    assertInstanceOf(XsltTransformException.class, request.getAttribute(ErrorHandlerServlet.BERLIOZ_ERROR_EXCEPTION));
    assertEquals("", recorder.content());
  }

  @Test
  void doGet_xsltFailure_sendsTransformerMessageOnlyAboveMinimal() throws Exception {
    String secret = "secret-path/data.xml";
    for (String level : new String[]{"minimal", "standard"}) {
      writeConfig(true);
      Path config = this.webInf.resolve("config").resolve("config.xml");
      Files.writeString(config, Files.readString(config).replace("<errors ", "<errors detail=\"" + level + "\" "));
      GlobalSettings.setup(this.webInf.toFile());
      GlobalSettings.load();
      writeServices(service("stop", "get", "/stop", "generator", ECHO_XML));
      Files.writeString(this.webInf.resolve("transform.xsl"),
          "<xsl:stylesheet version=\"2.0\" xmlns:xsl=\"http://www.w3.org/1999/XSL/Transform\">"
              + "<xsl:template match=\"/\"><xsl:value-of select=\"error((), '" + secret + "')\"/></xsl:template>"
              + "</xsl:stylesheet>");
      initServlet(Map.of("stylesheet", "transform.xsl", "content-type", "application/xml;charset=utf-8"));
      ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

      this.servlet.doGet(request("GET", "/stop.xml"), recorder.build());

      String content = recorder.content();
      assertEquals(500, recorder.status, level);
      assertTrue(content.contains("urn:berlioz:problem:transform-dynamic-error"), content);
      assertEquals("standard".equals(level), content.contains(secret), level + ": " + content);
      assertEquals("minimal".equals(level),
          content.contains("<detail>The service failed during XSLT transformation</detail>"), level + ": " + content);
    }
  }

  @Test
  void doGet_xsltFailureDuringErrorRendering_usesTerminalRendererAndPreservesOriginal() throws Exception {
    writeServices(service("error-page", "get", "/error-page", "generator", ECHO_XML));
    writeBrokenStylesheet();
    initServlet(Map.of("stylesheet", "transform.xsl", "content-type", "text/html;charset=utf-8"));
    RuntimeException original = new RuntimeException("original exception");
    HttpServletRequest request = ServletTestSupport.request()
        .method("GET").servletPath("/error-page.html").uri("/error-page.html")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 404)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "Original failure")
        .attribute(RequestDispatcher.ERROR_REQUEST_URI, "/original.html")
        .attribute(RequestDispatcher.ERROR_EXCEPTION, original)
        .build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request, recorder.build());

    assertEquals(404, recorder.status);
    assertEquals(original, request.getAttribute(RequestDispatcher.ERROR_EXCEPTION));
    assertEquals(original, request.getAttribute(ErrorHandlerServlet.ORIGINAL_ERROR_EXCEPTION));
    assertTrue(recorder.content().contains("Original failure"), recorder.content());
    assertEquals("no-store", recorder.header(HttpHeaders.CACHE_CONTROL));
  }

  @Test
  void doGet_namedErrorHandlerFailure_fallsBackWithoutRedispatch() throws Exception {
    writeConfig(true);
    GlobalSettings.setup(this.webInf.toFile());
    writeServices(service("broken", "get", "/broken", "generator", ECHO_XML));
    writeBrokenStylesheet();
    AtomicInteger forwards = new AtomicInteger();
    RequestDispatcher handler = new RequestDispatcher() {
      @Override
      public void forward(ServletRequest request, ServletResponse response) {
        forwards.incrementAndGet();
        throw new IllegalStateException("handler failed");
      }
      @Override
      public void include(ServletRequest request, ServletResponse response) {
        // not used by this test
      }
    };
    initServlet(Map.of("stylesheet", "transform.xsl", "content-type", "text/html;charset=utf-8"), handler);
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request("GET", "/broken.html"), recorder.build());

    assertEquals(1, forwards.get());
    assertEquals(500, recorder.status);
    assertTrue(recorder.content().contains("XSLT"), recorder.content());
    assertEquals("no-store", recorder.header(HttpHeaders.CACHE_CONTROL));
  }

  @Test
  void doGet_jsonConfiguredServlet_errorRedispatch_resolvesJsonMediaTypeForErrorHandler() throws Exception {
    // Simulates the container re-dispatching to this servlet as its own <error-page> target
    // (RequestDispatcher.ERROR_STATUS_CODE already set), which routes through dispatchError()
    // rather than the direct writeProblemJson() shortcut. ErrorHandlerServlet must still resolve
    // JSON from BerliozConfig's configured media type rather than the .json URL extension alone.
    initServlet(Map.of("content-type", "application/json;charset=utf-8"));
    HttpServletRequest request = ServletTestSupport.request()
        .method("GET").uri("/missing.json")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 404)
        .build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request, recorder.build());

    assertEquals(404, recorder.status);
    assertEquals("application/json", request.getAttribute(ErrorHandlerServlet.BERLIOZ_ERROR_MEDIA_TYPE));
    assertEquals("application/problem+json;charset=UTF-8", recorder.contentType);
    assertTrue(recorder.content().startsWith("{"), recorder.content());
  }

  @Test
  void doGet_generatorThrowsHttpException_sendsItsStatusWithoutStandardExceptionAttribute() throws Exception {
    // errors.handle=false: the error is sent to the container, which must not see an uncaught
    // exception (Tomcat would answer 500 with an error page for java.lang.Exception)
    writeServices(service("retry-after", "get", "/retry-after", "handler", RETRY_AFTER_JSON));
    initServlet(Map.of("content-type", "application/json;charset=utf-8"));
    HttpServletRequest request = request("GET", "/retry-after.json");
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request, recorder.build());

    assertEquals(503, recorder.status);
    assertNull(request.getAttribute(RequestDispatcher.ERROR_EXCEPTION));
    assertNull(request.getAttribute(RequestDispatcher.ERROR_EXCEPTION_TYPE));
    assertNotNull(request.getAttribute(ErrorHandlerServlet.BERLIOZ_ERROR_EXCEPTION));
  }

  @Test
  void doGet_jsonHandlerThrowsHttpExceptionWithHeader_propagatesRetryAfterHeader() throws Exception {
    // generator-catch=false (writeConfig(true)) routes the error through checkAndSendError() ->
    // sendError(), which wraps the original HttpException in a BerliozException; the response
    // must still surface the Retry-After header via HttpException.headersIn() unwrapping the cause.
    writeConfig(true);
    GlobalSettings.setup(this.webInf.toFile());
    writeServices(service("retry-after", "get", "/retry-after", "handler", RETRY_AFTER_JSON));
    initServlet(Map.of("content-type", "application/json;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request("GET", "/retry-after.json"), recorder.build());

    assertEquals(503, recorder.status);
    assertEquals("30", recorder.header("Retry-After"));
    assertEquals("application/problem+json;charset=UTF-8", recorder.contentType);
    assertEquals("no-store", recorder.header(HttpHeaders.CACHE_CONTROL));
    assertEquals(Integer.toString(recorder.content().getBytes(StandardCharsets.UTF_8).length),
        recorder.header(HttpHeaders.CONTENT_LENGTH));
    assertNotEquals("0", recorder.header(HttpHeaders.DATE));
  }

  @Test
  void doGet_generatorCatchDisabled_jsonErrorUsesProblemOfException() throws Exception {
    writeConfig(true);
    GlobalSettings.setup(this.webInf.toFile());
    writeServices(service("quota", "get", "/quota", "handler", QuotaJsonGenerator.class.getName()));
    initServlet(Map.of("content-type", "application/json;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request("GET", "/quota.json"), recorder.build());

    assertEquals(429, recorder.status);
    assertEquals("{\"type\":\"urn:example:quota-exceeded\",\"status\":429,\"title\":\"Quota Exceeded\","
        + "\"detail\":\"Daily limit reached\",\"limit\":\"100\"}", recorder.content());
  }

  @Test
  void doGet_generatorCatchDisabled_xmlErrorUsesProblemOfException() throws Exception {
    writeConfig(true);
    GlobalSettings.setup(this.webInf.toFile());
    writeServices(service("invalid", "get", "/invalid", "handler", InvalidParameterXmlGenerator.class.getName()));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request("GET", "/invalid.xml"), recorder.build());

    assertEquals(400, recorder.status);
    String content = recorder.content();
    assertTrue(content.contains("<title>Invalid Request Parameter</title>"), content);
    assertTrue(content.contains("<parameter>page</parameter><reason>required</reason>"), content);
    assertFalse(content.contains("errors thrown by generators"), content);
  }

  @Test
  void doGet_exceptionWithFrameworkHeaders_dropsThemInBothModes() throws Exception {
    for (boolean generatorCatch : new boolean[]{false, true}) {
      writeConfig(true);
      Path config = this.webInf.resolve("config").resolve("config.xml");
      Files.writeString(config, Files.readString(config)
          .replace("generator-catch=\"false\"", "generator-catch=\"" + generatorCatch + "\""));
      GlobalSettings.setup(this.webInf.toFile());
      GlobalSettings.load();
      writeServices(service("headers", "get", "/headers", "handler", FrameworkHeadersJsonGenerator.class.getName()));
      initServlet(Map.of("content-type", "application/json;charset=utf-8"));
      ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

      this.servlet.doGet(request("GET", "/headers.json"), recorder.build());

      String mode = "generator-catch=" + generatorCatch;
      assertEquals(503, recorder.status, mode);
      assertNull(recorder.header("Location"), mode);
      assertNull(recorder.header("Set-Cookie"), mode);
      assertNotEquals("5", recorder.header("Content-Length"), mode);
      assertEquals("30", recorder.header("Retry-After"), mode);
    }
  }

  /** Throws an exception with headers that generators must not set. */
  public static final class FrameworkHeadersJsonGenerator implements JsonGenerator {
    @Override
    public Response generate(Request req, JsonWriter json) {
      throw HttpException.of(ProblemDetails.of(503).title("Busy"))
          .header("Location", "https://example.org/").header("Set-Cookie", "a=b")
          .header("Content-Length", "5").header("Retry-After", "30");
    }
  }

  @Test
  void doGet_exceptionWithDiagnostics_sendsSameBodyInBothModes() throws Exception {
    for (String level : new String[]{"minimal", "standard", "full"}) {
      String propagated = errorBody(DiagnosticsJsonGenerator.class, 502, level, false);
      assertEquals(errorBody(DiagnosticsJsonGenerator.class, 502, level, true), propagated, level);
      assertEquals(!"minimal".equals(level), propagated.contains("\"upstream-url\":\"internal\""), propagated);
      assertEquals(!"minimal".equals(level), propagated.contains("diagnostic cause"), propagated);
    }
  }

  @Test
  void doGet_invalidParameter_sendsRejectedValueOnlyAboveMinimalInBothModes() throws Exception {
    for (boolean generatorCatch : new boolean[]{false, true}) {
      for (String level : new String[]{"minimal", "standard", "full"}) {
        String body = errorBody(RejectedValueJsonGenerator.class, 400, level, generatorCatch);
        String mode = "generator-catch=" + generatorCatch + ", detail=" + level + ": " + body;
        assertTrue(body.contains("\"detail\":\"Parameter 'page' is not a valid integer\""), mode);
        assertEquals(!"minimal".equals(level), body.contains("s3cret"), mode);
      }
    }
  }

  /** Rejects the value of a parameter. */
  public static final class RejectedValueJsonGenerator implements JsonGenerator {
    @Override
    public Response generate(Request req, JsonWriter json) {
      throw InvalidParameterException.invalidFormat("page", "s3cret", "integer");
    }
  }

  private String errorBody(Class<?> generator, int status, String level, boolean generatorCatch) throws Exception {
    writeConfig(true);
    Path config = this.webInf.resolve("config").resolve("config.xml");
    Files.writeString(config, Files.readString(config)
        .replace("generator-catch=\"false\"", "detail=\"" + level + "\" generator-catch=\"" + generatorCatch + "\""));
    GlobalSettings.setup(this.webInf.toFile());
    GlobalSettings.load();
    writeServices(service("failing", "get", "/failing", "handler", generator.getName()));
    initServlet(Map.of("content-type", "application/json;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();
    this.servlet.doGet(request("GET", "/failing.json"), recorder.build());
    assertEquals(status, recorder.status);
    return recorder.content();
  }

  /** Throws a problem with diagnostic members. */
  public static final class DiagnosticsJsonGenerator implements JsonGenerator {
    private static final Exception CAUSE = new IllegalStateException("diagnostic cause");
    @Override
    public Response generate(Request req, JsonWriter json) {
      throw HttpException.of(ProblemDetails.of(502).title("Upstream Timeout")
          .diagnostic("upstream-url", "internal").diagnostic(CAUSE));
    }
  }

  /** Throws an application problem with its own type and an extension. */
  public static final class QuotaJsonGenerator implements JsonGenerator {
    @Override
    public Response generate(Request req, JsonWriter json) {
      throw HttpException.of(ProblemDetails.of(429).type("urn:example:quota-exceeded")
          .title("Quota Exceeded").detail("Daily limit reached").extension("limit", "100"));
    }
  }

  /** Throws a built-in exception. */
  public static final class InvalidParameterXmlGenerator implements XmlGenerator {
    @Override
    public Response generate(Request req, XmlWriter xml) {
      throw InvalidParameterException.required("page");
    }
  }

  @Test
  void doGet_jsonOnlyHandlerOnJsonServletReturnsOk() throws Exception {
    writeServices(service("json-ok", "get", "/json-ok", "handler", DIRECT_JSON));
    initServlet(Map.of("content-type", "application/json;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request("GET", "/json-ok.json"), recorder.build());

    assertEquals(200, recorder.status);
    assertTrue(recorder.content().contains("\"message\""), recorder.content());
  }

  @Test
  void doGet_redirectResponseSetsLocation() throws Exception {
    writeServices(service("redirect", "get", "/redirect", "generator", REDIRECT_XML));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    this.servlet.doGet(request("GET", "/redirect.xml"), recorder.build());

    assertEquals(303, recorder.status);
    assertEquals("/elsewhere", recorder.header("Location"));
    assertTrue(recorder.resetCalled);
    assertEquals("", recorder.content());
  }

  @Test
  void doGet_blockedRedirectIsLoggedRedactedAndEscaped() throws Exception {
    writeServices(service("next", "get", "/next", "generator", NextRedirectXmlGenerator.class.getName()));
    initServlet(Map.of("content-type", "application/xml;charset=utf-8"));
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();
    HttpServletRequest req = ServletTestSupport.request().method("GET")
        .servletPath("/next.xml").uri("/next.xml")
        .parameter("next", "https://user:s3cret@evil.example/\nERROR forged?token=t0ken")
        .build();

    String log = captureStderr(() -> this.servlet.doGet(req, recorder.build()));

    assertEquals(400, recorder.status);
    String line = logLine(log, "Blocked unsafe redirect URL");
    assertTrue(line.contains(" WARN "), line);
    assertTrue(line.contains("evil.example/\\u000aERROR forged"), line);
    assertFalse(log.lines().anyMatch(l -> l.startsWith("ERROR forged")), "The URL must not forge a log line:\n" + log);
    assertFalse(log.contains("s3cret"), log);
    assertFalse(log.contains("t0ken"), log);
  }

  private void initServlet(Map<String, String> initParams) throws Exception {
    initServlet(initParams, null);
  }

  /**
   * Checks that a request with a method Berlioz does not support is answered 501 and logged by
   * the given branch of error routing as a warning naming the method and path.
   */
  private void assertUnknownMethodLogged(boolean handleErrors, String contentType, RequestDispatcher handler,
      String path, String expectedPrefix) throws Exception {
    writeConfig(handleErrors);
    GlobalSettings.setup(this.webInf.toFile());
    writeServices(service("known", "get", "/known", "handler", ECHO_XML));
    initServlet(Map.of("content-type", contentType), handler);
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    String log = captureStderr(() -> this.servlet.service(request("PROPFIND", path), recorder.build()));

    String line = logLine(log, expectedPrefix);
    assertTrue(line.contains(" WARN "), line);
    assertTrue(line.contains("Unsupported HTTP method (PROPFIND " + path + ") [501]"), line);
  }

  private interface Action {
    void run() throws Exception;
  }

  /** Runs the action and returns what was written to standard error, where slf4j-simple logs. */
  private static String captureStderr(Action action) throws Exception {
    PrintStream original = System.err;
    ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    System.setErr(new PrintStream(buffer, true, StandardCharsets.UTF_8));
    try {
      action.run();
    } finally {
      System.setErr(original);
    }
    return buffer.toString(StandardCharsets.UTF_8);
  }

  /** Returns the only BerliozServlet log line containing the fragment. */
  private static String logLine(String log, String fragment) {
    return logLine(log, BerliozServlet.class, fragment);
  }

  /** Returns the only log line of the logger of that class containing the fragment. */
  private static String logLine(String log, Class<?> logger, String fragment) {
    List<String> lines = log.lines()
        .filter(l -> l.contains(logger.getName() + " - ") && l.contains(fragment))
        .collect(Collectors.toList());
    assertEquals(1, lines.size(), "Expected one log line with '" + fragment + "' in:\n" + log);
    return lines.get(0);
  }

  private void initServlet(Map<String, String> initParams, RequestDispatcher errorHandler) throws Exception {
    this.servlet = new BerliozServlet();
    this.servlet.init(servletConfig(initParams, errorHandler));
  }

  private HttpServletRequest request(String method, String servletPath) {
    return request(method, servletPath, Collections.emptyMap());
  }

  private HttpServletRequest request(String method, String servletPath, Map<String, String> headers) {
    ServletTestSupport.RequestBuilder builder = ServletTestSupport.request()
        .method(method)
        .scheme("http")
        .host("localhost")
        .port(80)
        .contextPath("")
        .servletPath(servletPath)
        .pathInfo(null)
        .uri(servletPath);
    headers.forEach(builder::header);
    return builder.build();
  }

  private HttpServletRequest controlRequest(String servletPath, boolean authorized, Map<String, String> parameters) {
    ServletTestSupport.RequestBuilder builder = ServletTestSupport.request()
        .method("GET")
        .scheme("http")
        .host("localhost")
        .port(80)
        .contextPath("")
        .servletPath(servletPath)
        .pathInfo(null)
        .uri(servletPath);
    if (authorized) builder.attribute(ControlAuthorization.CONTROL_AUTHORIZED_ATTRIBUTE, Boolean.TRUE);
    parameters.forEach(builder::parameter);
    return builder.build();
  }

  private HttpServletRequest queryRequest(String servletPath, String contentType) {
    return ServletTestSupport.request()
        .method("QUERY")
        .scheme("http")
        .host("localhost")
        .port(80)
        .contextPath("")
        .servletPath(servletPath)
        .pathInfo(null)
        .uri(servletPath)
        .contentType(contentType)
        .build();
  }

  private ServletConfig servletConfig(Map<String, String> initParams, RequestDispatcher errorHandler) {
    ServletContext context = (ServletContext) Proxy.newProxyInstance(
        ServletContext.class.getClassLoader(),
        new Class<?>[]{ServletContext.class},
        (proxy, method, args) -> {
          if ("getRealPath".equals(method.getName())) return realPath((String) args[0]);
          if ("getNamedDispatcher".equals(method.getName())) return errorHandler;
          return ServletTestSupport.defaultValue(method.getReturnType());
        });
    return (ServletConfig) Proxy.newProxyInstance(
        ServletConfig.class.getClassLoader(),
        new Class<?>[]{ServletConfig.class},
        (proxy, method, args) -> {
          if ("getServletContext".equals(method.getName())) return context;
          if ("getServletName".equals(method.getName())) return "berlioz-integration";
          if ("getInitParameter".equals(method.getName())) return initParams.get(args[0]);
          if ("getInitParameterNames".equals(method.getName())) return Collections.enumeration(initParams.keySet());
          return ServletTestSupport.defaultValue(method.getReturnType());
        });
  }

  private String realPath(String path) {
    if (path == null || path.isEmpty() || "/".equals(path)) return this.webRoot.toString();
    String relative = path.startsWith("/") ? path.substring(1) : path;
    return this.webRoot.resolve(relative).toString();
  }

  private void writeServices(String xml) throws IOException {
    Files.write(this.webInf.resolve("config").resolve("services.xml"), xml.getBytes(StandardCharsets.UTF_8));
  }

  private void writeConfig() throws IOException {
    writeConfig(false);
  }

  private void writeConfig(boolean handleErrors) throws IOException {
    writeConfig(handleErrors, true);
  }

  private void writeConfig(boolean handleErrors, boolean problemFormat) throws IOException {
    writeConfig(handleErrors, problemFormat, true);
  }

  private void writeConfig(boolean handleErrors, boolean problemFormat, boolean getViaPost) throws IOException {
    Files.write(this.webInf.resolve("config").resolve("config.xml"), String.join("\n",
        "<?xml version=\"1.0\"?>",
        "<global>",
        "  <berlioz>",
        "    <errors handle=\"" + handleErrors + "\" generator-catch=\"false\" problem=\"" + problemFormat + "\"/>",
        "    <http compression=\"false\" get-via-post=\"" + getViaPost + "\"/>",
        "  </berlioz>",
        "</global>").getBytes(StandardCharsets.UTF_8));
  }

  private void writeStylesheet() throws IOException {
    Files.write(this.webInf.resolve("transform.xsl"), String.join("\n",
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>",
        "<xsl:stylesheet version=\"1.0\" xmlns:xsl=\"http://www.w3.org/1999/XSL/Transform\">",
        "  <xsl:output method=\"text\" media-type=\"text/plain\" encoding=\"UTF-8\"/>",
        "  <xsl:template match=\"/\">",
        "    <xsl:text>transformed:</xsl:text>",
        "    <xsl:value-of select=\"//message\"/>",
        "  </xsl:template>",
        "</xsl:stylesheet>").getBytes(StandardCharsets.UTF_8));
  }

  private void writeBrokenStylesheet() throws IOException {
    Files.writeString(this.webInf.resolve("transform.xsl"),
        "<xsl:stylesheet version=\"2.0\" xmlns:xsl=\"http://www.w3.org/1999/XSL/Transform\">"
            + "<xsl:template match=\"/\"><xsl:value-of select=\"unknown:(\"/></xsl:template>"
            + "</xsl:stylesheet>", StandardCharsets.UTF_8);
  }

  private static String service(String id, String method, String pattern, String element, String className) {
    return String.join("\n",
        serviceConfigStart(),
        "  <services group=\"default\">",
        serviceElement(id, method, pattern, element, className),
        "  </services>",
        "</service-config>");
  }

  private static String serviceConfigStart() {
    return String.join("\n",
        "<?xml version=\"1.0\" encoding=\"utf-8\"?>",
        "<!DOCTYPE service-config PUBLIC \"-//Berlioz//DTD::Services 1.0//EN\"",
        "    \"https://pageseeder.org/schema/berlioz/services-1.0.dtd\">",
        "<service-config version=\"1.0\">");
  }

  private static String serviceElement(String id, String method, String pattern, String element, String className) {
    return String.join("\n",
        "    <service id=\"" + id + "\" method=\"" + method + "\">",
        "      <url pattern=\"" + pattern + "\"/>",
        "      <" + element + " class=\"" + className + "\"/>",
        "    </service>");
  }
}
