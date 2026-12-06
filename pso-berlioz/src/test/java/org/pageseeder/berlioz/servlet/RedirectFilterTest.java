package org.pageseeder.berlioz.servlet;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.io.TempDir;
import org.pageseeder.berlioz.security.ControlAuthorization;

import javax.servlet.FilterConfig;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.File;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;

class RedirectFilterTest {

  @TempDir
  Path tmp;

  private RedirectFilter initFilter(String redirectXml) throws Exception {
    File webRoot = Files.createTempDirectory(tmp, "d").toFile();
    File webinf  = new File(webRoot, "WEB-INF");
    webinf.mkdirs();
    Files.write(new File(webinf, "redirect.xml").toPath(),
        redirectXml.getBytes(StandardCharsets.UTF_8));
    FilterConfig cfg = ServletTestSupport.filterConfig(
        webRoot.getAbsolutePath(),
        Collections.singletonMap("config", "redirect.xml"));
    RedirectFilter filter = new RedirectFilter();
    filter.init(cfg);
    return filter;
  }

  // Scoped reload
  // ---------------------------------------------------------------------------

  @Test
  void testReloadRedirectsScopeReloadsRules() throws Exception {
    RedirectFilter filter = initFilter(
        "<?xml version=\"1.0\"?><redirect-mapping><redirect from=\"/old\" to=\"/new\"/></redirect-mapping>");
    ServletTestSupport.ResponseRecorder first = ServletTestSupport.response();
    filter.doHTTPFilter(oldRequest(null), first.build(), (r, s) -> {});
    Assertions.assertTrue(first.header("Location").endsWith("/new"));

    // Rewrite the rules in the directory created by initFilter
    File webRoot = Files.list(tmp).findFirst().orElseThrow().toFile();
    Files.write(new File(webRoot, "WEB-INF/redirect.xml").toPath(),
        "<?xml version=\"1.0\"?><redirect-mapping><redirect from=\"/old\" to=\"/newer\"/></redirect-mapping>"
            .getBytes(StandardCharsets.UTF_8));

    // Other scopes do not reload the rules
    ServletTestSupport.ResponseRecorder services = ServletTestSupport.response();
    filter.doHTTPFilter(oldRequest("services"), services.build(), (r, s) -> {});
    Assertions.assertTrue(services.header("Location").endsWith("/new"));
    Assertions.assertNull(services.header(ReloadScope.HEADER));

    ServletTestSupport.ResponseRecorder reloaded = ServletTestSupport.response();
    filter.doHTTPFilter(oldRequest("services,redirects"), reloaded.build(), (r, s) -> {});
    Assertions.assertTrue(reloaded.header("Location").endsWith("/newer"));
    Assertions.assertEquals("redirects", reloaded.header(ReloadScope.HEADER));
  }

  @Test
  void testFullReloadOnRedirectReportsOnlyRedirects() throws Exception {
    RedirectFilter filter = initFilter("<redirect-mapping><redirect from=\"/old\" to=\"/new\"/></redirect-mapping>");
    ServletTestSupport.ResponseRecorder response = ServletTestSupport.response();
    boolean[] chained = {false};
    filter.doHTTPFilter(oldRequest("true"), response.build(), ServletTestSupport.recordingChain(chained));
    Assertions.assertFalse(chained[0]);
    Assertions.assertEquals("redirects", response.header(ReloadScope.HEADER));
  }

  private static HttpServletRequest oldRequest(String reload) {
    ServletTestSupport.RequestBuilder builder = ServletTestSupport.request()
        .uri("/old").scheme("http").host("example.org").port(80)
        .attribute(ControlAuthorization.CONTROL_AUTHORIZED_ATTRIBUTE, Boolean.TRUE);
    if (reload != null) builder.parameter("berlioz-reload", reload);
    return builder.build();
  }

  // Pass-through
  // ---------------------------------------------------------------------------

  @Test
  void testPassThroughWhenNoRedirectMatches() throws Exception {
    RedirectFilter filter = initFilter(
        "<?xml version=\"1.0\"?><redirect-mapping>"
        + "<redirect from=\"/old\" to=\"/new\"/>"
        + "</redirect-mapping>");

    boolean[] chainInvoked = {false};
    HttpServletRequest req = ServletTestSupport.request()
        .uri("/other").scheme("http").host("example.org").port(80).build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    filter.doHTTPFilter(req, recorder.build(), ServletTestSupport.recordingChain(chainInvoked));

    Assertions.assertTrue(chainInvoked[0], "Chain should be invoked when no redirect matches");
    Assertions.assertEquals(200, recorder.status);
    Assertions.assertNull(recorder.header("Location"), "No Location header should be set");
  }

  @Test
  void testPassThroughWithoutConfigParameter() throws Exception {
    File webRoot = Files.createTempDirectory(tmp, "d").toFile();
    RedirectFilter filter = new RedirectFilter();
    filter.init(ServletTestSupport.filterConfig(webRoot.getAbsolutePath(), Collections.emptyMap()));

    boolean[] chainInvoked = {false};
    HttpServletRequest req = ServletTestSupport.request()
        .uri("/old").scheme("http").host("example.org").port(80)
        .attribute(ControlAuthorization.CONTROL_AUTHORIZED_ATTRIBUTE, Boolean.TRUE)
        .parameter("berlioz-reload", "redirects").build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    filter.doHTTPFilter(req, recorder.build(), ServletTestSupport.recordingChain(chainInvoked));

    Assertions.assertTrue(chainInvoked[0], "Chain should be invoked when the filter has no config");
    Assertions.assertEquals(200, recorder.status);
    Assertions.assertNull(recorder.header(ReloadScope.HEADER));
  }

  @Test
  void testPassThroughWhenConfigFileIsMissing() throws Exception {
    File webRoot = Files.createTempDirectory(tmp, "d").toFile();
    RedirectFilter filter = new RedirectFilter();
    filter.init(ServletTestSupport.filterConfig(webRoot.getAbsolutePath(),
        Collections.singletonMap("config", "missing.xml")));

    boolean[] chainInvoked = {false};
    HttpServletRequest req = ServletTestSupport.request()
        .uri("/old").scheme("http").host("example.org").port(80).build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    filter.doHTTPFilter(req, recorder.build(), ServletTestSupport.recordingChain(chainInvoked));

    Assertions.assertTrue(chainInvoked[0], "Chain should be invoked when the config file does not exist");
    Assertions.assertEquals(200, recorder.status);
  }

  @Test
  void testPassThroughWhenConfigIsEmpty() throws Exception {
    RedirectFilter filter = initFilter("<?xml version=\"1.0\"?><redirect-mapping/>");

    boolean[] chainInvoked = {false};
    HttpServletRequest req = ServletTestSupport.request()
        .uri("/any/path").scheme("http").host("example.org").port(80).build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    filter.doHTTPFilter(req, recorder.build(), ServletTestSupport.recordingChain(chainInvoked));

    Assertions.assertTrue(chainInvoked[0]);
    Assertions.assertEquals(200, recorder.status);
  }

  // Temporary redirect (302)
  // ---------------------------------------------------------------------------

  @Test
  void testTemporaryRedirect() throws Exception {
    RedirectFilter filter = initFilter(
        "<?xml version=\"1.0\"?><redirect-mapping>"
        + "<redirect from=\"/old\" to=\"/new\"/>"
        + "</redirect-mapping>");

    boolean[] chainInvoked = {false};
    HttpServletRequest req = ServletTestSupport.request()
        .uri("/old").scheme("http").host("example.org").port(80).build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    filter.doHTTPFilter(req, recorder.build(), ServletTestSupport.recordingChain(chainInvoked));

    Assertions.assertFalse(chainInvoked[0], "Chain must not be invoked when a redirect is issued");
    Assertions.assertEquals(HttpServletResponse.SC_MOVED_TEMPORARILY, recorder.status);
    Assertions.assertNotNull(recorder.header("Location"), "Location header must be set");
    Assertions.assertTrue(recorder.header("Location").endsWith("/new"));
  }

  @Test
  void testRedirectSendsPathAsIs() throws Exception {
    RedirectFilter filter = initFilter(
        "<?xml version=\"1.0\"?><redirect-mapping>"
        + "<redirect from=\"/index.html\" to=\"/html/home\"/>"
        + "</redirect-mapping>");

    HttpServletRequest req = ServletTestSupport.request()
        .uri("/index.html").scheme("http").host("example.org").port(8080).build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    filter.doHTTPFilter(req, recorder.build(), (r, s) -> {});

    Assertions.assertEquals("/html/home", recorder.header("Location"),
        "The client resolves the path against the URL it requested");
  }

  @Test
  void testRedirectIgnoresForwardedProto() throws Exception {
    RedirectFilter filter = initFilter(
        "<?xml version=\"1.0\"?><redirect-mapping>"
        + "<redirect from=\"/old\" to=\"/new\"/>"
        + "</redirect-mapping>");

    HttpServletRequest req = ServletTestSupport.request()
        .uri("/old").scheme("https").host("example.org").port(443)
        .header("X-Forwarded-Proto", "http")
        .header("X-Forwarded-Host", "example.org:8080")
        .build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    filter.doHTTPFilter(req, recorder.build(), (r, s) -> {});

    Assertions.assertEquals("/new", recorder.header("Location"),
        "Forwarded headers must not downgrade the scheme or change the port");
  }

  @ParameterizedTest
  @CsvSource({"new", "../new", "new?next=http://example.org/"})
  void testRedirectRejectsPathRelativeLocation(String target) throws Exception {
    RedirectFilter filter = initFilter(
        "<?xml version=\"1.0\"?><redirect-mapping>"
        + "<redirect from=\"/old\" to=\"" + target + "\"/>"
        + "</redirect-mapping>");

    HttpServletRequest req = ServletTestSupport.request()
        .uri("/old").scheme("https").host("example.org").port(443).build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    Assertions.assertThrows(ServletException.class,
        () -> filter.doHTTPFilter(req, recorder.build(), (r, s) -> {}));
    Assertions.assertNull(recorder.header("Location"), "Relative target must not be written");
  }

  @Test
  void testTemporaryRedirectSetsCacheControlHeader() throws Exception {
    RedirectFilter filter = initFilter(
        "<?xml version=\"1.0\"?><redirect-mapping>"
        + "<redirect from=\"/a\" to=\"/b\"/>"
        + "</redirect-mapping>");

    HttpServletRequest req = ServletTestSupport.request()
        .uri("/a").scheme("http").host("example.org").port(80).build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    filter.doHTTPFilter(req, recorder.build(), (r, s) -> {});

    Assertions.assertNotNull(recorder.header("Cache-Control"), "Cache-Control header must be set on redirect");
  }

  @Test
  void testRedirectAllowsSameOriginAbsoluteLocation() throws Exception {
    RedirectFilter filter = initFilter(
        "<?xml version=\"1.0\"?><redirect-mapping>"
        + "<redirect from=\"/old\" to=\"https://example.org:8443/new\"/>"
        + "</redirect-mapping>");

    HttpServletRequest req = ServletTestSupport.request()
        .uri("/old").scheme("https").host("example.org").port(8443).build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    filter.doHTTPFilter(req, recorder.build(), (r, s) -> {});

    Assertions.assertEquals("https://example.org:8443/new", recorder.header("Location"));
    Assertions.assertEquals(HttpServletResponse.SC_MOVED_TEMPORARILY, recorder.status);
  }

  @Test
  void testRedirectRejectsOffOriginAbsoluteLocation() throws Exception {
    RedirectFilter filter = initFilter(
        "<?xml version=\"1.0\"?><redirect-mapping>"
        + "<redirect from=\"/old\" to=\"https://evil.example/new\"/>"
        + "</redirect-mapping>");

    HttpServletRequest req = ServletTestSupport.request()
        .uri("/old").scheme("https").host("example.org").port(443).build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    Assertions.assertThrows(ServletException.class,
        () -> filter.doHTTPFilter(req, recorder.build(), (r, s) -> {}));
    Assertions.assertNull(recorder.header("Location"), "Unsafe redirect target must not be written");
  }

  // Permanent redirect (301)
  // ---------------------------------------------------------------------------

  @Test
  void testPermanentRedirect() throws Exception {
    RedirectFilter filter = initFilter(
        "<?xml version=\"1.0\"?><redirect-mapping>"
        + "<redirect from=\"/old\" to=\"/new\" permanent=\"yes\"/>"
        + "</redirect-mapping>");

    boolean[] chainInvoked = {false};
    HttpServletRequest req = ServletTestSupport.request()
        .uri("/old").scheme("http").host("example.org").port(80).build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    filter.doHTTPFilter(req, recorder.build(), ServletTestSupport.recordingChain(chainInvoked));

    Assertions.assertFalse(chainInvoked[0], "Chain must not be invoked on permanent redirect");
    Assertions.assertEquals(HttpServletResponse.SC_MOVED_PERMANENTLY, recorder.status);
    Assertions.assertNotNull(recorder.header("Location"));
  }

  // Redirect status
  // ---------------------------------------------------------------------------

  @ParameterizedTest
  @CsvSource({
      "status=\"301\", 301",
      "status=\"302\", 302",
      "status=\"307\", 307",
      "status=\"308\", 308",
      "permanent=\"yes\" status=\"307\", 307",
      "permanent=\"yes\", 301",
      "'', 302",
  })
  void testRedirectStatus(String attributes, int expected) throws Exception {
    RedirectFilter filter = initFilter(
        "<?xml version=\"1.0\"?><redirect-mapping>"
        + "<redirect from=\"/old\" to=\"/new\" " + attributes + "/>"
        + "</redirect-mapping>");

    boolean[] chainInvoked = {false};
    HttpServletRequest req = ServletTestSupport.request()
        .method("POST").uri("/old").scheme("https").host("example.org").port(443).build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    filter.doHTTPFilter(req, recorder.build(), ServletTestSupport.recordingChain(chainInvoked));

    Assertions.assertFalse(chainInvoked[0], "Chain must not be invoked on redirect");
    Assertions.assertEquals(expected, recorder.status);
    Assertions.assertEquals("/new", recorder.header("Location"));
  }

  // URI pattern matching
  // ---------------------------------------------------------------------------

  @Test
  void testRedirectMatchesOnlyExactPath() throws Exception {
    RedirectFilter filter = initFilter(
        "<?xml version=\"1.0\"?><redirect-mapping>"
        + "<redirect from=\"/old\" to=\"/new\"/>"
        + "</redirect-mapping>");

    // /old/sub should not match /old
    boolean[] chainInvoked = {false};
    HttpServletRequest req = ServletTestSupport.request()
        .uri("/old/sub").scheme("http").host("example.org").port(80).build();
    ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

    filter.doHTTPFilter(req, recorder.build(), ServletTestSupport.recordingChain(chainInvoked));

    Assertions.assertTrue(chainInvoked[0], "Sub-path should not match the /old pattern");
    Assertions.assertEquals(200, recorder.status);
  }

  @Test
  void testMultipleRedirectRules() throws Exception {
    RedirectFilter filter = initFilter(
        "<?xml version=\"1.0\"?><redirect-mapping>"
        + "<redirect from=\"/a\" to=\"/alpha\"/>"
        + "<redirect from=\"/b\" to=\"/beta\"/>"
        + "</redirect-mapping>");

    HttpServletRequest reqA = ServletTestSupport.request()
        .uri("/a").scheme("http").host("example.org").port(80).build();
    ServletTestSupport.ResponseRecorder recA = ServletTestSupport.response();
    filter.doHTTPFilter(reqA, recA.build(), (r, s) -> {});
    Assertions.assertTrue(recA.header("Location").endsWith("/alpha"));

    HttpServletRequest reqB = ServletTestSupport.request()
        .uri("/b").scheme("http").host("example.org").port(80).build();
    ServletTestSupport.ResponseRecorder recB = ServletTestSupport.response();
    filter.doHTTPFilter(reqB, recB.build(), (r, s) -> {});
    Assertions.assertTrue(recB.header("Location").endsWith("/beta"));
  }
}
