/*
 * Copyright 2026 Allette Systems (Australia)
 * http://www.allette.com.au
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.pageseeder.berlioz.xslt;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.pageseeder.berlioz.BerliozOption;
import org.pageseeder.berlioz.GlobalSettings;

import javax.xml.transform.Templates;
import javax.xml.transform.TransformerException;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Tests for {@link XsltTemplateCache}.
 *
 * <p>Each test clears the shared static cache before and after execution to prevent
 * cross-test pollution.
 */
final class XsltTemplateCacheTest {

  private static final String MINIMAL_XSL =
      "<?xml version=\"1.0\"?>"
      + "<xsl:stylesheet version=\"1.0\" xmlns:xsl=\"http://www.w3.org/1999/XSL/Transform\">"
      + "<xsl:template match=\"/\"/>"
      + "</xsl:stylesheet>";

  /** Longer than the interval between two staleness checks in auto mode (500 ms). */
  private static final long AUTO_CHECK_WAIT_MS = 600L;

  @TempDir
  Path tempDir;

  @BeforeEach
  void clearCache() {
    XsltTemplateCache.clearAllCache();
  }

  @AfterEach
  void clearCacheAfter() {
    XsltTemplateCache.clearAllCache();
  }

  @ParameterizedTest
  @ValueSource(booleans = {false, true})
  void fallbackCache_isolatesConfigurationsAndInvalidation(boolean classpath) throws Exception {
    StylesheetLocation primary = classpath
        ? StylesheetLocation.forClasspath(null, "classpath:missing.xsl")
        : StylesheetLocation.forFile(this.tempDir.resolve("missing.xsl"));
    URL fallbackA = Files.writeString(this.tempDir.resolve("a.xsl"),
        MINIMAL_XSL.replace("<xsl:template match=\"/\"/>",
            "<xsl:template match=\"/\"><a/></xsl:template>")).toUri().toURL();
    URL fallbackB = Files.writeString(this.tempDir.resolve("b.xsl"),
        MINIMAL_XSL.replace("<xsl:template match=\"/\"/>",
            "<xsl:template match=\"/\"><b/></xsl:template>")).toUri().toURL();
    XsltTemplateCache cacheA = new XsltTemplateCache(primary, fallbackA);
    XsltTemplateCache cacheB = new XsltTemplateCache(primary, fallbackB);
    Templates templatesA = cacheA.getTemplates();
    Templates templatesB = cacheB.getTemplates();
    Assertions.assertTrue(render(templatesA).contains("<a/>"));
    Assertions.assertTrue(render(templatesB).contains("<b/>"));
    Assertions.assertThrows(TransformerException.class,
        () -> new XsltTemplateCache(primary, null).getTemplates());

    // Equivalent URL objects reuse the same entry; invalidation affects only that configuration.
    XsltTemplateCache equivalentA = new XsltTemplateCache(primary, new URL(fallbackA.toExternalForm()));
    Assertions.assertSame(templatesA, equivalentA.getTemplates());
    equivalentA.clearCache();
    Assertions.assertNotSame(templatesA, cacheA.getTemplates());
    Assertions.assertSame(templatesB, cacheB.getTemplates());
  }

  private static String render(Templates templates) throws TransformerException {
    StringWriter result = new StringWriter();
    templates.newTransformer().transform(new StreamSource(new StringReader("<root/>")), new StreamResult(result));
    return result.toString();
  }

  // ---------------------------------------------------------------------------
  // Constructor
  // ---------------------------------------------------------------------------

  @Test
  void constructor_nullPath_throwsNPE() {
    Assertions.assertThrows(NullPointerException.class, () -> new XsltTemplateCache((Path) null, null));
  }

  // ---------------------------------------------------------------------------
  // templatesPath()
  // ---------------------------------------------------------------------------

  @Test
  void templatesPath_returnsGivenPath() {
    Path p = tempDir.resolve("style.xsl");
    XsltTemplateCache cache = new XsltTemplateCache(p, null);
    Assertions.assertEquals(p, cache.templatesPath());
  }

  // ---------------------------------------------------------------------------
  // getEtag()
  // ---------------------------------------------------------------------------

  @Test
  void getEtag_missingFileNoFallback_returnsNull() {
    Path absent = tempDir.resolve("nonexistent.xsl");
    XsltTemplateCache cache = new XsltTemplateCache(absent, null);
    Assertions.assertNull(cache.getEtag());
  }

  @Test
  void getEtag_missingFileWithFallback_returnsNonNull() throws IOException {
    Path absent = tempDir.resolve("nonexistent.xsl");
    URL fallback = writeXsl("fallback.xsl").toUri().toURL();
    XsltTemplateCache cache = new XsltTemplateCache(absent, fallback);
    Assertions.assertNotNull(cache.getEtag());
  }

  @Test
  void getEtag_existingFile_returnsNonNull() throws IOException {
    Path xsl = writeXsl("style.xsl");
    XsltTemplateCache cache = new XsltTemplateCache(xsl, null);
    Assertions.assertNotNull(cache.getEtag());
  }

  // ---------------------------------------------------------------------------
  // getTemplates() — compilation and caching (default MANUAL mode)
  // ---------------------------------------------------------------------------

  @Test
  void getTemplates_compilesFromExistingFile() throws IOException, TransformerException {
    Path xsl = writeXsl("style.xsl");
    XsltTemplateCache cache = new XsltTemplateCache(xsl, null);
    Templates templates = cache.getTemplates();
    Assertions.assertNotNull(templates);
    Assertions.assertFalse(XsltTemplateCache.isIdentity(templates));
  }

  @Test
  void getTemplates_returnsSameInstanceOnSecondCall() throws IOException, TransformerException {
    Path xsl = writeXsl("style.xsl");
    XsltTemplateCache cache = new XsltTemplateCache(xsl, null);
    Templates first = cache.getTemplates();
    Templates second = cache.getTemplates();
    Assertions.assertSame(first, second);
  }

  @Test
  void getTemplates_usesFallbackWhenFileAbsent() throws IOException, TransformerException {
    Path absent = tempDir.resolve("nonexistent.xsl");
    URL fallback = writeXsl("fallback.xsl").toUri().toURL();
    XsltTemplateCache cache = new XsltTemplateCache(absent, fallback);
    Templates templates = cache.getTemplates();
    Assertions.assertNotNull(templates);
  }

  @Test
  void getTemplates_missingFolderWithFallback_doesNotWarnAboutScanning() throws Exception {
    Path absent = tempDir.resolve("json").resolve("error.xsl");
    URL fallback = writeXsl("fallback.xsl").toUri().toURL();
    XsltTemplateCache cache = new XsltTemplateCache(absent, fallback);

    String log = captureStderr(() -> Assertions.assertNotNull(cache.getTemplates()));

    Assertions.assertTrue(log.contains("Unable to find template file"), "The missing stylesheet is still reported:\n" + log);
    Assertions.assertFalse(log.contains("Unable to scan template directory"), log);
    Assertions.assertFalse(log.contains("NoSuchFileException"), log);
  }

  @Test
  void getTemplates_missingFolderInAutoMode_isNotStaleUntilTheStylesheetIsCreated() throws Exception {
    Path folder = tempDir.resolve("json");
    Path stylesheet = folder.resolve("error.xsl");
    URL fallback = writeXsl("fallback.xsl").toUri().toURL();
    setOption(BerliozOption.XSLT_CACHE, "auto");
    try {
      XsltTemplateCache cache = new XsltTemplateCache(stylesheet, fallback);
      Templates first = cache.getTemplates();

      Thread.sleep(AUTO_CHECK_WAIT_MS);
      String log = captureStderr(() -> Assertions.assertSame(first, cache.getTemplates()));
      Assertions.assertFalse(log.contains("Unable to scan template directory"), log);

      Files.createDirectories(folder);
      Files.write(stylesheet, MINIMAL_XSL.getBytes(StandardCharsets.UTF_8));
      Thread.sleep(AUTO_CHECK_WAIT_MS);
      Assertions.assertNotSame(first, cache.getTemplates(), "The stylesheet is loaded once it exists");
    } finally {
      removeOption(BerliozOption.XSLT_CACHE);
    }
  }

  @Test
  void maxLastModified_missingFolder_returnsZero() {
    Assertions.assertEquals(0L, XsltTemplateCache.maxLastModified(tempDir.resolve("missing")));
  }

  @Test
  void getTemplates_missingFileNoFallback_throwsTransformerException() {
    Path absent = tempDir.resolve("nonexistent.xsl");
    XsltTemplateCache cache = new XsltTemplateCache(absent, null);
    Assertions.assertThrows(TransformerException.class, cache::getTemplates);
  }

  // ---------------------------------------------------------------------------
  // clearCache()
  // ---------------------------------------------------------------------------

  @Test
  void clearCache_causesRecompileOnNextCall() throws IOException, TransformerException {
    Path xsl = writeXsl("style.xsl");
    XsltTemplateCache cache = new XsltTemplateCache(xsl, null);
    Templates first = cache.getTemplates();
    cache.clearCache();
    Templates second = cache.getTemplates();
    Assertions.assertNotSame(first, second);
  }

  @Test
  void clearCache_doesNotAffectOtherCacheEntries() throws IOException, TransformerException {
    Path xsl1 = writeXsl("a.xsl");
    Path xsl2 = writeXsl("b.xsl");
    XsltTemplateCache cache1 = new XsltTemplateCache(xsl1, null);
    XsltTemplateCache cache2 = new XsltTemplateCache(xsl2, null);
    Templates second1 = cache2.getTemplates();
    cache1.clearCache();
    // cache2 entry is intact — second call returns same instance
    Assertions.assertSame(second1, cache2.getTemplates());
  }

  // ---------------------------------------------------------------------------
  // clearAllCache()
  // ---------------------------------------------------------------------------

  @Test
  void clearAllCache_causesRecompileForAllEntries() throws IOException, TransformerException {
    Path xsl1 = writeXsl("a.xsl");
    Path xsl2 = writeXsl("b.xsl");
    XsltTemplateCache cache1 = new XsltTemplateCache(xsl1, null);
    XsltTemplateCache cache2 = new XsltTemplateCache(xsl2, null);
    Templates first1 = cache1.getTemplates();
    Templates first2 = cache2.getTemplates();
    XsltTemplateCache.clearAllCache();
    Assertions.assertNotSame(first1, cache1.getTemplates());
    Assertions.assertNotSame(first2, cache2.getTemplates());
  }

  // ---------------------------------------------------------------------------
  // compile(URL) — static
  // ---------------------------------------------------------------------------

  @Test
  void compile_null_returnsIdentityTemplates() {
    Templates t = XsltTemplateCache.compile((URL) null);
    Assertions.assertNotNull(t);
    Assertions.assertTrue(XsltTemplateCache.isIdentity(t));
  }

  @Test
  void compile_validUrl_returnsNonIdentityTemplates() throws IOException {
    URL url = writeXsl("style.xsl").toUri().toURL();
    Templates t = XsltTemplateCache.compile(url);
    Assertions.assertNotNull(t);
    Assertions.assertFalse(XsltTemplateCache.isIdentity(t));
  }

  // ---------------------------------------------------------------------------
  // isIdentity(Templates) — static
  // ---------------------------------------------------------------------------

  @Test
  void isIdentity_identityTemplates_returnsTrue() {
    Templates identity = XsltTemplateCache.compile((URL) null);
    Assertions.assertTrue(XsltTemplateCache.isIdentity(identity));
  }

  @Test
  void isIdentity_compiledTemplates_returnsFalse() throws IOException {
    URL url = writeXsl("style.xsl").toUri().toURL();
    Templates compiled = XsltTemplateCache.compile(url);
    Assertions.assertFalse(XsltTemplateCache.isIdentity(compiled));
  }

  // ---------------------------------------------------------------------------
  // Helpers
  // ---------------------------------------------------------------------------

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

  private static void setOption(BerliozOption option, String value) throws ReflectiveOperationException {
    AtomicReference<Map<String, String>> ref = settingsRef();
    ref.compareAndSet(null, new HashMap<>());
    ref.get().put(option.property(), value);
  }

  private static void removeOption(BerliozOption option) throws ReflectiveOperationException {
    AtomicReference<Map<String, String>> ref = settingsRef();
    ref.compareAndSet(null, new HashMap<>());
    ref.get().remove(option.property());
  }

  @SuppressWarnings("unchecked")
  private static AtomicReference<Map<String, String>> settingsRef() throws ReflectiveOperationException {
    Field f = GlobalSettings.class.getDeclaredField("SETTINGS");
    f.setAccessible(true);
    return (AtomicReference<Map<String, String>>) f.get(null);
  }

  private Path writeXsl(String name) throws IOException {
    Path xsl = tempDir.resolve(name);
    Files.write(xsl, MINIMAL_XSL.getBytes(StandardCharsets.UTF_8));
    return xsl;
  }

}
