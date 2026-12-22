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
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.servlet.ServletConfig;
import javax.servlet.ServletContext;

import org.pageseeder.berlioz.GlobalSettings;
import org.pageseeder.berlioz.LifecycleListener;

/**
 * The applications used to test the startup and shutdown console.
 */
final class StartupConsoleFixtures {

  private StartupConsoleFixtures() {
  }

  /**
   * An application with services, a default and a mode configuration, a legacy overlay and a
   * listener that fails to stop.
   */
  static AppInitializer complete(Path root) throws IOException {
    Path config = Files.createDirectories(root.resolve("WEB-INF/config"));
    Files.writeString(config.resolve("services.xml"), "<service-config version=\"1.0\"/>");
    Files.writeString(config.resolve("config.xml"), "<global><app name=\"test\"/><berlioz><errors inline=\"true\"/></berlioz></global>");
    Files.writeString(config.resolve("config-dev.xml"), "<global><app mode=\"dev\"/></global>");
    Path overlays = Files.createDirectories(root.resolve("WEB-INF/overlays"));
    try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(overlays.resolve("search-1.2.zip")))) {
      zip.putNextEntry(new ZipEntry("search.html"));
      zip.write("<p>search</p>".getBytes(StandardCharsets.UTF_8));
      zip.closeEntry();
    }
    List<LifecycleListener> listeners = new ArrayList<>(List.of(new Listener(true, false)));
    return AppInitializer.newInstance(root.toFile(), listeners);
  }

  /**
   * An empty WEB-INF folder.
   */
  static AppInitializer empty(Path root) throws IOException {
    Files.createDirectories(root.resolve("WEB-INF"));
    return AppInitializer.newInstance(root.toFile(), new ArrayList<>());
  }

  /**
   * An application configured with servlet and context init-parameters, with an invalid logging
   * option and a missing listener class.
   */
  static AppInitializer servletParameters(Path root, Map<String, String> extra) throws IOException {
    Path config = Files.createDirectories(root.resolve("WEB-INF/config"));
    Files.writeString(config.resolve("services.xml"), "<service-config version=\"1.0\"/>");
    Files.writeString(config.resolve("config.xml"), "<global><berlioz><errors inline=\"true\"/></berlioz></global>");
    Map<String, String> servlet = new java.util.HashMap<>(Map.of(
        "mode", "staging",
        "logging", "unknown",
        "appdata", root.resolve("data").toString(),
        "lifecycle-listener", "com.example.Missing"));
    servlet.putAll(extra);
    Map<String, String> context = Map.of("berlioz.lifecycle-listener", Listener.class.getName());
    return AppInitializer.newInstance(servletConfig(root, servlet, context), new ArrayList<>());
  }

  private static ServletConfig servletConfig(Path root, Map<String, String> servletParams, Map<String, String> contextParams) {
    ServletContext context = (ServletContext) Proxy.newProxyInstance(ServletContext.class.getClassLoader(),
        new Class<?>[] {ServletContext.class}, (proxy, m, args) -> {
          if ("getRealPath".equals(m.getName())) return root.toString();
          if ("getInitParameter".equals(m.getName())) return contextParams.get(args[0]);
          if ("getServerInfo".equals(m.getName())) return "TestServer/1.0";
          return ServletTestSupport.defaultValue(m.getReturnType());
        });
    return (ServletConfig) Proxy.newProxyInstance(ServletConfig.class.getClassLoader(),
        new Class<?>[] {ServletConfig.class}, (proxy, m, args) -> {
          if ("getServletContext".equals(m.getName())) return context;
          if ("getInitParameter".equals(m.getName())) return servletParams.get(args[0]);
          return ServletTestSupport.defaultValue(m.getReturnType());
        });
  }

  static String lines(String... lines) {
    return String.join("\n", lines) + "\n";
  }

  /**
   * Returns what the action prints, without the prefix of the phase, with the root folder, the
   * version of Berlioz and Java, and durations replaced by placeholders.
   */
  static String capture(Path root, String phase, Runnable action) throws IOException {
    PrintStream original = System.out;
    ByteArrayOutputStream captured = new ByteArrayOutputStream();
    System.setOut(new PrintStream(captured, true, StandardCharsets.UTF_8));
    try {
      action.run();
    } finally {
      System.setOut(original);
    }
    String prefix = "[BERLIOZ_" + phase + "] ";
    StringBuilder out = new StringBuilder();
    for (String line : captured.toString(StandardCharsets.UTF_8).split("\\R")) {
      if (line.isEmpty()) continue;
      String text = line.startsWith(prefix) ? line.substring(prefix.length()) : "!!" + line;
      out.append(text.replace(root.toRealPath().toString(), "<root>").replace(root.toString(), "<root>")
          .replace(GlobalSettings.getVersion(), "<version>")
          .replace("Java " + System.getProperty("java.version"), "Java <java>")
          .replaceAll("(ed|successfully) in \\d+ ms", "$1 in <n> ms")).append('\n');
    }
    return out.toString();
  }

  /** A listener that prints nothing. */
  public static final class Listener implements LifecycleListener {

    private final boolean start;
    private final boolean stop;

    public Listener() {
      this(true, true);
    }

    Listener(boolean start, boolean stop) {
      this.start = start;
      this.stop = stop;
    }

    @Override
    public boolean start() {
      return this.start;
    }

    @Override
    public boolean stop() {
      if (!this.stop) throw new IllegalStateException("cannot stop");
      return true;
    }
  }
}
