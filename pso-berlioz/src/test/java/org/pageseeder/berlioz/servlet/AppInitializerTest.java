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
package org.pageseeder.berlioz.servlet;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.servlet.ServletConfig;
import javax.servlet.ServletContext;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pageseeder.berlioz.InitEnvironment;

/**
 * Tests for {@link AppInitializer}'s service configuration check, specifically the 0.14.3 rule
 * that a missing filesystem {@code services.xml} is no longer reported as a failure when a
 * classpath-discovered overlay source is available.
 */
class AppInitializerTest {

  @Test
  void testCheckServices_filesystemServicesXml_reportsOk(@TempDir Path webInf) throws Exception {
    Files.createDirectories(webInf.resolve("config"));
    Files.writeString(webInf.resolve("config/services.xml"), "<service-config version=\"1.0\"/>");

    String output = invokeCheckServices(InitEnvironment.create(webInf.toFile()));

    Assertions.assertTrue(output.contains("Services: OK"), output);
    Assertions.assertFalse(output.contains("FAIL"), output);
  }

  @Test
  void testCheckServices_filesystemServicesXmlAndClasspathSource_reportsBoth(@TempDir Path webInf,
      @TempDir Path classpathDir) throws Exception {
    Files.createDirectories(webInf.resolve("config"));
    Files.writeString(webInf.resolve("config/services.xml"), "<service-config version=\"1.0\"/>");
    Path metaInf = Files.createDirectories(classpathDir.resolve("META-INF/berlioz"));
    Files.writeString(metaInf.resolve("services.xml"), "<service-config version=\"1.0\"/>");

    ClassLoader original = Thread.currentThread().getContextClassLoader();
    try (URLClassLoader classpathLoader = new URLClassLoader(new URL[] {classpathDir.toUri().toURL()}, original)) {
      Thread.currentThread().setContextClassLoader(classpathLoader);
      String output = invokeCheckServices(InitEnvironment.create(webInf.toFile()));

      Assertions.assertTrue(output.contains("Services: OK"), output);
      Assertions.assertFalse(output.contains("FAIL"), output);
      Assertions.assertTrue(output.contains("Overlays: found '1' classpath overlay(s)"), output);
    } finally {
      Thread.currentThread().setContextClassLoader(original);
    }
  }

  @Test
  void testCheckServices_noFilesystemButClasspathSource_reportsOkAsClasspathProvided(@TempDir Path webInf,
      @TempDir Path classpathDir) throws Exception {
    Files.createDirectories(webInf.resolve("config"));
    Path metaInf = Files.createDirectories(classpathDir.resolve("META-INF/berlioz"));
    Files.writeString(metaInf.resolve("services.xml"), "<service-config version=\"1.0\"/>");

    ClassLoader original = Thread.currentThread().getContextClassLoader();
    try (URLClassLoader classpathLoader = new URLClassLoader(new URL[] {classpathDir.toUri().toURL()}, original)) {
      Thread.currentThread().setContextClassLoader(classpathLoader);
      String output = invokeCheckServices(InitEnvironment.create(webInf.toFile()));

      Assertions.assertTrue(output.contains("Services: OK"), output);
      Assertions.assertFalse(output.contains("FAIL"), output);
      Assertions.assertTrue(output.contains("classpath"), output);
    } finally {
      Thread.currentThread().setContextClassLoader(original);
    }
  }

  @Test
  void testCheckServices_neitherFilesystemNorClasspath_reportsFail(@TempDir Path webInf) throws Exception {
    Files.createDirectories(webInf.resolve("config"));

    String output = invokeCheckServices(InitEnvironment.create(webInf.toFile()));

    Assertions.assertTrue(output.contains("FAIL"), output);
  }

  @Test
  void testCheckServices_discoveryFailureIsReportedDistinctly(@TempDir Path webInf) throws Exception {
    ClassLoader original = Thread.currentThread().getContextClassLoader();
    try {
      Thread.currentThread().setContextClassLoader(new ClassLoader(original) {
        @Override
        public java.util.Enumeration<URL> getResources(String name) throws IOException {
          throw new IOException("unavailable classpath");
        }
      });
      String output = invokeCheckServices(InitEnvironment.create(webInf.toFile()));
      Assertions.assertTrue(output.contains("Service configuration discovery failed"), output);
      Assertions.assertTrue(output.contains("Services: FAIL"), output);
      Assertions.assertFalse(output.contains("Could not find"), output);
    } finally {
      Thread.currentThread().setContextClassLoader(original);
    }
  }

  @Test
  void testLoggingOption_sourcesInOrder(@TempDir Path root) {
    String previous = System.getProperty("berlioz.logging");
    try {
      System.setProperty("berlioz.logging", "auto");
      Map<String, String> none = Map.of();
      Map<String, String> context = Map.of("berlioz.logging", "native");
      Map<String, String> servlet = Map.of("logging", " native ");
      Assertions.assertEquals(" native ", logging(root, servlet, context));
      Assertions.assertEquals("native", logging(root, none, context));
      Assertions.assertEquals("auto", logging(root, none, none));
      Assertions.assertEquals("auto", AppInitializer.newInstance(root.toFile(), List.of()).getLogging());
      // An explicit empty value does not fall through to a lower-precedence source
      Assertions.assertEquals("", logging(root, Map.of("logging", ""), context));
      System.clearProperty("berlioz.logging");
      // The environment variable is not set when testing
      Assertions.assertEquals(System.getenv("BERLIOZ_LOGGING"), logging(root, none, none));
    } finally {
      if (previous != null) System.setProperty("berlioz.logging", previous);
      else System.clearProperty("berlioz.logging");
    }
  }

  private static String logging(Path root, Map<String, String> servletParams, Map<String, String> contextParams) {
    ServletContext context = (ServletContext) Proxy.newProxyInstance(ServletContext.class.getClassLoader(),
        new Class<?>[] {ServletContext.class}, (proxy, m, args) -> {
          if ("getRealPath".equals(m.getName())) return root.toString();
          if ("getInitParameter".equals(m.getName())) return contextParams.get(args[0]);
          return ServletTestSupport.defaultValue(m.getReturnType());
        });
    ServletConfig config = (ServletConfig) Proxy.newProxyInstance(ServletConfig.class.getClassLoader(),
        new Class<?>[] {ServletConfig.class}, (proxy, m, args) -> {
          if ("getServletContext".equals(m.getName())) return context;
          if ("getInitParameter".equals(m.getName())) return servletParams.get(args[0]);
          return ServletTestSupport.defaultValue(m.getReturnType());
        });
    PrintStream original = System.out;
    System.setOut(new PrintStream(new ByteArrayOutputStream(), true, StandardCharsets.UTF_8));
    try {
      return AppInitializer.newInstance(config, List.of()).getLogging();
    } finally {
      System.setOut(original);
    }
  }

  @Test
  void testCheckOverlays_legacyOverlay_isReportedAsDeprecated(@TempDir Path root) throws IOException {
    Path overlays = Files.createDirectories(root.resolve("WEB-INF/overlays"));
    try (ZipOutputStream zip = new ZipOutputStream(
        Files.newOutputStream(overlays.resolve("search-1.2.zip")))) {
      zip.putNextEntry(new ZipEntry("search.html"));
      zip.write("<p>search</p>".getBytes(StandardCharsets.UTF_8));
      zip.closeEntry();
    }

    String output = captureConsole(() -> AppInitializer.checkOverlays(root.toFile()));

    Assertions.assertTrue(output.contains("Overlays: found '1' legacy overlay(s) in WEB-INF/overlays"), output);
    Assertions.assertTrue(output.contains("(!) Overlays: legacy overlay 'search-1.2.zip' is deprecated"), output);
    Assertions.assertTrue(output.contains("1 files unpacked"), output);
    Assertions.assertTrue(Files.exists(root.resolve("search.html")));
  }

  @Test
  void testCheckOverlays_noLegacyOverlay_printsNothing(@TempDir Path root) {
    String output = captureConsole(() -> AppInitializer.checkOverlays(root.toFile()));

    Assertions.assertEquals("", output);
  }

  private static String captureConsole(Runnable action) {
    PrintStream original = System.out;
    ByteArrayOutputStream captured = new ByteArrayOutputStream();
    System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
    try {
      action.run();
    } finally {
      System.setOut(original);
    }
    return captured.toString(StandardCharsets.UTF_8);
  }

  private static String invokeCheckServices(InitEnvironment env)
      throws NoSuchMethodException, IllegalAccessException {
    Method method = AppInitializer.class.getDeclaredMethod("checkServices", InitEnvironment.class);
    method.setAccessible(true);
    PrintStream original = System.out;
    ByteArrayOutputStream captured = new ByteArrayOutputStream();
    System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
    try {
      method.invoke(null, env);
    } catch (InvocationTargetException ex) {
      throw new AssertionError(ex.getCause());
    } finally {
      System.setOut(original);
    }
    return captured.toString(StandardCharsets.UTF_8);
  }

  @Test
  void testToLabelledPath_modeConfigInWebInf_isLabelledWebInf(@TempDir Path root) {
    Path webInf = root.resolve("webapp/WEB-INF");
    Path appData = root.resolve("appdata");
    Path config = webInf.resolve("config/config-local.xml");
    Assertions.assertEquals("[webinf]/config/config-local.xml",
        AppInitializer.toLabelledPath(config.toFile(), appData.toFile(), webInf.toFile()));
  }

  @Test
  void testToLabelledPath_modeConfigInAppData_isLabelledAppData(@TempDir Path root) {
    Path webInf = root.resolve("webapp/WEB-INF");
    Path appData = root.resolve("appdata");
    Path config = appData.resolve("config/config-local.xml");
    Assertions.assertEquals("[appdata]/config/config-local.xml",
        AppInitializer.toLabelledPath(config.toFile(), appData.toFile(), webInf.toFile()));
  }

  @Test
  void testToLabelledPath_appDataInsideWebInf_prefersAppData(@TempDir Path root) {
    Path webInf = root.resolve("WEB-INF");
    Path appData = webInf.resolve("appdata");
    Assertions.assertEquals("[appdata]/config/config.xml",
        AppInitializer.toLabelledPath(appData.resolve("config/config.xml").toFile(), appData.toFile(), webInf.toFile()));
    Assertions.assertEquals("[webinf]/config/config.xml",
        AppInitializer.toLabelledPath(webInf.resolve("config/config.xml").toFile(), appData.toFile(), webInf.toFile()));
  }

  @Test
  void testToLabelledPath_appDataIsWebInf_isLabelledWebInf(@TempDir Path webInf) {
    Assertions.assertEquals("[webinf]/config/config.xml",
        AppInitializer.toLabelledPath(webInf.resolve("config/config.xml").toFile(), webInf.toFile(), webInf.toFile()));
  }

  @Test
  void testToLabelledPath_siblingWithSamePrefix_isNotRelativized(@TempDir Path root) {
    Path webInf = root.resolve("WEB-INF");
    Path config = root.resolve("WEB-INF2/config/config.xml");
    Assertions.assertEquals(config.toFile().getPath(),
        AppInitializer.toLabelledPath(config.toFile(), null, webInf.toFile()));
  }

}
