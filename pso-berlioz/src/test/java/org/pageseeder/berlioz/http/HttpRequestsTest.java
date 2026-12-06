package org.pageseeder.berlioz.http;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import javax.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.pageseeder.berlioz.BerliozOption;
import org.pageseeder.berlioz.GlobalSettings;

class HttpRequestsTest {

  @AfterEach
  void resetRedirectSettings() throws ReflectiveOperationException {
    removeOption(BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS);
    removeOption(BerliozOption.REDIRECT_ALLOWED_HOSTS);
  }

  @Test
  void testIsSafeRedirectURL_Relative() {
    HttpServletRequest request = HttpTestSupport.request().server("example.org", 8080).build();
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("/docs/index.html", request));
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("../other", request));
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("search?q=test", request));
  }

  @Test
  void testIsSafeRedirectURL_SameOrigin() {
    HttpServletRequest request = HttpTestSupport.request().server("example.org", 8080).build();
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("https://example.org:8080/docs", request));
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("//example.org:8080/docs", request));
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("https://EXAMPLE.ORG:8080/docs", request));
  }

  @Test
  void testIsSafeRedirectURL_DefaultPorts() {
    HttpServletRequest request = HttpTestSupport.request().server("example.org", 443).scheme("https").build();
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("https://example.org/docs", request));
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("https://example.org:443/docs", request));
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("//example.org/docs", request));
    HttpServletRequest http = HttpTestSupport.request().server("example.org", 80).scheme("http").build();
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("http://example.org/docs", http));
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("http://example.org:80/docs", http));
  }

  @Test
  void testIsSafeRedirectURL_OmittedPortIsSchemeDefault() {
    // An omitted port is the scheme's default, not "any port"
    HttpServletRequest request = HttpTestSupport.request()
        .server("example.org", 8443).scheme("https").build();
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("https://example.org/path", request));
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("//example.org/path", request));
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("https://example.org:8443/path", request));
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("//example.org:8443/path", request));
    // 80 and 443 are not interchangeable across schemes
    HttpServletRequest http = HttpTestSupport.request().server("example.org", 80).scheme("http").build();
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("http://example.org:443/path", http));
  }

  @Test
  void testIsSafeRedirectURL_NonWebSchemes() {
    HttpServletRequest request = HttpTestSupport.request()
        .server("example.org", 8443).scheme("https").build();
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("javascript://example.org:8443/%0aalert(1)", request));
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("JavaScript://example.org:8443/%0aalert(1)", request));
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("javascript:alert(1)", request));
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("ftp://example.org:8443/file", request));
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("data:text/html,hello", request));
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("mailto:someone@example.org", request));
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("tel:+61200000000", request));
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("com.example.app:/oauth2redirect", request));
    // Scheme names are case-insensitive
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("HTTPS://example.org:8443/path", request));
  }

  @Test
  void testIsSafeRedirectURL_HttpsToHttpDowngrade() throws ReflectiveOperationException {
    setOption(BerliozOption.REDIRECT_ALLOWED_HOSTS, "partner.example");
    HttpServletRequest request = HttpTestSupport.request()
        .server("example.org", 443).scheme("https").build();
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("http://example.org/path", request),
        "Same-host downgrade must be rejected");
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("http://example.org:443/path", request),
        "Same-host downgrade must be rejected whatever the port");
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("http://partner.example/path", request),
        "The host allowlist does not permit a downgrade");
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("https://partner.example/path", request));
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL(LoopbackTestRedirectPolicy.LOOPBACK_CALLBACK, request),
        "A policy may permit a downgrade to an exact loopback redirect URI");
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("http://127.0.0.1:5000/other", request));
    // From HTTP, the allowlist and policy apply as before
    HttpServletRequest http = HttpTestSupport.request().server("example.org", 80).scheme("http").build();
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("http://partner.example/path", http));
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL(LoopbackTestRedirectPolicy.LOOPBACK_CALLBACK, http));
  }

  @Test
  void testIsSafeRedirectURL_HttpToHttpsUpgrade() {
    // Port mismatch is allowed when upgrading from HTTP to HTTPS
    HttpServletRequest request = HttpTestSupport.request()
        .server("example.org", 8080).scheme("http").build();
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("https://example.org:8443/new", request),
        "HTTP→HTTPS upgrade should be permitted even with a port change");
    // Same scheme with port mismatch is still blocked
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("http://example.org:9090/new", request),
        "Same-scheme redirect to a different port should be blocked");
  }

  @Test
  void testIsSafeRedirectURL_HttpsToHttpsPortMismatch() {
    // HTTPS→HTTPS with a different port is not an upgrade — must be blocked
    HttpServletRequest request = HttpTestSupport.request()
        .server("example.org", 8443).scheme("https").build();
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("https://example.org:9090/new", request));
  }

  @Test
  void testIsSafeRedirectURL_Unsafe() {
    HttpServletRequest request = HttpTestSupport.request().server("example.org", 8080).scheme("https").build();
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL(null, request));
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("https://elsewhere.example/docs", request));
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("https://example.org:9090/docs", request));
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("/docs\r\nLocation: https://elsewhere.example", request));
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("http://[invalid", request));
  }

  @Test
  void testIsSafeRedirectURL_TripleSlashBypass() {
    // SEC-02: Java's URI parser reports no authority for "///host" and "////host"
    // (the authority component would be empty), but browsers resolve these as
    // network-path references to an absolute URL on the attacker's host.
    HttpServletRequest request = HttpTestSupport.request().server("example.org", 8080).build();
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("///attacker.example/path", request));
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("////attacker.example/path", request));
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("///attacker.example", request));
    // Ordinary relative paths and the legitimate protocol-relative (two-slash) same-origin
    // case must still be accepted.
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("/docs/index.html", request));
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("//example.org:8080/docs", request));
  }

  // Proxy-aware tests ---------------------------------------------------------------------
  //
  // SEC-03: X-Forwarded-Host/-Proto are attacker-controllable headers, so they are ignored for
  // the same-host redirect decision unless BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS is
  // explicitly enabled. The "_SecureDefault" tests below prove the header is ignored out of the
  // box; the others enable the opt-in to prove the (still-available) proxy-aware behaviour.

  @Test
  void testIsSafeRedirectURL_ForwardedHostIgnoredByDefault() {
    // No REDIRECT_TRUST_FORWARDED_HEADERS configured: a forged X-Forwarded-Host must not be
    // able to make an external host pass as "the current host".
    HttpServletRequest request = HttpTestSupport.request()
        .server("app.example", 443).scheme("https")
        .header(HttpHeaders.X_FORWARDED_HOST, "attacker.example")
        .build();
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("https://attacker.example/phish", request),
        "Forged X-Forwarded-Host must not grant same-host status by default");
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("https://app.example/new", request),
        "The real server name is still treated as same-host");
  }

  @Test
  void testEffectiveHost_ForwardedHeaderIgnoredByDefault() {
    HttpServletRequest request = HttpTestSupport.request()
        .server("app.example", 8080)
        .header(HttpHeaders.X_FORWARDED_HOST, "attacker.example")
        .build();
    Assertions.assertEquals("app.example", HttpRequests.effectiveHost(request));
  }

  @Test
  void testEffectiveScheme_ForwardedHeaderIgnoredByDefault() {
    HttpServletRequest request = HttpTestSupport.request()
        .server("app.example", 8080).scheme("http")
        .header(HttpHeaders.X_FORWARDED_PROTO, "https")
        .build();
    Assertions.assertEquals("http", HttpRequests.effectiveScheme(request));
  }

  @Test
  void testEffectivePort_ForwardedHeaderIgnoredByDefault() {
    HttpServletRequest request = HttpTestSupport.request()
        .server("app.example", 8080)
        .header(HttpHeaders.X_FORWARDED_PROTO, "https")
        .header(HttpHeaders.X_FORWARDED_HOST, "app.example:8443")
        .build();
    Assertions.assertEquals(8080, HttpRequests.effectivePort(request));
  }

  @Test
  void testIsSafeRedirectURL_ProxyHost() throws ReflectiveOperationException {
    setOption(BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS, "true");
    // Backend sees "localhost" but the public host is "example.org" via X-Forwarded-Host
    HttpServletRequest request = HttpTestSupport.request()
        .server("localhost", 8080)
        .header(HttpHeaders.X_FORWARDED_HOST, "example.org")
        .build();
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("/new", request),
        "Relative URL is always safe");
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("https://example.org/new", request),
        "Redirect to effective (forwarded) host should be permitted");
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("https://localhost/new", request),
        "Backend host should not be treated as safe when X-Forwarded-Host is set");
  }

  @Test
  void testIsSafeRedirectURL_ProxyHttpToHttpsUpgrade() throws ReflectiveOperationException {
    setOption(BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS, "true");
    // Proxy terminates HTTPS: X-Forwarded-Proto=https, backend sees http on port 8080
    // A redirect from the public HTTPS origin to HTTPS on 443 should be safe
    HttpServletRequest request = HttpTestSupport.request()
        .server("example.org", 8080)
        .scheme("http")
        .header(HttpHeaders.X_FORWARDED_PROTO, "http")
        .header(HttpHeaders.X_FORWARDED_HOST, "example.org:80")
        .build();
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("https://example.org/new", request),
        "HTTP→HTTPS upgrade should be permitted via proxy");
  }

  @Test
  void testEffectiveHost_ForwardedHeader() throws ReflectiveOperationException {
    setOption(BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS, "true");
    HttpServletRequest withPort = HttpTestSupport.request()
        .server("localhost", 8080)
        .header(HttpHeaders.X_FORWARDED_HOST, "example.org:443")
        .build();
    Assertions.assertEquals("example.org", HttpRequests.effectiveHost(withPort));

    HttpServletRequest withoutPort = HttpTestSupport.request()
        .server("localhost", 8080)
        .header(HttpHeaders.X_FORWARDED_HOST, "example.org")
        .build();
    Assertions.assertEquals("example.org", HttpRequests.effectiveHost(withoutPort));

    HttpServletRequest noHeader = HttpTestSupport.request().server("example.org", 8080).build();
    Assertions.assertEquals("example.org", HttpRequests.effectiveHost(noHeader));
  }

  @Test
  void testEffectivePort_ForwardedHeader() throws ReflectiveOperationException {
    setOption(BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS, "true");
    HttpServletRequest withPort = HttpTestSupport.request()
        .server("localhost", 8080)
        .header(HttpHeaders.X_FORWARDED_PROTO, "https")
        .header(HttpHeaders.X_FORWARDED_HOST, "example.org:8443")
        .build();
    Assertions.assertEquals(8443, HttpRequests.effectivePort(withPort));

    HttpServletRequest noPort = HttpTestSupport.request()
        .server("localhost", 8080)
        .header(HttpHeaders.X_FORWARDED_PROTO, "https")
        .header(HttpHeaders.X_FORWARDED_HOST, "example.org")
        .build();
    Assertions.assertEquals(-1, HttpRequests.effectivePort(noPort));

    HttpServletRequest noProxy = HttpTestSupport.request().server("example.org", 8080).build();
    Assertions.assertEquals(8080, HttpRequests.effectivePort(noProxy));
  }

  @Test
  void testEffectivePort_ForwardedHostWithoutProto() throws ReflectiveOperationException {
    setOption(BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS, "true");
    HttpServletRequest noPort = HttpTestSupport.request()
        .server("localhost", 8080)
        .header(HttpHeaders.X_FORWARDED_HOST, "public.example")
        .build();
    Assertions.assertEquals(-1, HttpRequests.effectivePort(noPort),
        "The port of the server behind the proxy must not apply to the forwarded host");

    HttpServletRequest withPort = HttpTestSupport.request()
        .server("localhost", 8080)
        .header(HttpHeaders.X_FORWARDED_HOST, "public.example:8443")
        .build();
    Assertions.assertEquals(8443, HttpRequests.effectivePort(withPort));
  }

  @Test
  void testIsSafeRedirectURL_ForwardedHostWithoutProto() throws ReflectiveOperationException {
    setOption(BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS, "true");
    HttpServletRequest request = HttpTestSupport.request()
        .server("localhost", 8080).scheme("http")
        .header(HttpHeaders.X_FORWARDED_HOST, "public.example")
        .build();
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("http://public.example/next", request),
        "A redirect to the forwarded host on its default port should be permitted");
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("http://public.example:8080/next", request),
        "The port of the server behind the proxy is not the port of the forwarded host");
  }

  @Test
  void testAcceptsGZipCompression() {
    HttpServletRequest accepted = HttpTestSupport.request()
        .header(HttpHeaders.ACCEPT_ENCODING, "gzip, deflate")
        .build();
    HttpServletRequest rejected = HttpTestSupport.request()
        .header(HttpHeaders.ACCEPT_ENCODING, "gzip;q=0")
        .build();
    HttpServletRequest absent = HttpTestSupport.request().build();

    Assertions.assertTrue(HttpRequests.acceptsGZipCompression(accepted));
    Assertions.assertFalse(HttpRequests.acceptsGZipCompression(rejected));
    Assertions.assertFalse(HttpRequests.acceptsGZipCompression(absent));
  }

  // baseURL() ---------------------------------------------------------------------------

  @Test
  void testBaseURL_OmitsDefaultPort() {
    HttpServletRequest https = HttpTestSupport.request().server("example.org", 443).scheme("https").build();
    Assertions.assertEquals("https://example.org", HttpRequests.baseURL(https));
    HttpServletRequest http = HttpTestSupport.request().server("example.org", 8080).scheme("http").build();
    Assertions.assertEquals("http://example.org:8080", HttpRequests.baseURL(http));
  }

  @Test
  void testBaseURL_ForwardedHeadersIgnoredByDefault() {
    HttpServletRequest request = HttpTestSupport.request()
        .server("example.org", 443).scheme("https")
        .header(HttpHeaders.X_FORWARDED_PROTO, "http")
        .header(HttpHeaders.X_FORWARDED_HOST, "attacker.example:8080")
        .build();
    Assertions.assertEquals("https://example.org", HttpRequests.baseURL(request));
  }

  @Test
  void testBaseURL_ForwardedHeadersTrusted() throws ReflectiveOperationException {
    setOption(BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS, "true");
    HttpServletRequest withPort = HttpTestSupport.request()
        .server("internal", 8080).scheme("http")
        .header(HttpHeaders.X_FORWARDED_PROTO, "https")
        .header(HttpHeaders.X_FORWARDED_HOST, "public.example.org:8443")
        .build();
    Assertions.assertEquals("https://public.example.org:8443", HttpRequests.baseURL(withPort));
    HttpServletRequest withoutPort = HttpTestSupport.request()
        .server("internal", 8080).scheme("http")
        .header(HttpHeaders.X_FORWARDED_PROTO, "https")
        .header(HttpHeaders.X_FORWARDED_HOST, "public.example.org")
        .build();
    Assertions.assertEquals("https://public.example.org", HttpRequests.baseURL(withoutPort));
  }

  @Test
  void testBaseURL_ForwardedHostWithoutProto() throws ReflectiveOperationException {
    setOption(BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS, "true");
    HttpServletRequest withoutPort = HttpTestSupport.request()
        .server("localhost", 8080).scheme("http")
        .header(HttpHeaders.X_FORWARDED_HOST, "public.example")
        .build();
    Assertions.assertEquals("http://public.example", HttpRequests.baseURL(withoutPort));
    HttpServletRequest withPort = HttpTestSupport.request()
        .server("localhost", 8080).scheme("http")
        .header(HttpHeaders.X_FORWARDED_HOST, "public.example:8000")
        .build();
    Assertions.assertEquals("http://public.example:8000", HttpRequests.baseURL(withPort));
  }

  @Test
  void testForwardedHost_IPv6Literal() throws ReflectiveOperationException {
    setOption(BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS, "true");
    HttpServletRequest withPort = HttpTestSupport.request()
        .server("internal", 8080).scheme("http")
        .header(HttpHeaders.X_FORWARDED_PROTO, "https")
        .header(HttpHeaders.X_FORWARDED_HOST, "[2001:db8::1]:8443")
        .build();
    Assertions.assertEquals("[2001:db8::1]", HttpRequests.effectiveHost(withPort));
    Assertions.assertEquals(8443, HttpRequests.effectivePort(withPort));
    Assertions.assertEquals("https://[2001:db8::1]:8443", HttpRequests.baseURL(withPort));
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("https://[2001:db8::1]:8443/next", withPort),
        "A same-host redirect to an IPv6 literal must be accepted");

    HttpServletRequest withoutPort = HttpTestSupport.request()
        .server("internal", 8080).scheme("http")
        .header(HttpHeaders.X_FORWARDED_PROTO, "https")
        .header(HttpHeaders.X_FORWARDED_HOST, "[2001:db8::1]")
        .build();
    Assertions.assertEquals("[2001:db8::1]", HttpRequests.effectiveHost(withoutPort));
    Assertions.assertEquals(-1, HttpRequests.effectivePort(withoutPort));
    Assertions.assertEquals("https://[2001:db8::1]", HttpRequests.baseURL(withoutPort));
  }

  @Test
  void testForwardedHost_UnbracketedIPv6HasNoPort() throws ReflectiveOperationException {
    setOption(BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS, "true");
    HttpServletRequest request = HttpTestSupport.request()
        .server("internal", 8080).scheme("http")
        .header(HttpHeaders.X_FORWARDED_PROTO, "https")
        .header(HttpHeaders.X_FORWARDED_HOST, "2001:db8::1")
        .build();
    Assertions.assertEquals("2001:db8::1", HttpRequests.effectiveHost(request));
    Assertions.assertEquals(-1, HttpRequests.effectivePort(request));
  }

  @Test
  void testForwardedHeaders_FirstOfCommaSeparatedValues() throws ReflectiveOperationException {
    setOption(BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS, "true");
    HttpServletRequest request = HttpTestSupport.request()
        .server("internal", 8080).scheme("http")
        .header(HttpHeaders.X_FORWARDED_PROTO, "https, http")
        .header(HttpHeaders.X_FORWARDED_HOST, "public.example:8443, proxy.internal:8080")
        .build();
    Assertions.assertEquals("https", HttpRequests.effectiveScheme(request));
    Assertions.assertEquals("public.example", HttpRequests.effectiveHost(request));
    Assertions.assertEquals(8443, HttpRequests.effectivePort(request));
    Assertions.assertEquals("https://public.example:8443", HttpRequests.baseURL(request));
    Assertions.assertTrue(HttpRequests.isSafeRedirectURL("https://public.example:8443/next", request));
    Assertions.assertFalse(HttpRequests.isSafeRedirectURL("https://proxy.internal:8080/next", request),
        "Only the first value names the public origin");
  }

  @Test
  void testForwardedHeaders_FirstOfCommaSeparatedIPv6() throws ReflectiveOperationException {
    setOption(BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS, "true");
    HttpServletRequest request = HttpTestSupport.request()
        .server("internal", 8080).scheme("http")
        .header(HttpHeaders.X_FORWARDED_PROTO, "https")
        .header(HttpHeaders.X_FORWARDED_HOST, "[2001:db8::1]:8443,[2001:db8::2]")
        .build();
    Assertions.assertEquals("https://[2001:db8::1]:8443", HttpRequests.baseURL(request));
  }

  @Test
  void testForwardedHeaders_EmptyFirstValueIgnored() throws ReflectiveOperationException {
    setOption(BerliozOption.REDIRECT_TRUST_FORWARDED_HEADERS, "true");
    HttpServletRequest request = HttpTestSupport.request()
        .server("example.org", 8080).scheme("http")
        .header(HttpHeaders.X_FORWARDED_PROTO, " , https")
        .header(HttpHeaders.X_FORWARDED_HOST, " , public.example")
        .build();
    Assertions.assertEquals("http://example.org:8080", HttpRequests.baseURL(request),
        "An empty first value must not be replaced by a later one");
  }

  // GlobalSettings test helpers ------------------------------------------------------------

  private static void setOption(BerliozOption option, String value) throws ReflectiveOperationException {
    AtomicReference<Map<String, String>> ref = settingsRef();
    ref.compareAndSet(null, new HashMap<>());
    ref.get().put(option.property(), value);
  }

  private static void removeOption(BerliozOption option) throws ReflectiveOperationException {
    AtomicReference<Map<String, String>> ref = settingsRef();
    if (ref.get() != null) ref.get().remove(option.property());
  }

  @SuppressWarnings("unchecked")
  private static AtomicReference<Map<String, String>> settingsRef() throws ReflectiveOperationException {
    Field f = GlobalSettings.class.getDeclaredField("SETTINGS");
    f.setAccessible(true);
    return (AtomicReference<Map<String, String>>) f.get(null);
  }

}
