package org.pageseeder.berlioz.servlet;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pageseeder.berlioz.BerliozErrorID;
import org.pageseeder.berlioz.BerliozOption;
import org.pageseeder.berlioz.GlobalSettings;
import org.pageseeder.berlioz.error.DetailLevel;
import org.pageseeder.berlioz.error.HttpException;
import org.pageseeder.berlioz.error.ProblemDetails;
import org.pageseeder.berlioz.error.Problems;
import org.pageseeder.berlioz.http.HttpHeaders;
import org.pageseeder.berlioz.util.CollectedError;
import org.pageseeder.berlioz.util.CompoundBerliozException;
import org.pageseeder.berlioz.util.ErrorCollector;

import javax.servlet.RequestDispatcher;
import javax.servlet.ServletConfig;
import javax.servlet.ServletContext;
import javax.servlet.ServletRegistration;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class ErrorHandlerServletTest {

  // Initialise SETTINGS to an empty map before any test runs, so that GlobalSettings.has()
  // inside ErrorHandlerServlet.toXML() does not trigger a spurious "Unable to load configuration"
  // warning when ENV is also null (the no-environment test scenario).
  // We bypass GlobalSettings.load() because load() always logs a warning when ENV is null.
  @BeforeAll
  static void initSettings() throws ReflectiveOperationException {
    settingsRef().compareAndSet(null, new HashMap<>());
  }

  // Public error attribute constants

  @Test
  @SuppressWarnings("removal") // asserting the deprecated aliases still match the servlet API
  void testErrorAttributeConstants() {
    assertEquals(RequestDispatcher.ERROR_EXCEPTION,      ErrorHandlerServlet.ERROR_EXCEPTION);
    assertEquals(RequestDispatcher.ERROR_EXCEPTION_TYPE, ErrorHandlerServlet.ERROR_EXCEPTION_TYPE);
    assertEquals(RequestDispatcher.ERROR_MESSAGE,        ErrorHandlerServlet.ERROR_MESSAGE);
    assertEquals(RequestDispatcher.ERROR_REQUEST_URI,    ErrorHandlerServlet.ERROR_REQUEST_URI);
    assertEquals(RequestDispatcher.ERROR_SERVLET_NAME,   ErrorHandlerServlet.ERROR_SERVLET_NAME);
    assertEquals(RequestDispatcher.ERROR_STATUS_CODE,    ErrorHandlerServlet.ERROR_STATUS_CODE);
    assertEquals("org.pageseeder.berlioz.error_id",      ErrorHandlerServlet.BERLIOZ_ERROR_ID);
  }

  // getErrorCode() - accessible indirectly through doGet; tested via attribute behaviour

  @Test
  void testGetErrorCode_nullAttribute_returns200() throws Exception {
    // When ERROR_STATUS_CODE attribute is absent, handle() must respond with 200 OK
    HttpServletRequest req = ServletTestSupport.request().uri("/test.html").build();
    ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
    new ErrorHandlerServlet().handle(req, res.build());
    assertEquals(200, res.status);
  }

  // Servlet instantiation

  @Test
  void testErrorHandlerServlet_canBeInstantiated() {
    assertDoesNotThrow(ErrorHandlerServlet::new);
  }

  @Test
  void doGet_andDoPost_useTheSameErrorPipeline() {
    HttpServletRequest get = ServletTestSupport.request().uri("/failure.xml")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "GET failure")
        .build();
    HttpServletRequest post = ServletTestSupport.request().method("POST").uri("/failure.xml")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "POST failure")
        .build();
    ServletTestSupport.ResponseRecorder getResponse = ServletTestSupport.response();
    ServletTestSupport.ResponseRecorder postResponse = ServletTestSupport.response();
    ErrorHandlerServlet servlet = new ErrorHandlerServlet();

    servlet.doGet(get, getResponse.build());
    servlet.doPost(post, postResponse.build());

    assertAll(
        () -> assertTrue(getResponse.content().contains("GET failure")),
        () -> assertTrue(postResponse.content().contains("POST failure"))
    );
  }

  @Test
  void service_handlesTheErrorWhateverTheMethod() throws Exception {
    ErrorHandlerServlet servlet = new ErrorHandlerServlet();
    for (String method : new String[]{"GET", "POST", "PUT", "DELETE", "PATCH", "QUERY"}) {
      HttpServletRequest req = ServletTestSupport.request().method(method).uri("/failure.xml")
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 400)
          .attribute(RequestDispatcher.ERROR_MESSAGE, method + " failure")
          .build();
      ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

      servlet.service((ServletRequest) req, (ServletResponse) recorder.build());

      assertEquals(400, recorder.status, method);
      assertTrue(recorder.content().contains(method + " failure"), method + ": " + recorder.content());
    }
  }

  @Test
  void service_writesNoBodyForHead() throws Exception {
    HttpServletRequest req = ServletTestSupport.request().method("HEAD").uri("/failure.xml")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 404)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "HEAD failure")
        .build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    new ErrorHandlerServlet().service((ServletRequest) req, (ServletResponse) recorder.build());

    assertEquals(404, recorder.status);
    assertEquals("", recorder.content());
  }

  @Test
  void handle_keepsHeadersRequiredByTheErrorStatus() throws Exception {
    HttpServletRequest req = ServletTestSupport.request().method("POST").uri("/private.html")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 401)
        .build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();
    recorder.headers.put(HttpHeaders.WWW_AUTHENTICATE, "Basic realm=\"test\"");
    recorder.headers.put(HttpHeaders.ETAG, "\"stale\"");

    new ErrorHandlerServlet().handle(req, recorder.build());

    assertEquals(401, recorder.status);
    assertTrue(recorder.resetCalled);
    assertEquals("Basic realm=\"test\"", recorder.header(HttpHeaders.WWW_AUTHENTICATE));
    assertNull(recorder.header(HttpHeaders.ETAG), "Headers not required by the error status are reset");
  }

  @Test
  void init_withDefaultParametersDoesNotThrow() {
    ServletConfig config = (ServletConfig) Proxy.newProxyInstance(
        ServletConfig.class.getClassLoader(),
        new Class<?>[]{ServletConfig.class},
        (proxy, m, args) -> {
          if ("getServletName".equals(m.getName())) return "error";
          if ("getInitParameter".equals(m.getName())) return null;
          return ServletTestSupport.defaultValue(m.getReturnType());
        });
    assertDoesNotThrow(() -> new ErrorHandlerServlet().init(config));
  }

  @Test
  void init_discoversDeployedBerliozExtensionMappings() throws Exception {
    ServletRegistration berlioz = servletRegistration(BerliozServlet.class.getName(),
        Set.of("*.json", "*.pdf", "/api/*"), Map.of("content-type", "application/json;charset=utf-8"));
    ServletRegistration csv = servletRegistration("example.OtherServlet",
        Set.of("*.csv"), Map.of("content-type", "text/csv"));
    ErrorHandlerServlet servlet = new ErrorHandlerServlet();

    servlet.init(servletConfig(servletContext(Map.of("berlioz", berlioz, "csv", csv)), Map.of()));

    Set<String> extensions = extensions(servlet, "forwardExtensions");
    assertAll(
        () -> assertEquals(Set.of(".json", ".pdf"), extensions),
        () -> assertFalse(extensions.contains("/api/*")),
        () -> assertFalse(extensions.contains(".csv"))
    );
  }

  @Test
  void init_explicitForwardExtensionsOverrideDiscoveryAndAreNormalized() throws Exception {
    ServletRegistration json = servletRegistration(BerliozServlet.class.getName(),
        Set.of("*.json"), Map.of("content-type", "application/json"));
    ErrorHandlerServlet servlet = new ErrorHandlerServlet();

    servlet.init(servletConfig(servletContext(Map.of("json", json)),
        Map.of("forward-extensions", " CSV, .PDF ")));

    assertEquals(Set.of(".csv", ".pdf"), extensions(servlet, "forwardExtensions"));
  }

  @Test
  void handle_defaultIgnoredModernAsset_returnsEmptyBody() throws Exception {
    ErrorHandlerServlet servlet = new ErrorHandlerServlet();
    servlet.init(servletConfig(servletContext(Map.of()), Map.of()));
    HttpServletRequest req = ServletTestSupport.request().uri("/images/missing.webp")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 404)
        .build();
    ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();

    servlet.handle(req, res.build());

    assertAll(
        () -> assertEquals(404, res.status),
        () -> assertEquals("text/plain;charset=UTF-8", res.contentType),
        () -> assertEquals("0", res.header("Content-Length")),
        () -> assertTrue(res.content().isEmpty())
    );
  }

  // Null-safety on getErrorCode with valid Integer attribute (tested via constant)

  @Test
  void testBerliozErrorIdConstant_isNonNull() {
    assertNotNull(ErrorHandlerServlet.BERLIOZ_ERROR_ID);
    assertFalse(ErrorHandlerServlet.BERLIOZ_ERROR_ID.isEmpty());
  }

  // Problem defined by the triggering HttpException

  @Test
  void toHttpProblem_wrappedHttpException_usesItsProblem() {
    HttpException signal = HttpException.of(ProblemDetails.of(429).type("urn:example:quota").title("Quota").detail("Daily limit"));
    ProblemDetails problem = ErrorHandlerServlet.toHttpProblem(429, "Generic", null,
        new RuntimeException("wrapped", signal), DetailLevel.MINIMAL);
    assertEquals(signal.toProblem().toJson(), problem.toJson());
  }

  @Test
  void toHttpProblem_differentStatus_usesGenericProblem() {
    HttpException signal = new HttpException("service busy", 503) {};
    ProblemDetails problem = ErrorHandlerServlet.toHttpProblem(500, "Generic", null,
        new RuntimeException("wrapped", signal), DetailLevel.MINIMAL);
    assertEquals(Problems.forHttpError(500, "Generic").toJson(), problem.toJson());
  }

  @Test
  void toHttpProblem_problemContradictsException_usesDefaultProblemOfException() {
    HttpException signal = new HttpException("service busy", 503) {
      @Override
      public ProblemDetails toProblem() {
        return ProblemDetails.of(200).title("Contradiction");
      }
    };
    ProblemDetails problem = ErrorHandlerServlet.toHttpProblem(503, "Generic", null, signal, DetailLevel.MINIMAL);
    assertEquals(new HttpException("service busy", 503) {}.toProblem().toJson(), problem.toJson());
  }

  @Test
  void toHttpProblem_standardLevel_keepsExceptionDetailOfTheWholeChain() {
    HttpException signal = new HttpException("service busy", 503) {};
    ProblemDetails problem = ErrorHandlerServlet.toHttpProblem(503, "Generic", null,
        new RuntimeException("wrapped", signal), DetailLevel.STANDARD);
    assertTrue(problem.toJson().contains("\"class\":\"java.lang.RuntimeException\""), problem.toJson());
  }

  // Retry-After (and other) headers carried by the triggering HttpException

  @Test
  void handle_httpExceptionWithHeader_propagatesHeaderToResponse() throws Exception {
    Exception cause = new HttpException("service busy", 503) {}.header("Retry-After", "30");
    HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 503)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "Service busy")
        .attribute(RequestDispatcher.ERROR_EXCEPTION, cause)
        .build();
    ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
    new ErrorHandlerServlet().handle(req, res.build());
    assertAll(
        () -> assertEquals(503, res.status),
        () -> assertEquals("30", res.header("Retry-After"))
    );
  }

  @Test
  void handle_berliozErrorException_isUsedWhenStandardAttributeIsAbsent() throws Exception {
    // Berlioz sent the error to the container (errors.handle=false): only its own attribute is set
    Exception cause = new HttpException("service busy", 503) {}.header("Retry-After", "30");
    HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 503)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "Service busy")
        .attribute(ErrorHandlerServlet.BERLIOZ_ERROR_EXCEPTION, cause)
        .build();
    ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
    new ErrorHandlerServlet().handle(req, res.build());
    assertAll(
        () -> assertEquals(503, res.status),
        () -> assertEquals("30", res.header("Retry-After"))
    );
  }

  @Test
  void handle_httpExceptionWrappedInCause_stillPropagatesHeaderToResponse() throws Exception {
    HttpException signal = new HttpException("service busy", 503) {}.header("Retry-After", "30");
    Exception wrapper = new RuntimeException("wrapped", signal);
    HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 503)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "Service busy")
        .attribute(RequestDispatcher.ERROR_EXCEPTION, wrapper)
        .build();
    ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
    new ErrorHandlerServlet().handle(req, res.build());
    assertEquals("30", res.header("Retry-After"));
  }

  @Test
  void handle_httpExceptionCannotOverrideFrameworkHeaders() throws Exception {
    HttpException signal = new HttpException("service busy", 503) {}
        .header("Content-Type", "text/plain")
        .header("Content-Length", "1")
        .header("Date", "0")
        .header("Cache-Control", "public");
    HttpServletRequest req = ServletTestSupport.request().uri("/test.json")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 503)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "Service busy")
        .attribute(RequestDispatcher.ERROR_EXCEPTION, signal)
        .build();
    ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();

    new ErrorHandlerServlet().handle(req, res.build());

    assertAll(
        () -> assertEquals("application/problem+json;charset=UTF-8", res.contentType),
        () -> assertEquals("no-store", res.header(HttpHeaders.CACHE_CONTROL)),
        () -> assertEquals(Integer.toString(res.content().getBytes(StandardCharsets.UTF_8).length),
            res.header(HttpHeaders.CONTENT_LENGTH)),
        () -> assertNotEquals("0", res.header(HttpHeaders.DATE))
    );
  }

  @Test
  void handle_httpExceptionWithFrameworkHeaders_dropsThem() throws Exception {
    HttpException signal = new HttpException("service busy", 503) {}
        .header("location", "https://example.org/")
        .header("Set-Cookie", "a=b")
        .header("Retry-After", "30");
    HttpServletRequest req = ServletTestSupport.request().uri("/test.xml")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 503)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "Service busy")
        .attribute(RequestDispatcher.ERROR_EXCEPTION, new RuntimeException("wrapped", signal))
        .build();
    ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();

    new ErrorHandlerServlet().handle(req, res.build());

    assertAll(
        () -> assertNull(res.header("location")),
        () -> assertNull(res.header("Set-Cookie")),
        () -> assertEquals("30", res.header("Retry-After"))
    );
  }

  @Test
  void handle_noHttpException_noExtraHeaders() throws Exception {
    HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "Unexpected error")
        .build();
    ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
    new ErrorHandlerServlet().handle(req, res.build());
    assertNull(res.header("Retry-After"));
  }

  // Legacy format (opt-in since 0.14.0: berlioz.errors.problem = false)
  //
  // Saxon-HE is on the test runtime classpath so the XSLT 2.0 failsafe transform succeeds and
  // produces HTML. The failsafe template embeds the original error XML in a hidden <div> via
  // <xsl:copy-of>, so raw-XML element names such as <client-error> are still present in the body.

  @Nested
  @SuppressWarnings("removal") // ERROR_PROBLEM_FORMAT removed in 1.0; covers legacy migration path
  class WithLegacyFormat {

    @BeforeEach
    void setup() throws Exception {
      setOption(BerliozOption.ERROR_PROBLEM_FORMAT, "false");
      setOption(BerliozOption.ERROR_DETAIL, "full");
    }

    @AfterEach
    void restore() throws Exception {
      removeOption(BerliozOption.ERROR_PROBLEM_FORMAT);
      removeOption(BerliozOption.ERROR_DETAIL);
    }

    @Tag("error-samples")
    @Test
    void handle_legacyFormat_404_emitsClientErrorXml() throws Exception {
    HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 404)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "Resource not found")
        .build();
    ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
    new ErrorHandlerServlet().handle(req, res.build());
    String body = res.content();
    writePreview("integration-legacy-client-error-404", body);
    assertAll(
        () -> assertEquals(404, res.status),
        () -> assertEquals("text/html;charset=UTF-8", res.contentType),
        () -> assertTrue(body.contains("http-class=\"client-error\""), "client-error class should be in the embedded XML"),
        () -> assertTrue(body.contains("Resource not found"), "message should be present"),
        () -> assertFalse(body.contains("<problem>"),      "legacy format must not emit <problem>")
    );
  }

  @Tag("error-samples")
  @Test
  void handle_legacyFormat_500_emitsServerErrorXml() throws Exception {
    HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "Unexpected error")
        .build();
    ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
    new ErrorHandlerServlet().handle(req, res.build());
    String body = res.content();
    writePreview("integration-legacy-server-error-500", body);
    assertAll(
        () -> assertEquals(500, res.status),
        () -> assertEquals("text/html;charset=UTF-8", res.contentType),
        () -> assertTrue(body.contains("http-class=\"server-error\""), "server-error class should be in the embedded XML"),
        () -> assertTrue(body.contains("Unexpected error"), "message should be present"),
        () -> assertFalse(body.contains("<problem>"),      "legacy format must not emit <problem>")
    );
  }

  @Test
  void handle_legacyFormat_fullDetail_redactsSensitiveHeadersAndParameters() throws Exception {
    RuntimeException cause = new RuntimeException("something went wrong");
    HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "Unexpected error")
        .attribute(RequestDispatcher.ERROR_EXCEPTION, cause)
        .header("Authorization", "Bearer header-secret")
        .header("Cookie", "JSESSIONID=cookie-secret")
        .header("X-Api_Key", "api-key-secret")
        .header("X-Request-ID", "request-42")
        .query("password=parameter-secret&access_token=token-secret&private-key=private-key-secret&q=visible-query")
        .build();
    ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();

    new ErrorHandlerServlet().handle(req, res.build());

    String body = res.content();
    assertAll(
        () -> assertEquals(500, res.status),
        () -> assertTrue(body.contains("[REDACTED]"),       "sensitive values should be replaced"),
        () -> assertTrue(body.contains("request-42"),       "non-sensitive header values should remain visible"),
        () -> assertTrue(body.contains("visible-query"),    "non-sensitive parameter values should remain visible"),
        () -> assertFalse(body.contains("header-secret"),   "authorization value must not be exposed"),
        () -> assertFalse(body.contains("cookie-secret"),   "cookie value must not be exposed"),
        () -> assertFalse(body.contains("api-key-secret"),  "API key header value must not be exposed"),
        () -> assertFalse(body.contains("parameter-secret"), "password value must not be exposed"),
        () -> assertFalse(body.contains("token-secret"),    "token value must not be exposed"),
        () -> assertFalse(body.contains("private-key-secret"),
            "private key value must not be exposed")
    );
  }

  @Test
  void handle_legacyFormat_fullDetail_includesCollectedErrors() throws Exception {
    ErrorCollector<Exception> collector = new ErrorCollector<>();
    collector.collectQuietly(CollectedError.Level.ERROR, new IOException("first collected"));
    CompoundBerliozException cause = new CompoundBerliozException("compound failure",
        BerliozErrorID.GENERATOR_ERROR_MULTIPLE, collector);
    HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "Unexpected error")
        .attribute(RequestDispatcher.ERROR_EXCEPTION, cause)
        .build();
    ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();

    new ErrorHandlerServlet().handle(req, res.build());

    String body = res.content();
    assertAll(
        () -> assertEquals(500, res.status),
        () -> assertTrue(body.contains("<collected-errors"), "collected errors should be serialized"),
        () -> assertTrue(body.contains("first collected"), "collected error message should be present")
    );
  }

  @Test
  void handle_legacyFormat_jsonExpected_stillEmitsProblemJson() throws Exception {
    // berlioz.errors.problem=false only restores the legacy XML/HTML output; there was never a
    // legacy JSON representation, so a JSON-expecting request still gets problem+json.
    HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 404)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "Resource not found")
        .attribute(ErrorHandlerServlet.BERLIOZ_ERROR_MEDIA_TYPE, "application/json")
        .build();
    ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
    new ErrorHandlerServlet().handle(req, res.build());
    String body = res.content();
    assertAll(
        () -> assertEquals(404, res.status),
        () -> assertEquals("application/problem+json;charset=UTF-8", res.contentType),
        () -> assertTrue(body.startsWith("{"), "should be a JSON document"),
        () -> assertTrue(body.contains("Resource not found"), "detail should be present")
    );
  }

  } // end WithLegacyFormat

  @Test
  void privateFallbackHelpersProduceSafeValues() throws Exception {
    Method fallbackProblemXml = ErrorHandlerServlet.class.getDeclaredMethod("fallbackProblemXml", int.class);
    fallbackProblemXml.setAccessible(true);
    Method replaceAutoURI = ErrorHandlerServlet.class.getDeclaredMethod("replaceAutoURI",
        String.class, String.class, String.class);
    replaceAutoURI.setAccessible(true);

    String problem = (String) fallbackProblemXml.invoke(null, 500);
    String forward = (String) replaceAutoURI.invoke(null, "/context/errors/not-found.auto", ".json", "/context");
    String noDot = (String) replaceAutoURI.invoke(null, "/context/errors/not-found", ".html", "/context");
    String rootContext = (String) replaceAutoURI.invoke(null, "/errors/not-found", ".html", "");

    assertAll(
        () -> assertTrue(problem.contains("<problem"), "fallback problem should be serialized"),
        () -> assertTrue(problem.contains("Unable to serialize problem details."), "fallback detail should be present"),
        () -> assertEquals("/errors/not-found.json", forward),
        () -> assertEquals("/errors/not-found.html", noDot, "the context must not be repeated in the forward path"),
        () -> assertEquals("/errors/not-found.html", rootContext)
    );
  }

  // Problem format (opt-in: berlioz.errors.problem = true)
  //
  // The problem XSLT template renders to HTML without embedding the original XML, so assertions
  // target the rendered HTML structure (heading, message paragraph, type URN in <code>).

  @Tag("error-samples")
  @Nested
  @SuppressWarnings("removal") // ERROR_PROBLEM_FORMAT removed in 1.0; test covers migration escape hatch
  class WithProblemFormat {

    @BeforeEach
    void enable() throws Exception { setOption(BerliozOption.ERROR_PROBLEM_FORMAT, true); }

    @AfterEach
    void disable() throws Exception { setOption(BerliozOption.ERROR_PROBLEM_FORMAT, false); }

    @Test
    void handle_problemFormat_404_emitsProblemXml() throws Exception {
      HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 404)
          .attribute(RequestDispatcher.ERROR_MESSAGE, "Resource not found")
          .build();
      ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
      new ErrorHandlerServlet().handle(req, res.build());
      String body = res.content();
      writePreview("integration-problem-not-found-404", body);
      assertAll(
          () -> assertEquals(404, res.status),
          () -> assertEquals("text/html;charset=UTF-8", res.contentType),
          () -> assertTrue(body.contains("404 - Not Found"),            "status and title should appear in heading"),
          () -> assertTrue(body.contains("Resource not found"),          "detail should appear as message"),
          () -> assertTrue(body.contains("urn:berlioz:problem:not-found"), "type URN should be present"),
          () -> assertFalse(body.contains("<client-error"),              "legacy root element must not appear")
      );
    }

    @Test
    void handle_problemFormat_500_emitsProblemXml() throws Exception {
      HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
          .attribute(RequestDispatcher.ERROR_MESSAGE, "Unexpected error")
          .build();
      ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
      new ErrorHandlerServlet().handle(req, res.build());
      String body = res.content();
      writePreview("integration-problem-server-error-500", body);
      assertAll(
          () -> assertEquals(500, res.status),
          () -> assertEquals("text/html;charset=UTF-8", res.contentType),
          () -> assertTrue(body.contains("500 - Internal Server Error"),  "status and title should appear in heading"),
          () -> assertTrue(body.contains("Unexpected error"),             "detail should appear as message"),
          () -> assertTrue(body.contains("urn:berlioz:problem:"),         "type URN should be present"),
          () -> assertFalse(body.contains("<server-error"),               "legacy root element must not appear")
      );
    }

    @Test
    void handle_problemFormat_405_includesMethodNotAllowedType() throws Exception {
      HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 405)
          .attribute(RequestDispatcher.ERROR_MESSAGE, "Only GET is allowed")
          .build();
      ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
      new ErrorHandlerServlet().handle(req, res.build());
      String body = res.content();
      writePreview("integration-problem-method-not-allowed-405", body);
      assertAll(
          () -> assertEquals(405, res.status),
          () -> assertEquals("text/html;charset=UTF-8", res.contentType),
          () -> assertTrue(body.contains("urn:berlioz:problem:method-not-allowed"), "type URN should name the problem")
      );
    }

    @Test
    void handle_problemFormat_401_emitsValidProblemDocument() throws Exception {
      HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 401)
          .attribute(RequestDispatcher.ERROR_MESSAGE, "Authentication required")
          .build();
      ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
      new ErrorHandlerServlet().handle(req, res.build());
      String body = res.content();
      assertAll(
          () -> assertEquals(401, res.status),
          () -> assertEquals("text/html;charset=UTF-8", res.contentType),
          () -> assertTrue(body.contains("401 - Unauthorized"), "status and title should appear in heading"),
          () -> assertTrue(body.contains("Authentication required"), "detail should appear as message"),
          () -> assertTrue(body.contains("urn:berlioz:problem:error"), "generic problem type should be present")
      );
    }

    // Resolved media type (BERLIOZ_ERROR_MEDIA_TYPE) takes precedence over URL extension

    @Test
    void handle_resolvedMediaTypeJson_emitsProblemJsonRegardlessOfExtension() throws Exception {
      HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 404)
          .attribute(RequestDispatcher.ERROR_MESSAGE, "Resource not found")
          .attribute(ErrorHandlerServlet.BERLIOZ_ERROR_MEDIA_TYPE, "application/json")
          .build();
      ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
      new ErrorHandlerServlet().handle(req, res.build());
      String body = res.content();
      assertAll(
          () -> assertEquals(404, res.status),
          () -> assertEquals("application/problem+json;charset=UTF-8", res.contentType),
          () -> assertTrue(body.startsWith("{"), "should be a JSON document"),
          () -> assertTrue(body.contains("\"status\":404") || body.contains("\"status\": 404"),
              "status should be present"),
          () -> assertTrue(body.contains("Resource not found"), "detail should be present")
      );
    }

    @Test
    void handle_extensionJson_emitsProblemJsonWhenNoResolvedMediaType() throws Exception {
      HttpServletRequest req = ServletTestSupport.request().uri("/test.json")
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
          .attribute(RequestDispatcher.ERROR_MESSAGE, "Unexpected error")
          .build();
      ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
      new ErrorHandlerServlet().handle(req, res.build());
      String body = res.content();
      assertAll(
          () -> assertEquals(500, res.status),
          () -> assertEquals("application/problem+json;charset=UTF-8", res.contentType),
          () -> assertTrue(body.startsWith("{"), "should be a JSON document")
      );
    }

    @Test
    void handle_sourceExtension_returnsRawXmlWhenNoResolvedMediaType() throws Exception {
      HttpServletRequest req = ServletTestSupport.request().uri("/test.src")
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
          .attribute(RequestDispatcher.ERROR_MESSAGE, "Unexpected error")
          .build();
      ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();

      new ErrorHandlerServlet().handle(req, res.build());

      assertAll(
          () -> assertEquals("application/xml;charset=UTF-8", res.contentType),
          () -> assertTrue(res.content().contains("<problem")),
          () -> assertFalse(res.content().contains("<html"))
      );
    }

    @Test
    void handle_unknownDocumentExtension_returnsHtmlWhenNoResolvedMediaType() throws Exception {
      HttpServletRequest req = ServletTestSupport.request().uri("/report.pdf")
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 404)
          .attribute(RequestDispatcher.ERROR_MESSAGE, "Report not found")
          .build();
      ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();

      new ErrorHandlerServlet().handle(req, res.build());

      assertAll(
          () -> assertEquals("text/html;charset=UTF-8", res.contentType),
          () -> assertTrue(res.content().contains("Report not found"))
      );
    }

    @Test
    void handle_resolvedMediaTypeXml_overridesJsonExtension() throws Exception {
      HttpServletRequest req = ServletTestSupport.request().uri("/test.json")
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
          .attribute(RequestDispatcher.ERROR_MESSAGE, "Unexpected error")
          .attribute(ErrorHandlerServlet.BERLIOZ_ERROR_MEDIA_TYPE, "application/xml")
          .build();
      ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
      new ErrorHandlerServlet().handle(req, res.build());
      String body = res.content();
      assertAll(
          () -> assertEquals(500, res.status),
          () -> assertEquals("application/xml;charset=UTF-8", res.contentType),
          () -> assertTrue(body.contains("<problem"), "should be the XML problem document")
      );
    }

    @Test
    void handle_resolvedMediaTypeXml_overridesHtmlExtension() throws Exception {
      // Service configured with content-type application/xml but mapped via a .html URL pattern:
      // the raw XML problem document must be returned, not an HTML-rendered page.
      HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
          .attribute(RequestDispatcher.ERROR_MESSAGE, "Unexpected error")
          .attribute(ErrorHandlerServlet.BERLIOZ_ERROR_MEDIA_TYPE, "application/xml")
          .build();
      ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
      new ErrorHandlerServlet().handle(req, res.build());
      String body = res.content();
      assertAll(
          () -> assertEquals(500, res.status),
          () -> assertEquals("application/xml;charset=UTF-8", res.contentType),
          () -> assertTrue(body.contains("<problem"), "should be the raw XML problem document"),
          () -> assertFalse(body.contains("<html"), "must not be HTML-rendered")
      );
    }

    @Test
    void handle_resolvedMediaTypeHtml_overridesXmlExtension() throws Exception {
      // Service configured with content-type text/html but mapped via a .xml URL pattern:
      // the HTML failsafe rendering must be used, not raw XML.
      HttpServletRequest req = ServletTestSupport.request().uri("/test.xml")
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
          .attribute(RequestDispatcher.ERROR_MESSAGE, "Unexpected error")
          .attribute(ErrorHandlerServlet.BERLIOZ_ERROR_MEDIA_TYPE, "text/html")
          .build();
      ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
      new ErrorHandlerServlet().handle(req, res.build());
      String body = res.content();
      assertAll(
          () -> assertEquals(500, res.status),
          () -> assertEquals("text/html;charset=UTF-8", res.contentType),
          () -> assertTrue(body.contains("Unexpected error"), "detail should appear as message")
      );
    }

    @Test
    void handle_originatingBerliozRegistration_resolvesConfiguredJsonMediaType() throws Exception {
      ServletRegistration registration = servletRegistration(BerliozServlet.class.getName(),
          Set.of("*.json"), Map.of("content-type", "application/json;charset=utf-8"));
      ServletContext context = servletContext(Map.of("BerliozJSON", registration));
      HttpServletRequest req = ServletTestSupport.request().uri("/test.html").servletContext(context)
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
          .attribute(RequestDispatcher.ERROR_MESSAGE, "Unexpected error")
          .attribute(RequestDispatcher.ERROR_SERVLET_NAME, "BerliozJSON")
          .build();
      ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();

      new ErrorHandlerServlet().handle(req, res.build());

      assertAll(
          () -> assertEquals(500, res.status),
          () -> assertEquals("application/problem+json;charset=UTF-8", res.contentType),
          () -> assertTrue(res.content().startsWith("{"))
      );
    }

    @Test
    void handle_nonBerliozRegistration_doesNotTrustContentTypeInitParameter() throws Exception {
      ServletRegistration registration = servletRegistration("example.OtherServlet",
          Set.of("*.json"), Map.of("content-type", "application/json"));
      ServletContext context = servletContext(Map.of("Other", registration));
      HttpServletRequest req = ServletTestSupport.request().uri("/test.html").servletContext(context)
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
          .attribute(RequestDispatcher.ERROR_MESSAGE, "Unexpected error")
          .attribute(RequestDispatcher.ERROR_SERVLET_NAME, "Other")
          .build();
      ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();

      new ErrorHandlerServlet().handle(req, res.build());

      assertEquals("text/html;charset=UTF-8", res.contentType);
    }
  }

  // Detail level: standard (exception summary only, no headers/parameters)

  @SuppressWarnings("removal") // ERROR_PROBLEM_FORMAT removed in 1.0; tests legacy XML detail levels
  @Nested
  class WithStandardDetail {

    @BeforeEach
    void enable() throws Exception {
      setOption(BerliozOption.ERROR_PROBLEM_FORMAT, "false");
      setOption(BerliozOption.ERROR_DETAIL, "standard");
    }

    @AfterEach
    void restore() throws Exception {
      removeOption(BerliozOption.ERROR_PROBLEM_FORMAT);
      removeOption(BerliozOption.ERROR_DETAIL);
    }

    @Tag("error-samples")
    @Test
    void handle_standardDetail_withThrowable_includesExceptionSummaryOnly() throws Exception {
      RuntimeException cause = new RuntimeException("something went wrong");
      HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
          .attribute(RequestDispatcher.ERROR_MESSAGE, "Unexpected error")
          .attribute(RequestDispatcher.ERROR_EXCEPTION, cause)
          .header("X-Forwarded-For", "10.0.0.1")
          .parameter("q", "test")
          .build();
      ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
      new ErrorHandlerServlet().handle(req, res.build());
      String body = res.content();
      writePreview("integration-legacy-server-error-500-standard", body);
      assertAll(
          () -> assertEquals(500, res.status),
          () -> assertTrue(body.contains("http-class=\"server-error\""), "server-error class should be in the embedded XML"),
          () -> assertTrue(body.contains("Unexpected error"),      "error message should be present"),
          () -> assertTrue(body.contains("<exception"),            "exception summary should be present"),
          () -> assertTrue(body.contains("RuntimeException"),      "exception class should be present"),
          () -> assertTrue(body.contains("something went wrong"),  "exception message should be present"),
          () -> assertFalse(body.contains("<stack-trace"),         "stack trace must not appear"),
          () -> assertFalse(body.contains("<http-headers"),        "HTTP headers must not appear"),
          () -> assertFalse(body.contains("<http-parameters"),     "HTTP parameters must not appear")
      );
    }

    @Test
    void handle_standardDetail_withoutThrowable_emitsNoExceptionElement() throws Exception {
      HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 404)
          .attribute(RequestDispatcher.ERROR_MESSAGE, "Resource not found")
          .header("Accept", "text/html")
          .build();
      ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
      new ErrorHandlerServlet().handle(req, res.build());
      String body = res.content();
      assertAll(
          () -> assertEquals(404, res.status),
          () -> assertTrue(body.contains("Resource not found"),  "message should be present"),
          () -> assertFalse(body.contains("<exception"),         "exception element must not appear when no throwable"),
          () -> assertFalse(body.contains("<http-headers"),      "HTTP headers must not appear"),
          () -> assertFalse(body.contains("<http-parameters"),   "HTTP parameters must not appear")
      );
    }
  }

  // Detail level: minimal (status, title, message only)

  @SuppressWarnings("removal") // ERROR_PROBLEM_FORMAT removed in 1.0; tests legacy XML detail levels
  @Nested
  class WithMinimalDetail {

    @BeforeEach
    void enable() throws Exception {
      setOption(BerliozOption.ERROR_PROBLEM_FORMAT, "false");
      setOption(BerliozOption.ERROR_DETAIL, "minimal");
    }

    @AfterEach
    void restore() throws Exception {
      removeOption(BerliozOption.ERROR_PROBLEM_FORMAT);
      removeOption(BerliozOption.ERROR_DETAIL);
    }

    @Tag("error-samples")
    @Test
    void handle_minimalDetail_suppressesAllDiagnostics() throws Exception {
      RuntimeException cause = new RuntimeException("something went wrong");
      HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
          .attribute(RequestDispatcher.ERROR_MESSAGE, "Unexpected error")
          .attribute(RequestDispatcher.ERROR_EXCEPTION, cause)
          .header("X-Forwarded-For", "10.0.0.1")
          .parameter("q", "test")
          .build();
      ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
      new ErrorHandlerServlet().handle(req, res.build());
      String body = res.content();
      writePreview("integration-legacy-server-error-500-minimal", body);
      assertAll(
          () -> assertEquals(500, res.status),
          () -> assertTrue(body.contains("http-class=\"server-error\""), "server-error class should be in the embedded XML"),
          () -> assertTrue(body.contains("Unexpected error"),   "error message should be present"),
          () -> assertFalse(body.contains("<exception"),        "exception element must not appear"),
          () -> assertFalse(body.contains("<stack-trace"),      "stack trace must not appear"),
          () -> assertFalse(body.contains("<http-headers"),     "HTTP headers must not appear"),
          () -> assertFalse(body.contains("<http-parameters"),  "HTTP parameters must not appear")
      );
    }

    @Test
    void handle_minimalDetail_404_suppressesAllDiagnostics() throws Exception {
      HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 404)
          .attribute(RequestDispatcher.ERROR_MESSAGE, "Resource not found")
          .header("Accept", "text/html")
          .parameter("id", "42")
          .build();
      ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
      new ErrorHandlerServlet().handle(req, res.build());
      String body = res.content();
      assertAll(
          () -> assertEquals(404, res.status),
          () -> assertTrue(body.contains("Resource not found"),  "message should be present"),
          () -> assertFalse(body.contains("<exception"),         "exception element must not appear"),
          () -> assertFalse(body.contains("<http-headers"),      "HTTP headers must not appear"),
          () -> assertFalse(body.contains("<http-parameters"),   "HTTP parameters must not appear")
      );
    }
  }

  // resolveErrorStylesheet() — unit tests for the fallback chain

  @Nested
  class ResolveErrorStylesheet {

    @AfterEach
    void clearStylesheet() throws ReflectiveOperationException {
      setOption(BerliozOption.ERROR_STYLESHEET, "");
    }

    @Test
    void resolveErrorStylesheet_defaultEmpty_returnsFailsafe() {
      URL url = ErrorHandlerServlet.resolveErrorStylesheet();
      assertNotNull(url, "Should return the built-in failsafe URL when no option is set");
      assertTrue(url.toString().contains("failsafe-error-html.xsl"), "URL should point to the classpath failsafe");
    }

    @Test
    void resolveErrorStylesheet_nonExistentPath_fallsBackToFailsafe() throws ReflectiveOperationException {
      setOption(BerliozOption.ERROR_STYLESHEET, "xslt/does-not-exist.xsl");
      URL url = ErrorHandlerServlet.resolveErrorStylesheet();
      assertNotNull(url, "Should fall back to built-in failsafe when custom file is missing");
      assertTrue(url.toString().contains("failsafe-error-html.xsl"), "Fallback URL should be the classpath failsafe");
    }

    @Test
    void resolveErrorStylesheet_configuredWithoutWebInf_fallsBackToFailsafe() throws ReflectiveOperationException {
      setWebInf(null);
      setOption(BerliozOption.ERROR_STYLESHEET, "xslt/error.xsl");
      URL url = ErrorHandlerServlet.resolveErrorStylesheet();
      assertNotNull(url, "Should fall back to built-in failsafe when WEB-INF is unavailable");
      assertTrue(url.toString().contains("failsafe-error-html.xsl"), "Fallback URL should be the classpath failsafe");
    }

    @Test
    void resolveErrorStylesheet_customFile_returnsCustomUrl(@TempDir File tempDir) throws Exception {
      // Write a minimal XSLT to the temp directory (simulating WEB-INF)
      File xsl = new File(tempDir, "error.xsl");
      Files.writeString(xsl.toPath(),
          "<?xml version=\"1.0\"?><xsl:stylesheet version=\"1.0\" xmlns:xsl=\"http://www.w3.org/1999/XSL/Transform\"><xsl:template match=\"/\"><html/></xsl:template></xsl:stylesheet>");

      setWebInf(tempDir);
      setOption(BerliozOption.ERROR_STYLESHEET, "error.xsl");
      try {
        URL url = ErrorHandlerServlet.resolveErrorStylesheet();
        assertNotNull(url, "Should return the custom stylesheet URL");
        assertEquals(xsl.toURI().toURL(), url, "URL should point to the custom file");
      } finally {
        setWebInf(null);
      }
    }

    @Test
    void handle_withCustomStylesheet_producesHtml(@TempDir File tempDir) throws Exception {
      // A minimal identity-to-HTML stylesheet
      File xsl = new File(tempDir, "error.xsl");
      Files.writeString(xsl.toPath(),
          "<?xml version=\"1.0\"?><xsl:stylesheet version=\"1.0\" xmlns:xsl=\"http://www.w3.org/1999/XSL/Transform\">"
          + "<xsl:template match=\"/\"><html><body>CUSTOM</body></html></xsl:template></xsl:stylesheet>");

      setWebInf(tempDir);
      setOption(BerliozOption.ERROR_STYLESHEET, "error.xsl");
      try {
        HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
            .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
            .attribute(RequestDispatcher.ERROR_MESSAGE, "Test error")
            .build();
        ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
        new ErrorHandlerServlet().handle(req, res.build());
        String body = res.content();
        assertAll(
            () -> assertEquals(500, res.status),
            () -> assertEquals("text/html;charset=UTF-8", res.contentType),
            () -> assertTrue(body.contains("CUSTOM"), "Custom stylesheet output should appear")
        );
      } finally {
        setWebInf(null);
      }
    }

    @Test
    void handleTerminal_ignoresCustomStylesheet(@TempDir File tempDir) throws Exception {
      File xsl = new File(tempDir, "error.xsl");
      Files.writeString(xsl.toPath(),
          "<xsl:stylesheet version=\"1.0\" xmlns:xsl=\"http://www.w3.org/1999/XSL/Transform\">"
          + "<xsl:template match=\"/\"><html>CUSTOM_ONLY</html></xsl:template></xsl:stylesheet>");
      setWebInf(tempDir);
      setOption(BerliozOption.ERROR_STYLESHEET, "error.xsl");
      try {
        HttpServletRequest req = ServletTestSupport.request().uri("/failure.auto")
            .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
            .attribute(RequestDispatcher.ERROR_MESSAGE, "Original terminal failure")
            .build();
        ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
        ErrorHandlerServlet.handleTerminal(req, res.build());
        assertEquals("text/html;charset=UTF-8", res.contentType);
        assertTrue(res.content().contains("Original terminal failure"));
        assertFalse(res.content().contains("CUSTOM_ONLY"));
      } finally {
        setWebInf(null);
      }
    }

    @Test
    void handle_withBrokenCustomStylesheet_retriesBuiltInStylesheet(@TempDir File tempDir) throws Exception {
      File xsl = new File(tempDir, "error.xsl");
      Files.writeString(xsl.toPath(),
          "<?xml version=\"1.0\"?><xsl:stylesheet version=\"1.0\" xmlns:xsl=\"http://www.w3.org/1999/XSL/Transform\">"
          + "<xsl:template match=\"/\"><xsl:value-of select=\"(\"/></xsl:template></xsl:stylesheet>");

      setWebInf(tempDir);
      setOption(BerliozOption.ERROR_STYLESHEET, "error.xsl");
      try {
        HttpServletRequest req = ServletTestSupport.request().uri("/test.html")
            .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
            .attribute(RequestDispatcher.ERROR_MESSAGE, "Original failure")
            .build();
        ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();

        new ErrorHandlerServlet().handle(req, res.build());

        assertAll(
            () -> assertEquals(500, res.status),
            () -> assertEquals("text/html;charset=UTF-8", res.contentType),
            () -> assertTrue(res.content().contains("Original failure")),
            () -> assertEquals("no-store", res.header("Cache-Control"))
        );
      } finally {
        setWebInf(null);
      }
    }
  }

  @Test
  void handle_autoLoop_usesEffectiveDefaultExtension() throws Exception {
    ErrorHandlerServlet servlet = new ErrorHandlerServlet();
    servlet.init(servletConfig(servletContext(Map.of()), Map.of("forward-default", ".auto")));
    try {
      HttpServletRequest req = ServletTestSupport.request().uri("/failure.auto")
          .attribute(RequestDispatcher.ERROR_REQUEST_URI, "/original.json")
          .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
          .build();
      ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
      servlet.handle(req, res.build());
      assertEquals(500, res.status);
      assertEquals("text/html;charset=UTF-8", res.contentType);
    } finally {
      servlet.destroy();
    }
  }

  @Test
  void handleTerminal_html_usesBuiltInRendererWithoutDispatch() throws Exception {
    HttpServletRequest req = ServletTestSupport.request().uri("/failure.auto")
        .attribute(RequestDispatcher.ERROR_REQUEST_URI, "/original.html")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 503)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "Terminal failure")
        .build();
    ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();

    ErrorHandlerServlet.handleTerminal(req, res.build());

    assertAll(
        () -> assertEquals(503, res.status),
        () -> assertTrue(res.resetCalled),
        () -> assertEquals("text/html;charset=UTF-8", res.contentType),
        () -> assertTrue(res.content().contains("Terminal failure")),
        () -> assertEquals("no-store", res.header("Cache-Control"))
    );
  }

  @Test
  void handleTerminal_xml_returnsRawProblemDetails() throws Exception {
    HttpServletRequest req = ServletTestSupport.request().uri("/failure.xml")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "XML terminal failure")
        .build();
    ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();

    ErrorHandlerServlet.handleTerminal(req, res.build());

    assertAll(
        () -> assertEquals(500, res.status),
        () -> assertEquals("application/xml;charset=UTF-8", res.contentType),
        () -> assertTrue(res.content().contains("<problem")),
        () -> assertTrue(res.content().contains("XML terminal failure"))
    );
  }

  @Test
  void handleTerminal_resolvedMediaTypeJson_emitsProblemJson() throws Exception {
    HttpServletRequest req = ServletTestSupport.request().uri("/failure.html")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "Terminal JSON failure")
        .attribute(ErrorHandlerServlet.BERLIOZ_ERROR_MEDIA_TYPE, "application/json")
        .build();
    ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();

    ErrorHandlerServlet.handleTerminal(req, res.build());

    assertAll(
        () -> assertEquals(500, res.status),
        () -> assertEquals("application/problem+json;charset=UTF-8", res.contentType),
        () -> assertTrue(res.content().startsWith("{"), "should be a JSON document"),
        () -> assertTrue(res.content().contains("Terminal JSON failure"))
    );
  }

  @Test
  void handleTerminal_extensionJson_emitsProblemJson() throws Exception {
    HttpServletRequest req = ServletTestSupport.request().uri("/failure.json")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
        .attribute(RequestDispatcher.ERROR_MESSAGE, "Terminal JSON failure")
        .build();
    ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();

    ErrorHandlerServlet.handleTerminal(req, res.build());

    assertAll(
        () -> assertEquals(500, res.status),
        () -> assertEquals("application/problem+json;charset=UTF-8", res.contentType),
        () -> assertTrue(res.content().startsWith("{"), "should be a JSON document")
    );
  }

  @Test
  void handleTerminal_committedResponse_isNotModified() throws Exception {
    HttpServletRequest req = ServletTestSupport.request().uri("/failure.html")
        .attribute(RequestDispatcher.ERROR_STATUS_CODE, 500)
        .build();
    ServletTestSupport.ResponseRecorder res = ServletTestSupport.response();
    res.committed = true;

    ErrorHandlerServlet.handleTerminal(req, res.build());

    assertAll(
        () -> assertFalse(res.resetCalled),
        () -> assertEquals(200, res.status),
        () -> assertTrue(res.content().isEmpty())
    );
  }

  // Helpers

  private static void writePreview(String name, String html) throws IOException {
    if (!Boolean.getBoolean("berlioz.generateSamples")) return;
    Path outDir = Paths.get("build/error-samples");
    Files.createDirectories(outDir);
    Files.writeString(outDir.resolve(name + ".html"), html, StandardCharsets.UTF_8);
  }

  private static ServletConfig servletConfig(ServletContext context, Map<String, String> initParameters) {
    return (ServletConfig) Proxy.newProxyInstance(
        ServletConfig.class.getClassLoader(),
        new Class<?>[]{ServletConfig.class},
        (proxy, method, args) -> {
          if ("getServletName".equals(method.getName())) return "error";
          if ("getServletContext".equals(method.getName())) return context;
          if ("getInitParameter".equals(method.getName())) return initParameters.get(args[0]);
          return ServletTestSupport.defaultValue(method.getReturnType());
        });
  }

  private static ServletContext servletContext(Map<String, ServletRegistration> registrations) {
    return (ServletContext) Proxy.newProxyInstance(
        ServletContext.class.getClassLoader(),
        new Class<?>[]{ServletContext.class},
        (proxy, method, args) -> {
          if ("getServletRegistrations".equals(method.getName())) return registrations;
          if ("getServletRegistration".equals(method.getName())) return registrations.get(args[0]);
          return ServletTestSupport.defaultValue(method.getReturnType());
        });
  }

  private static ServletRegistration servletRegistration(String className, Set<String> mappings,
      Map<String, String> initParameters) {
    return (ServletRegistration) Proxy.newProxyInstance(
        ServletRegistration.class.getClassLoader(),
        new Class<?>[]{ServletRegistration.class},
        (proxy, method, args) -> {
          if ("getClassName".equals(method.getName())) return className;
          if ("getMappings".equals(method.getName())) return mappings;
          if ("getInitParameter".equals(method.getName())) return initParameters.get(args[0]);
          if ("getInitParameters".equals(method.getName())) return initParameters;
          return ServletTestSupport.defaultValue(method.getReturnType());
        });
  }

  @SuppressWarnings("unchecked")
  private static Set<String> extensions(ErrorHandlerServlet servlet, String fieldName)
      throws ReflectiveOperationException {
    Field field = ErrorHandlerServlet.class.getDeclaredField(fieldName);
    field.setAccessible(true);
    return Set.copyOf((Set<String>) field.get(servlet));
  }

  private static void setOption(BerliozOption option, boolean value) throws ReflectiveOperationException {
    AtomicReference<Map<String, String>> ref = settingsRef();
    ref.compareAndSet(null, new HashMap<>());
    Map<String, String> settings = ref.get();
    if (value) settings.put(option.property(), "true");
    else settings.remove(option.property());
  }

  private static void setOption(BerliozOption option, String value) throws ReflectiveOperationException {
    AtomicReference<Map<String, String>> ref = settingsRef();
    ref.compareAndSet(null, new HashMap<>());
    ref.get().put(option.property(), value);
  }

  private static void removeOption(BerliozOption option) throws ReflectiveOperationException {
    settingsRef().get().remove(option.property());
  }

  @SuppressWarnings("unchecked")
  private static AtomicReference<Map<String, String>> settingsRef() throws ReflectiveOperationException {
    Field f = GlobalSettings.class.getDeclaredField("SETTINGS");
    f.setAccessible(true);
    return (AtomicReference<Map<String, String>>) f.get(null);
  }

  private static void setWebInf(File dir) throws ReflectiveOperationException {
    Field f = GlobalSettings.class.getDeclaredField("ENV");
    f.setAccessible(true);
    if (dir == null) {
      ((AtomicReference<?>) f.get(null)).set(null);
    } else {
      GlobalSettings.setup(dir);
    }
  }
}
