package org.pageseeder.berlioz.deployment;

import com.google.gson.*;
import org.eclipse.jetty.server.Server;
import org.eclipse.jetty.server.ServerConnector;
import org.eclipse.jetty.ee8.webapp.WebAppContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.w3c.dom.*;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathFactory;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Socket;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Duration;
import java.util.*;
import java.util.zip.*;
import org.xml.sax.SAXException;

import static org.junit.jupiter.api.Assertions.*;

/** Exercises real packaged deployment: the runner cannot load Berlioz or fixture classes. */
@Timeout(60)
class PackagedOverlayTest {
  /** An address outside the control network: Berlioz does not look for control parameters, which would read the form. */
  private static final String WITHOUT_CONTROL = "203.0.113.1";

  @TempDir Path temporary;
  private Server server;
  private WebAppContext application;
  private URI base;
  private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

  private void start(boolean classpathOnly) throws Exception {
    start(classpathOnly, "/");
  }

  private void start(boolean classpathOnly, String contextPath) throws Exception {
    Path war = Path.of(System.getProperty("overlay.war"));
    if (classpathOnly) {
      Path variant = temporary.resolve("classpath-only.war");
      try (ZipFile source = new ZipFile(war.toFile()); ZipOutputStream target = new ZipOutputStream(Files.newOutputStream(variant))) {
        Enumeration<? extends ZipEntry> entries = source.entries();
        while (entries.hasMoreElements()) {
          ZipEntry entry = entries.nextElement();
          if (entry.getName().equals("WEB-INF/config/services.xml")) continue;
          target.putNextEntry(new ZipEntry(entry.getName()));
          try (var input = source.getInputStream(entry)) { input.transferTo(target); }
          target.closeEntry();
        }
      }
      war = variant;
    }
    server = new Server();
    ServerConnector connector = new ServerConnector(server);
    connector.setHost("127.0.0.1");
    connector.setPort(0);
    server.addConnector(connector);
    application = new WebAppContext();
    application.setContextPath(contextPath);
    application.setWar(war.toAbsolutePath().toString());
    application.setExtractWAR(true);
    application.setTempDirectory(Files.createDirectory(temporary.resolve("jetty")).toFile());
    application.setParentLoaderPriority(false);
    application.setThrowUnavailableOnStartupException(true);
    server.setHandler(application);
    server.start();
    assertTrue(application.isAvailable(), "WAR must deploy successfully");
    base = URI.create("http://127.0.0.1:" + connector.getLocalPort());
  }

  @AfterEach void stop() throws Exception {
    if (server != null) {
      try { server.stop(); } finally { server.destroy(); }
    }
  }

  @Test void runnerClasspathExcludesBerliozAndFixtureClasses() {
    assertThrows(ClassNotFoundException.class, () -> Class.forName("org.pageseeder.berlioz.servlet.BerliozServlet"));
    assertThrows(ClassNotFoundException.class, () -> Class.forName("org.pageseeder.berlioz.fixture.OverlayGenerator"));
  }

  @Test void prefixAndSuffixMappingsShareTheBookRouteAndParameters() throws Exception {
    start(false, "/catalog");
    String query = "?id=7&label=old&title=Les%20Mis%C3%A9rables&tag=history&tag=science";
    JsonObject expected = new JsonObject();
    expected.addProperty("path", "/books/42");
    expected.addProperty("id", "42");
    expected.addProperty("label", "Book 42");
    expected.addProperty("title", "Les Misérables");
    expected.addProperty("tags", "history,science");

    assertEquals(expected, bookXml("/catalog/books/42.xml", query, "", ".xml"));
    assertEquals(expected, bookXml("/catalog/route-check/books/42", query, "/route-check", ""));
    assertEquals(expected, jsonData(get("/catalog/books/42.json" + query).body()));
  }

  private JsonObject bookXml(String path, String query, String prefix, String extension) throws Exception {
    Document document = xml(get(path + query).body());
    XPath xpath = XPathFactory.newInstance().newXPath();
    assertEquals("books", xpath.evaluate("/root/@service", document));
    assertEquals(path, xpath.evaluate("/root/header/location/@path", document));
    assertEquals("/catalog", xpath.evaluate("/root/header/path/@context", document));
    assertEquals(prefix, xpath.evaluate("/root/header/path/@prefix", document));
    assertEquals(extension, xpath.evaluate("/root/header/path/@extension", document));
    assertEquals("/books/42", xpath.evaluate("/root/header/path/@info", document));
    assertEquals("7", xpath.evaluate("/root/header/http-parameters/parameter[@name='id']", document));
    assertEquals("42", xpath.evaluate("/root/header/uri-parameters/parameter[@name='id']", document));
    assertEquals("old", xpath.evaluate("/root/header/http-parameters/parameter[@name='label']", document));
    Element book = (Element) document.getElementsByTagName("book").item(0);
    assertNotNull(book);
    return fromXml(book);
  }

  @Test void discoversJarGeneratorAndExecutesPackagedXsltDependencies() throws Exception {
    start(false);
    Document xml = xml(get("/overlay.xml").body());
    Element overlay = (Element) xml.getElementsByTagName("overlay").item(0);
    assertNotNull(overlay);
    assertEquals("overlay-from-jar", overlay.getAttribute("message"));
    assertEquals("true", overlay.getAttribute("packaged"));
    String html = get("/overlay.html").body();
    assertTrue(html.contains("overlay-from-jar"), html);
    assertTrue(html.contains("imported-from-jar"), html);
    assertTrue(html.contains("included-from-jar"), html);
  }

  @Test void servesPackagedStaticAssetAndRegistersFragmentFilter() throws Exception {
    start(false);
    HttpResponse<String> response = get("/overlay/marker.txt");
    assertEquals("packaged-static-resource\n", response.body());
    assertEquals("active", response.headers().firstValue("X-Overlay-Fragment").orElseThrow());
    assertEquals("active", get("/overlay.xml").headers().firstValue("X-Overlay-Fragment").orElseThrow());
  }

  @Test void filesystemRouteWinsAndWarningIdentifiesBothOrigins() throws Exception {
    start(false);
    String body = get("/conflict.xml").body();
    assertFalse(body.contains("overlay-from-jar"), body);
    String runtime = get("/admin/runtime.json").body();
    List<String> ids = new ArrayList<>();
    jsonData(runtime).getAsJsonArray("liveServices").forEach(s -> ids.add(s.getAsJsonObject().get("id").getAsString()));
    assertTrue(ids.contains("host-conflict"), runtime);
    assertFalse(ids.contains("overlay-conflict"), runtime);
    JsonObject winner = null;
    for (JsonElement service : jsonData(runtime).getAsJsonArray("liveServices")) {
      if (service.getAsJsonObject().get("id").getAsString().equals("host-conflict")) winner = service.getAsJsonObject();
    }
    assertNotNull(winner);
    assertEquals("services.xml", winner.get("source").getAsString());
    JsonArray overridden = winner.getAsJsonArray("overridden");
    assertEquals(1, overridden.size(), runtime);
    JsonObject replaced = overridden.get(0).getAsJsonObject();
    assertEquals("overlay-conflict", replaced.get("service").getAsString());
    assertTrue(replaced.get("source").getAsString().matches("overlay-fixture-.+\\.jar!META-INF/berlioz/services\\.xml"), runtime);
    assertEquals("/conflict", replaced.get("pattern").getAsString());
    Document sources = xml(get("/admin/sources.xml").body());
    NodeList warnings = sources.getElementsByTagName("warning");
    assertTrue(warnings.getLength() > 0);
    String warning = warnings.item(0).getTextContent();
    assertTrue(warning.contains("overlay-fixture"), warning);
    assertTrue(warning.contains("META-INF/berlioz/services.xml"), warning);
    assertTrue(warning.contains("from services.xml overrides"), warning);
    assertTrue(warning.contains("host-conflict"), warning);
    assertTrue(warning.contains("overlay-conflict"), warning);
  }

  @Test void diagnosticsDescribeDeployedServletsAndAgreeAcrossFormats() throws Exception {
    start(false);
    JsonArray servlets = diagnostic("config", "berlioz-config");
    assertEquals(4, servlets.size());
    JsonObject lazy = servlets.get(2).getAsJsonObject();
    assertEquals("BerliozLazy", lazy.get("name").getAsString());
    assertEquals(JsonParser.parseString("[\"*.lazy\"]"), lazy.get("mappings"));
    assertFalse(lazy.get("initialised").getAsBoolean());
    assertNull(lazy.get("mediaType"));
    assertEquals("BerliozHTML", servlets.get(0).getAsJsonObject().get("name").getAsString());
    JsonObject html = servlets.get(0).getAsJsonObject();
    assertEquals(JsonParser.parseString("[\"*.html\"]"), html.get("mappings"));
    assertEquals("text/html", html.get("mediaType").getAsString());
    assertEquals("manual", html.get("xsltCache").getAsString());
    assertEquals("classpath:overlay/xslt/main.xsl", html.getAsJsonObject("stylesheet").get("path").getAsString());
    get("/overlay.lazy");
    JsonObject initialised = diagnostic("config", "berlioz-config").get(2).getAsJsonObject();
    assertNull(initialised.get("initialised"));
    assertNotNull(initialised.get("mediaType"));
    get("/overlay.html");
    JsonObject selected = diagnostic("config", "berlioz-config").get(0).getAsJsonObject()
        .getAsJsonObject("stylesheet").getAsJsonArray("selections").get(0).getAsJsonObject();
    assertEquals("global", selected.get("name").getAsString());
    assertEquals("classpath", selected.get("source").getAsString());
    assertEquals("classpath:overlay/xslt/main.xsl", selected.get("path").getAsString());
    JsonObject config = jsonData(get("/admin/config.json").body());
    assertTrue(config.getAsJsonObject("container").get("serverInfo").getAsString().startsWith("jetty/"));
    assertEquals("4.0", config.getAsJsonObject("container").get("servletApi").getAsString());
    assertNotNull(config.getAsJsonObject("xsltProcessor").get("factory"));
    JsonArray errors = diagnostic("errors", "error-handler-config");
    assertEquals(1, errors.size());
    JsonObject error = errors.get(0).getAsJsonObject();
    assertEquals("ErrorHandlerServlet", error.get("name").getAsString());
    assertEquals(JsonParser.parseString("[\"*.error\"]"), error.get("mappings"));
    assertEquals("discovered", error.getAsJsonObject("forward").get("source").getAsString());
    assertEquals(JsonParser.parseString("[\"html\",\"json\",\"lazy\",\"xml\"]"), error.getAsJsonObject("forward").get("extensions"));
  }

  @Test void malformedReloadRetainsCompleteRegistryAndRecovers() throws Exception {
    start(false);
    get("/overlay.xml");
    String warningsBefore = get("/admin/sources.xml").body();
    Path services = Path.of(application.getServletContext().getRealPath("/WEB-INF/config/services.xml"));
    String valid = Files.readString(services);
    Files.writeString(services, valid
        .replace("org.pageseeder.berlioz.generator.NoContent", "org.pageseeder.berlioz.fixture.OverlayGenerator")
        .replace("</services></service-config>", "<broken>"));
    assertTrue(get("/overlay.xml?reload-services=true").body().contains("overlay-from-jar"));
    assertFalse(get("/conflict.xml").body().contains("overlay-from-jar"));
    assertEquals("reload-failed", jsonData(get("/admin/runtime.json").body()).get("loadStatus").getAsString());
    Document before = xml(warningsBefore);
    Document after = xml(get("/admin/sources.xml").body());
    assertEquals(before.getElementsByTagName("warning").item(0).getTextContent(),
        after.getElementsByTagName("warning").item(0).getTextContent());
    Files.writeString(services, valid);
    get("/overlay.xml?reload-services=true");
    assertEquals("ready", jsonData(get("/admin/runtime.json").body()).get("loadStatus").getAsString());
  }

  @Test void startsWithoutFilesystemServiceConfiguration() throws Exception {
    start(true);
    assertNull(application.getServletContext().getResource("/WEB-INF/config/services.xml"));
    assertTrue(get("/overlay.xml").body().contains("overlay-from-jar"));
    assertTrue(get("/conflict.xml").body().contains("overlay-from-jar"));
    assertEquals("ready", jsonData(get("/admin/runtime.json").body()).get("loadStatus").getAsString());
  }

  @Test void redirectFilterSendsPathLocationUnchanged() throws Exception {
    start(false);
    HttpResponse<String> response = client.send(HttpRequest.newBuilder(base.resolve("/old"))
        .timeout(Duration.ofSeconds(10)).header("X-Forwarded-Proto", "https").GET().build(),
        HttpResponse.BodyHandlers.ofString());
    assertEquals(302, response.statusCode(), response.body());
    // The container must not make it absolute: the client resolves it against the URL it requested
    assertEquals("/overlay.html", response.headers().firstValue("Location").orElseThrow());
  }

  @Test void errorPageKeepsStatusWhenClientExpectsContinue() throws Exception {
    start(false);
    for (int status : new int[]{404, 410}) {
      HttpResponse<String> response = refuse(status, "field=value", true);
      assertEquals(status, response.statusCode(), response.body());
    }
  }

  @Test void errorPageWithQueryKeepsStatusAndOriginalParameters() throws Exception {
    start(false);
    for (int status : new int[]{409, 411}) {
      HttpResponse<String> response = refuse(status, "field=value", true);
      String body = response.body();
      assertEquals(status, response.statusCode(), body);
      Element header = (Element) xml(body).getElementsByTagName("http-parameters").item(0);
      assertNotNull(header, body);
      NodeList parameters = header.getElementsByTagName("parameter");
      List<String> values = new ArrayList<>();
      for (int i = 0; i < parameters.getLength(); i++) {
        Element parameter = (Element) parameters.item(i);
        values.add(parameter.getAttribute("name") + "=" + parameter.getTextContent());
      }
      assertEquals(List.of("extra=1", "task=9", "task=1", "task=2"), values, body);
    }
  }

  @Test void errorPageKeepsStatusThroughRedirectFilter() throws Exception {
    start(false);
    HttpResponse<String> response = refuse(423, "field=value", true);
    assertEquals(423, response.statusCode(), response.body());
  }

  @Test void errorPageKeepsStatusWhenFormIsOverContainerLimit() throws Exception {
    start(false);
    // A low limit: the server closes the connection before a client sends a large form entirely
    application.setMaxFormContentSize(100);
    for (int status : new int[]{404, 410}) {
      HttpResponse<String> response = refuse(status, "field=" + "x".repeat(1_000), false);
      assertEquals(status, response.statusCode(), response.body());
    }
  }

  @Test void errorPageExposesOnlyQueryStringParameters() throws Exception {
    start(false);
    String body = refuse(404, "field=value", false).body();
    Document xml = xml(body);
    for (String parent : List.of("http-parameters", "parameters")) {
      NodeList parameters = ((Element) xml.getElementsByTagName(parent).item(0)).getElementsByTagName("parameter");
      assertEquals(2, parameters.getLength(), body);
      assertEquals("1", parameters.item(0).getTextContent(), body);
      assertEquals("2", parameters.item(1).getTextContent(), body);
    }
    assertFalse(body.contains("field"), body);
  }

  @Test void internalErrorExposesOnlyQueryStringParameters() throws Exception {
    start(false);
    // The legacy format with full details lists the parameters
    Path config = Path.of(application.getServletContext().getRealPath("/WEB-INF/config/config.properties"));
    Files.writeString(config, "\nberlioz.errors.problem=false\nberlioz.errors.detail=full\n", StandardOpenOption.APPEND);
    get("/overlay.xml?berlioz-reload=config");
    HttpResponse<String> response = post("/missing.xml?task=1&task=2", "task=form-value&field=form-value", false);
    String body = response.body();
    assertEquals(404, response.statusCode(), body);
    NodeList parameters = ((Element) xml(body).getElementsByTagName("http-parameters").item(0)).getElementsByTagName("parameter");
    List<String> values = new ArrayList<>();
    for (int i = 0; i < parameters.getLength(); i++) {
      Element parameter = (Element) parameters.item(i);
      values.add(parameter.getAttribute("name") + "=" + parameter.getAttribute("value"));
    }
    assertEquals(List.of("task=1", "task=2"), values, body);
  }

  @Test void internalErrorKeepsStatusWhenClientExpectsContinue() throws Exception {
    start(false);
    // Rendering the error must not make the container ask for the form, with or without a query string
    assertMissingWithUnreadForm("/missing.xml?task=1");
    assertMissingWithUnreadForm("/missing.xml");
  }

  @Test void internalErrorKeepsStatusWhenFormIsOverContainerLimit() throws Exception {
    start(false);
    application.setMaxFormContentSize(100);
    HttpResponse<String> response = client.send(HttpRequest.newBuilder(base.resolve("/missing.xml?task=1"))
        .version(HttpClient.Version.HTTP_1_1).timeout(Duration.ofSeconds(10))
        .header("Content-Type", "application/x-www-form-urlencoded").header("X-Forwarded-For", WITHOUT_CONTROL)
        .POST(HttpRequest.BodyPublishers.ofString("field=" + "x".repeat(1_000))).build(),
        HttpResponse.BodyHandlers.ofString());
    assertEquals(404, response.statusCode(), response.body());
  }

  /** Posts a form to a missing service, and checks that the server answers without asking for the body. */
  private void assertMissingWithUnreadForm(String path) throws IOException {
    String form = "field=form-value";
    try (Socket socket = new Socket(base.getHost(), base.getPort())) {
      socket.setSoTimeout(10_000);
      OutputStream out = socket.getOutputStream();
      out.write(("POST " + path + " HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n"
          + "X-Forwarded-For: " + WITHOUT_CONTROL + "\r\nExpect: 100-continue\r\n"
          + "Content-Type: application/x-www-form-urlencoded\r\nContent-Length: " + form.length() + "\r\n\r\n")
          .getBytes(StandardCharsets.US_ASCII));
      out.flush();
      InputStream in = socket.getInputStream();
      String head = readHead(in);
      assertTrue(head.startsWith("HTTP/1.1 404 "), head);
    }
  }

  /** Reads the status line and headers of a response, up to the empty line. */
  private static String readHead(InputStream in) throws IOException {
    StringBuilder head = new StringBuilder();
    while (head.indexOf("\r\n\r\n") < 0) {
      int c = in.read();
      if (c < 0) break;
      head.append((char) c);
    }
    return head.toString();
  }

  /** Posts a form that is refused with the status before its body is read. */
  private HttpResponse<String> refuse(int status, String form, boolean expectContinue) throws IOException, InterruptedException {
    return post("/refuse/" + status + "?task=1&task=2", form, expectContinue);
  }

  private HttpResponse<String> post(String path, String form, boolean expectContinue) throws IOException, InterruptedException {
    return client.send(HttpRequest.newBuilder(base.resolve(path))
        .version(HttpClient.Version.HTTP_1_1)
        .timeout(Duration.ofSeconds(10)).header("Content-Type", "application/x-www-form-urlencoded")
        .expectContinue(expectContinue).POST(HttpRequest.BodyPublishers.ofString(form)).build(),
        HttpResponse.BodyHandlers.ofString());
  }

  private HttpResponse<String> get(String path) throws IOException, InterruptedException {
    HttpResponse<String> response = client.send(HttpRequest.newBuilder(base.resolve(path))
        .timeout(Duration.ofSeconds(10)).GET().build(), HttpResponse.BodyHandlers.ofString());
    assertEquals(200, response.statusCode(), path + ": " + response.body());
    return response;
  }

  private JsonArray diagnostic(String path, String root) throws Exception {
    HttpResponse<String> response = get("/admin/" + path + ".json");
    String etag = response.headers().firstValue("ETag").orElseThrow();
    HttpResponse<String> conditional = client.send(HttpRequest.newBuilder(base.resolve("/admin/" + path + ".json"))
        .timeout(Duration.ofSeconds(10)).header("If-None-Match", etag).GET().build(), HttpResponse.BodyHandlers.ofString());
    assertEquals(304, conditional.statusCode());
    assertEquals("", conditional.body());
    JsonArray json = jsonData(response.body()).getAsJsonArray("servlets");
    Document xml = xml(get("/admin/" + path + ".xml").body());
    Element config = (Element) xml.getElementsByTagName(root).item(0);
    assertNotNull(config);
    JsonArray converted = new JsonArray();
    JsonObject data = jsonData(response.body());
    for (Node child = config.getFirstChild(); child != null; child = child.getNextSibling()) {
      if (!(child instanceof Element)) continue;
      if (child.getNodeName().equals("servlet")) converted.add(fromXml((Element) child));
      else assertEquals(data.get(camelCase(child.getNodeName())), fromXml((Element) child), child.getNodeName());
    }
    assertEquals(json, converted, "XML and JSON must contain equivalent typed values");
    assertFalse(response.body().contains(temporary.toString()));
    assertFalse(response.body().contains("jar:file:"));
    return json;
  }

  private static JsonObject fromXml(Element element) {
    JsonObject result = new JsonObject();
    NamedNodeMap attributes = element.getAttributes();
    for (int i = 0; i < attributes.getLength(); i++) {
      Node attribute = attributes.item(i);
      String name = camelCase(attribute.getNodeName());
      result.add(name, attributeValue(name, attribute.getNodeValue()));
    }
    for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
      if (!(child instanceof Element)) continue;
      if (child.getNodeName().equals("selection")) {
        if (!result.has("selections")) result.add("selections", new JsonArray());
        result.getAsJsonArray("selections").add(fromXml((Element) child));
      } else {
        result.add(camelCase(child.getNodeName()), fromXml((Element) child));
      }
    }
    return result;
  }

  private static JsonElement attributeValue(String name, String value) {
    if (name.equals("mappings") || name.equals("extensions")) return splitValues(value);
    if (name.equals("compression") || name.equals("requiresControl") || name.equals("problemXml") || name.equals("initialised")) return new JsonPrimitive(Boolean.parseBoolean(value));
    return new JsonPrimitive(value);
  }

  private static JsonArray splitValues(String value) {
    JsonArray values = new JsonArray();
    if (!value.isEmpty()) for (String part : value.split(" ")) values.add(part);
    return values;
  }

  private static String camelCase(String name) {
    String[] parts = name.split("-");
    StringBuilder result = new StringBuilder(parts[0]);
    for (int i = 1; i < parts.length; i++) result.append(Character.toUpperCase(parts[i].charAt(0))).append(parts[i].substring(1));
    return result.toString();
  }

  private static JsonObject jsonData(String body) {
    return JsonParser.parseString(body).getAsJsonObject().getAsJsonObject("data");
  }

  private static Document xml(String body) throws ParserConfigurationException, SAXException, IOException {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
    return factory.newDocumentBuilder().parse(new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8)));
  }
}
