/*
 * Copyright 2016 Allette Systems (Australia)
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

import java.io.File;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

import javax.servlet.ServletConfig;
import javax.servlet.ServletContext;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.BerliozException;
import org.pageseeder.berlioz.BerliozOption;
import org.pageseeder.berlioz.GlobalSettings;
import org.pageseeder.berlioz.LifecycleListener;
import org.pageseeder.berlioz.InitEnvironment;
import org.pageseeder.berlioz.content.ServiceLoader;
import org.pageseeder.berlioz.content.ServiceSource;
import org.pageseeder.berlioz.content.ServiceSourceKind;
import org.pageseeder.berlioz.servlet.Overlays.Overlay;
import org.slf4j.ILoggerFactory;
import org.slf4j.LoggerFactory;

/**
 * This class initializes a Berlioz application.
 *
 * @version 0.14.0
 * @since 0.11.0
 */
public abstract class AppInitializer {

  private static final String CONSOLE_RULE = "===============================================================";

  private static final String LOGBACK = "logback";

  private static final String LOG4J = "log4j";

  /**
   * The list of lifecycle listeners notified when Berlioz starts and stops.
   */
  private final List<LifecycleListener> listeners;

  /**
   * The <code>WEB-INF</code> folder.
   */
  private final File webInf;

  /**
   * Used for logging events.
   */
  private enum Phase {INIT, STOP}

  /**
   * Create a new application initializer.
   *
   * @param webInf    The application WEB-INF configuration.
   * @param listeners The list of lifecycle listeners to use
   *
   * @throws NullPointerException If list of lifecycle listeners is <code>null</code>
   */
  protected AppInitializer(File webInf, List<LifecycleListener> listeners) {
    this.webInf = Objects.requireNonNull(webInf, "Listeners must be specified");
    this.listeners = Objects.requireNonNull(listeners, "Listeners must be specified");
  }

  /**
   * Initializes the Berlioz application.
   *
   * <p>The following are configured in the order below:
   * <ol>
   *   <li>Application directory folder (<code>/WEB-INF</code>)</li>
   *   <li>Application data folder</li>
   *   <li>Berlioz mode</li>
   *   <li>Berlioz settings {@link GlobalSettings}</li>
   *   <li>Overlays deployment</li>
   *   <li>Logging</li>
   *   <li>Lifecycle listeners are started with {@link LifecycleListener#start()}</li>
   * </ol>
   */
  public final void init() {
    // Init message
    console(Phase.INIT, CONSOLE_RULE);
    console(Phase.INIT, "Starting Berlioz "+GlobalSettings.getVersion()+"...");
    console(Phase.INIT, "Application base: "+this.webInf.getAbsolutePath());

    // Set the WEB-INF
    InitEnvironment env = InitEnvironment.create(this.webInf);

    // Set up config folder
    String configFolder = setupConfigFolder(this.webInf);
    env = env.configFolder(configFolder);

    // Determine the application data folder
    File appData = configureAppData();
    if (appData != null) {
      env = env.appData(appData);
    }

    // Determine the mode (dev, production, etc...)
    String mode = configureMode(appData != null? appData : this.webInf, configFolder);
    env = env.mode(mode);

    // Set up the Global settings
    GlobalSettings.setup(env);

    // Check for overlays
    deployOverlays();

    // Checking that the 'config/services.xml' is there
    checkServices(env);

    // Configuring the logger
    LoggingOption logging = LoggingOption.parse(getLogging(), message -> console(Phase.INIT, message));
    configureLogger(env, LoggerFactory.getILoggerFactory(), logging, System::getProperty);

    // Add the lifecycle listener
    addLifecycleListener();

    // Load the global settings (last so that listeners can be notified of the load)
    loadSettings();

    // Send 'start' event to lifecycle listener (after the configuration is loaded)
    startListeners();

    // All done
    console(Phase.INIT, "Done!");
    console(Phase.INIT, CONSOLE_RULE);
  }

  /**
   * Stop the Berlioz application.
   *
   * <p>The lifecycle listeners are stopped with {@link LifecycleListener#stop()}.
   */
  public final void destroy() {
    console(Phase.STOP, CONSOLE_RULE);
    console(Phase.STOP, "Stopping Berlioz "+GlobalSettings.getVersion()+"...");
    console(Phase.STOP, "Application Base: "+this.webInf.getAbsolutePath());
    if (!this.listeners.isEmpty()) {
      console(Phase.STOP, "Lifecycle: Invoking listeners");
      for (LifecycleListener listener : this.listeners) {
        try {
          listener.stop();
        } catch (Exception ex) {
          console(Phase.STOP, "(!) Unable to stop Lifecycle listener: "+listener.getClass().getSimpleName());
        }
      }
      this.listeners.clear();
    } else {
      console(Phase.STOP, "Lifecycle: OK (No listener)");
    }

    console(Phase.STOP, "Bye now!");
    console(Phase.STOP, CONSOLE_RULE);
  }

  // Abstract initialization methods to implement
  // --------------------------------------------------------------------------

  /**
   * @return the path to the application data folder if specified in the configuration.
   */
  @Nullable abstract String getAppDataPath();

  /**
   * @return the name of the folder within WEB-INF that contains the configuration.
   */
  abstract String getConfigFolder();

  /**
   * @return the mode if specified in the configuration.
   */
  @Nullable abstract String getMode();

  /**
   * @return the value of the <code>berlioz.logging</code> option if specified in the configuration.
   */
  @Nullable abstract String getLogging();

  /**
   * Deploys the overlays
   */
  abstract void deployOverlays();

  /**
   * Adds a lifecycle listener defined in the configuration
   */
  abstract void addLifecycleListener();

  // Factory methods
  // --------------------------------------------------------------------------

  /**
   * Returns a new application initializer using only system properties.
   *
   * @param root The application root folder.
   * @param listeners The lifecycle listeners.
   * @return a new application initializer
   */
  public static AppInitializer newInstance(File root, List<LifecycleListener> listeners) {
    return new SystemInitializer(root, listeners);
  }

  /**
   * Returns a new application initializer using the servlet context.
   *
   * @param context The servlet context.
   * @param listeners The lifecycle listeners.
   * @return a new application initializer
   */
  public static AppInitializer newInstance(ServletContext context, List<LifecycleListener> listeners) {
    return new ServletContextInitializer(context, listeners);
  }

  /**
   * Returns a new application initializer using the servlet configuration.
   *
   * @param config The servlet configuration.
   * @param listeners The lifecycle listeners.
   * @return a new application initializer
   */
  public static AppInitializer newInstance(ServletConfig config, List<LifecycleListener> listeners) {
    return new ServletConfigInitializer(config, listeners);
  }


  // Implementations
  // --------------------------------------------------------------------------

  /**
   * This application initializer configures the application from a servlet
   * config.
   *
   * <p>It inherits the configuration from the Servlet context.
   */
  private static class ServletConfigInitializer extends ServletContextInitializer {

    /**
     * The servlet context.
     */
    private final ServletConfig config;

    public ServletConfigInitializer(ServletConfig config, List<LifecycleListener> listeners) {
      super(config.getServletContext(), listeners);
      this.config = Objects.requireNonNull(config, "Servlet config must be specified");
    }

    @Override
    String getConfigFolder() {
      String configFolder = this.config.getInitParameter("config");
      if (configFolder != null) {
        console(Phase.INIT, "Config folder: defined with servlet init-parameter 'config'");
        return configFolder;
      }
      // Fall back on context initializer
      return super.getConfigFolder();
    }

    @Override
    @Nullable String getAppDataPath() {
      String appdata = this.config.getInitParameter("appdata");
      if (appdata != null) {
        console(Phase.INIT, "AppData: defined with servlet init-parameter 'appdata'");
        return appdata;
      }
      // Fall back on context initializer
      return super.getAppDataPath();
    }

    @Override
    @Nullable String getMode() {
      String mode = this.config.getInitParameter("mode");
      if (mode != null) {
        console(Phase.INIT, "Mode: defined with servlet init-parameter 'mode'");
        return mode;
      }
      // Fall back on context initializer
      return super.getMode();
    }

    @Override
    @Nullable String getLogging() {
      String logging = this.config.getInitParameter("logging");
      if (logging != null) {
        console(Phase.INIT, "Logging: option defined with servlet init-parameter 'logging'");
        return logging;
      }
      // Fall back on context initializer
      return super.getLogging();
    }

    @Override
    void addLifecycleListener() {
      String listenerClass = this.config.getInitParameter("lifecycle-listener");
      if (listenerClass != null) {
        registerListener(listenerClass);
      }
      // Fall back on context initializer
      super.addLifecycleListener();
    }

  }

  /**
   * This application initializer configures the application from the servlet
   * context.
   *
   * <p>It inherits the configuration from the system.
   */
  private static class ServletContextInitializer extends SystemInitializer {

    /**
     * The servlet context.
     */
    private final ServletContext context;

    public ServletContextInitializer(ServletContext context, List<LifecycleListener> listeners) {
      super(new File(context.getRealPath("/")), listeners);
      this.context = Objects.requireNonNull(context, "Servlet context must be specified");
    }

    @Override String getConfigFolder() {
      String config = this.context.getInitParameter("berlioz.config");
      if (config != null) {
        console(Phase.INIT, "Config folder: defined with servlet init-parameter 'berlioz.config'");
        return config;
      }
      // Fallback on system
      return super.getConfigFolder();
    }

    @Override
    @Nullable String getAppDataPath() {
      // Check context level
      String appdata = this.context.getInitParameter("berlioz.appdata");
      if (appdata != null) {
        console(Phase.INIT, "AppData: defined with context init-parameter 'berlioz.appdata'");
        return appdata;
      }
      // Fallback on system
      return super.getAppDataPath();
    }

    @Override
    @Nullable String getMode() {
      String mode = this.context.getInitParameter("berlioz.mode");
      if (mode != null) {
        console(Phase.INIT, "Mode: defined with context init-parameter 'berlioz.mode'");
        return mode;
      }
      return super.getMode();
    }

    @Override
    @Nullable String getLogging() {
      String logging = this.context.getInitParameter("berlioz.logging");
      if (logging != null) {
        console(Phase.INIT, "Logging: option defined with context init-parameter 'berlioz.logging'");
        return logging;
      }
      return super.getLogging();
    }

    @Override
    void deployOverlays() {
      File contextPath = new File(this.context.getRealPath("/"));
      checkOverlays(contextPath);
    }

    @Override
    void addLifecycleListener() {
      String listenerClass = this.context.getInitParameter("berlioz.lifecycle-listener");
      if (listenerClass != null) {
        registerListener(listenerClass);
      }
      super.addLifecycleListener();
    }

  }

  /**
   *
   */
  private static class SystemInitializer extends AppInitializer {

    private final File root;

    public SystemInitializer(File root, List<LifecycleListener> listeners) {
      super(new File(root, "WEB-INF"), listeners);
      this.root = root;
    }

    @Override String getConfigFolder() {
      // JVM property
      String config = System.getProperty("berlioz.config");
      if (config != null) {
        console(Phase.INIT, "Config folder: defined with system property 'berlioz.config'");
        return config;
      }

      // Environment variable
      config = System.getenv("BERLIOZ_CONFIG");
      if (config != null) {
        console(Phase.INIT, "Config folder: defined with environment variable 'BERLIOZ_CONFIG'");
        return config;
      }

      // No specified config folder
      return InitEnvironment.DEFAULT_CONFIG_DIRECTORY;
    }

    @Override
    @Nullable String getAppDataPath() {
      // JVM property
      String appdata = System.getProperty("berlioz.appdata");
      if (appdata != null) {
        console(Phase.INIT, "AppData: defined with system property 'berlioz.appdata'");
        return appdata;
      }

      // Environment variable
      appdata = System.getenv("BERLIOZ_APPDATA");
      if (appdata != null) {
        console(Phase.INIT, "AppData: defined with environment variable 'BERLIOZ_APPDATA'");
        return appdata;
      }

      // No specified appdata
      return null;
    }

    @Override
    @Nullable String getMode() {
      // JVM property
      String mode = System.getProperty("berlioz.mode");
      if (mode != null) {
        console(Phase.INIT, "Mode: defined with system property 'berlioz.mode'");
        return mode;
      }

      // Environment variable
      mode = System.getenv("BERLIOZ_MODE");
      if (mode != null) {
        console(Phase.INIT, "Mode: defined with environment variable 'BERLIOZ_MODE'");
        return mode;
      }

      // No specified mode
      return null;
    }

    @Override
    @Nullable String getLogging() {
      // JVM property
      String logging = System.getProperty("berlioz.logging");
      if (logging != null) {
        console(Phase.INIT, "Logging: option defined with system property 'berlioz.logging'");
        return logging;
      }

      // Environment variable
      logging = System.getenv("BERLIOZ_LOGGING");
      if (logging != null) {
        console(Phase.INIT, "Logging: option defined with environment variable 'BERLIOZ_LOGGING'");
        return logging;
      }

      // Not specified
      return null;
    }

    @Override
    void deployOverlays() {
      checkOverlays(this.root);
    }

    @Override
    void addLifecycleListener() {
      // No lifecycle listener required for this context
    }

  }


  // Application data folder
  // ----------------------------------------------------------------------------------------------

  /**
   * Configure the AppData directory from the current context.
   */
  private String setupConfigFolder(File webinf) {
    String configFolder = getConfigFolder();
    try {
      // Reject names with unsafe characters to prevent path traversal
      if (!configFolder.matches("^\\w+$")) {
        throw new IOException("Config folder name '"+configFolder+"' is invalid; only alphanumerics and underscores are allowed.");
      }

      File config = new File(webinf, configFolder);

      // Verify the resolved path stays within WEB-INF
      if (!config.getCanonicalPath().startsWith(webinf.getCanonicalPath() + File.separator)) {
        throw new IOException("Config folder '"+configFolder+"' resolves outside the WEB-INF directory.");
      }

      // Check directory
      if (!config.exists()) {
        throw new IOException("The specified config folder '/WEB-INF/"+configFolder+"' does not exist.");
      } else if (!config.isDirectory()) {
        throw new IOException("The specified config folder '/WEB-INF/"+configFolder+"' is not a directory.");
      }

      // Report
      console(Phase.INIT, "Config folder: Using '"+configFolder+"'");

    } catch (IOException ex) {
      console(Phase.INIT, "(!) Unable to setup application config folder");
      console(Phase.INIT, "(!) "+ex.getMessage());
    }

    // Set and return application data folder that was set
    return configFolder;
  }


  // Application data folder
  // ----------------------------------------------------------------------------------------------

  /**
   * Configure the AppData directory from the current context.
   */
  private @Nullable File configureAppData() {
    File appData = null;
    try {
      String appDataPath = getAppDataPath();
      if (appDataPath != null) {
        appData = new File(appDataPath).getCanonicalFile();

        // Check (and create) directory
        if (!appData.exists()) {
          Files.createDirectories(appData.toPath());
          console(Phase.INIT, "AppData: created specified appdata folder");
        } else if (!appData.isDirectory()) throw new IOException("The specified appdata folder "+appData+" is not a directory.");

        // Report
        console(Phase.INIT, "AppData: '"+appData.getAbsolutePath()+"'");

      } else {
        // Fallback on /WEB-INF
        console(Phase.INIT, "AppData: default to Web application /WEB-INF folder");
      }
      console(Phase.INIT, "AppData: OK ---------------------------------------------------");

    } catch (IOException ex) {
      appData = null;
      console(Phase.INIT, "(!) Unable to setup application data folder");
      console(Phase.INIT, "(!) "+ex.getMessage());
      console(Phase.INIT, "AppData: FAIL --------------------------------------------------");
    }

    // Set and return application data folder that was set
    return appData;
  }

  // Berlioz mode
  // ----------------------------------------------------------------------------------------------

  /**
   * Attempts to compute the Berlioz mode
   *
   * @param appData      The servlet config.
   * @param configFolder The name of the directory containing the configuration files.
   *
   * @return The running mode.
   */
  private String configureMode(File appData, String configFolder) {
    // Determine the mode (dev, production, etc...)
    String mode = getMode();
    if (mode == null) {
      mode = autoDetect(new File(appData, configFolder));
      if (mode != null) {
        console(Phase.INIT, "Mode: auto-detected modes configuration file.");
      } else {
        console(Phase.INIT, "Mode: defaulting to "+InitEnvironment.DEFAULT_MODE);
        mode = InitEnvironment.DEFAULT_MODE;
      }
    }
    // Validate mode is safe for use in file paths
    if (!mode.matches("^[a-zA-Z0-9_-]+$")) {
      console(Phase.INIT, "(!) Mode '"+mode+"' contains invalid characters; defaulting to "+InitEnvironment.DEFAULT_MODE);
      mode = InitEnvironment.DEFAULT_MODE;
    }
    // Report
    console(Phase.INIT, "Mode: '"+mode+"'");
    console(Phase.INIT, "Mode: OK ------------------------------------------------------");
    return mode;
  }

  /**
   * Tries to guess the mode based on the configuration files available in a directory.
   *
   * <p>This method looks for a configuration file matching <code>"config-<i>[mode]</i>.xml"</code>.
   *
   * <p>If there is only one such file, this method will use this mode, otherwise this method will
   * return <code>null</code>.
   *
   * @param directory The configuration directory (<code>/WEB-INF/config</code>).
   * @return the mode if only one file.
   */
  private static @Nullable String autoDetect(File directory) {
    String mode = null;
    String[] filenames = directory.list();
    if (filenames != null) {
      for (String name : filenames) {
        if (name.startsWith("config-") && name.endsWith(".xml")) {
          if (mode == null) {
            // Found a config file
            final int prefix = 7;
            final int suffix = 4;
            mode = name.substring(prefix, name.length() - suffix);
          } else {
            console(Phase.INIT, "(!) Multiple modes to choose from!");
            console(Phase.INIT, "(!) Use 'berlioz.mode' or specify only 1 'config-[mode].xml'");
            // multiple config files: unable to choose.
            mode = null;
          }
        }
      }
    } else {
      console(Phase.INIT, "(!) Unable to list config files!");
    }
    return mode;
  }

  // Overlays
  // ----------------------------------------------------------------------------------------------

  /**
   * Unpacks the legacy overlays in <code>WEB-INF/overlays/</code>, reporting each one as deprecated.
   *
   * <p>Legacy overlays are deprecated since 0.14.8 and will no longer be unpacked in 1.0; overlays
   * are ordinary JAR dependencies with a <code>META-INF/berlioz/services.xml</code>.
   *
   * @param contextPath the context path (root of the web application)
   */
  protected static void checkOverlays(File contextPath) {
    List<Overlay> overlays = Overlays.list(contextPath);
    if (overlays.isEmpty()) return;
    console(Phase.INIT, "Overlays: found '"+overlays.size()+"' legacy overlay(s) in WEB-INF/overlays");
    Overlay previous = null;
    // Check if there is already an overlay with the same name
    for (Overlay o : overlays) {
      if (previous != null && previous.name().equals(o.name())) {
        console(Phase.INIT, "(!) Multiple versions of the same overlay found!");
      }
      previous = o;
      try {
        File f  = o.getSource();
        console(Phase.INIT, "(!) Overlays: legacy overlay '"+f.getName()+"' is deprecated and will not be unpacked"
            + " in Berlioz 1.0; package it as an overlay JAR");
        console(Phase.INIT, "Overlays: unpacking '"+f.getName()+"'");
        int count = o.unpack(contextPath);
        console(Phase.INIT, "Overlays: '"+f.getName()+"' - "+count+" files unpacked");
      } catch (IOException ex) {
        console(Phase.INIT, "(!) Unable to unpack overlay: "+ex.getMessage());
      }
    }
  }

  // Services
  // ----------------------------------------------------------------------------------------------

  /**
   * Checking that service configuration is available, either as a filesystem
   * '[config]/services.xml' or as one or more classpath-discovered overlay sources.
   *
   * <p>Classpath overlays (ordinary JAR dependencies contributing a
   * <code>META-INF/berlioz/services.xml</code>) are discovered and reported regardless of whether
   * a filesystem services.xml is also present, so overlays packaged as JARs are not silently
   * merged without any trace in the startup console.
   *
   * @param env The Web application init environment
   */
  private static void checkServices(InitEnvironment env) {
    String servicesFile = env.configFolder() + "/services.xml";
    Path services = env.webInf().toPath().resolve(servicesFile);
    boolean hasFilesystemServices = Files.exists(services);

    List<ServiceSource> classpathOverlays;
    try {
      classpathOverlays = ServiceLoader.getInstance().discoverSources().stream()
          .filter(source -> source.kind() == ServiceSourceKind.CLASSPATH)
          .collect(Collectors.toList());
    } catch (BerliozException ex) {
      console(Phase.INIT, "(!) Service configuration discovery failed; see server logs");
      consoleException(Phase.INIT, ex);
      console(Phase.INIT, "Services: FAIL ------------------------------------------------");
      return;
    }

    if (!classpathOverlays.isEmpty()) {
      console(Phase.INIT, "Overlays: found '" + classpathOverlays.size() + "' classpath overlay(s)");
      for (ServiceSource overlay : classpathOverlays) {
        console(Phase.INIT, "Overlays: " + overlay);
      }
    }

    if (hasFilesystemServices) {
      console(Phase.INIT, "Services: found " + servicesFile);
      console(Phase.INIT, "Services: OK --------------------------------------------------");
    } else if (!classpathOverlays.isEmpty()) {
      console(Phase.INIT, "Services: no " + servicesFile + " - service configuration provided by classpath");
      console(Phase.INIT, "Services: OK --------------------------------------------------");
    } else {
      console(Phase.INIT, "(!) Could not find " + servicesFile);
      console(Phase.INIT, "Services: FAIL ------------------------------------------------");
    }
  }

  // Logging
  // ----------------------------------------------------------------------------------------------

  /**
   * Configures the logging framework.
   *
   * <p>With <code>berlioz.logging=native</code>, no file is looked at and logging is left to the
   * native configuration of the backend. Otherwise, this method looks for a logging configuration
   * in the following order:
   * <ol>
   *   <li><code>logback-<i>[mode]</i>.xml</code> in the application data, then in <code>WEB-INF</code></li>
   *   <li><code>logback.xml</code></li>
   *   <li><code>log4j-<i>[mode]</i>.properties</code> in the application data, then in <code>WEB-INF</code></li>
   *   <li><code>log4j.properties</code></li>
   * </ol>
   *
   * <p>Logback files are only used when SLF4J is bound to logback, see {@link LogbackSetup}.
   *
   * @param env        The initial environment
   * @param factory    The SLF4J logger factory
   * @param option     Whether Berlioz looks for its files
   * @param properties The system properties, to report the native configuration location
   */
  static void configureLogger(InitEnvironment env, ILoggerFactory factory, LoggingOption option,
      UnaryOperator<@Nullable String> properties) {
    LoggingSetup.Recorder recorder = new LoggingSetup.Recorder(env, factory.getClass().getName());
    String nativeProperty = recorder.backend().nativeProperty();
    String nativeValue = nativeProperty != null ? properties.apply(nativeProperty) : null;
    if (nativeProperty != null && nativeValue != null) recorder.nativeSetting(nativeProperty, nativeValue);
    try {
      if (option == LoggingOption.NATIVE) {
        recorder.nativeConfiguration();
        console(Phase.INIT, "Logging: berlioz.logging=native, logging is left to the native configuration of "
            + recorder.backend().label());
        console(Phase.INIT, "Logging: DONE -------------------------------------------------");
        return;
      }
      configureFromFiles(env, factory, recorder, nativeValue != null ? nativeProperty : null);
    } finally {
      recorder.publish();
    }
  }

  /**
   * Configures logging from the first Berlioz file that loads.
   *
   * @param nativeProperty the native configuration location property, if it is set
   */
  private static void configureFromFiles(InitEnvironment env, ILoggerFactory factory,
      LoggingSetup.Recorder recorder, @Nullable String nativeProperty) {
    File appDataConfig = new File(env.appData(), env.configFolder());
    File webInfConfig = new File(env.webInf(), env.configFolder());
    String logbackModeFile = "logback-" + env.mode() + ".xml";
    String log4jModeFile = "log4j-" + env.mode() + ".properties";
    List<File> logback = new ArrayList<>();
    List<File> log4j = new ArrayList<>();
    logback.add(new File(appDataConfig, logbackModeFile));
    log4j.add(new File(appDataConfig, log4jModeFile));
    if (env.hasAppData()) {
      logback.add(new File(webInfConfig, logbackModeFile));
      log4j.add(new File(webInfConfig, log4jModeFile));
    }
    logback.add(new File(webInfConfig, "logback.xml"));
    log4j.add(new File(webInfConfig, "log4j.properties"));
    Function<File, String> label = file -> toLabelledPath(file, env.appData(), env.webInf());
    if (configureLogback(factory, logback, label, recorder, nativeProperty)) return;
    for (File file : log4j) {
      if (configureLog4j(file, label.apply(file), recorder)) return;
    }
    // Unable to configure logging
    console(Phase.INIT, "Logging: no logging configured, looked for:");
    for (File file : logback) console(Phase.INIT, "Logging:   " + label.apply(file));
    for (File file : log4j) console(Phase.INIT, "Logging:   " + label.apply(file));
    console(Phase.INIT, "Logging: DONE -------------------------------------------------");
  }

  /**
   * Returns what Berlioz did to configure logging when the application started.
   *
   * <p>The snapshot lists each configuration file in the order Berlioz considered it, with its
   * framework (<code>logback</code> or <code>log4j</code>), its folder (<code>webinf</code> or
   * <code>appdata</code>), its path relative to that folder and its outcome: <code>absent</code>,
   * <code>ignored</code> (a logback file while SLF4J is not bound to logback), <code>loaded</code>,
   * <code>loaded-with-errors</code> or <code>failed</code>. The file in use is marked
   * <code>in-use</code>. The problems reported while loading a file and the reason of a failure
   * are only included when <code>berlioz.errors.detail</code> is <code>standard</code> or
   * <code>full</code>; absolute folder paths are removed from them.
   *
   * <p>It also reports the <code>backend</code> that SLF4J uses (<code>logback</code>,
   * <code>log4j2</code>, <code>jul</code>, <code>simple</code>, <code>nop</code> or
   * <code>unknown</code>), and the <code>configuration</code>: <code>file</code> when Berlioz
   * loaded one of its files, <code>console-default</code> when its files failed so that it logs to
   * the console, <code>native</code> when <code>berlioz.logging=native</code> so that it looked at
   * no file, or <code>none</code> when it looked and applied nothing. When the documented system
   * property locating the native configuration of the backend is set, it is reported as
   * <code>native-setting</code>, with its <code>name</code> and its <code>value</code>, where the
   * application data and <code>WEB-INF</code> folders are replaced by <code>[appdata]</code> and
   * <code>[webinf]</code>, and credentials are redacted, at every detail level. This is a hint:
   * Berlioz does not check whether the backend used it, and its absence does not mean that the
   * backend has no configuration.
   *
   * <p>It reports the startup only: an application may reconfigure logging afterwards.
   *
   * @return the safe snapshot of the logging configuration at startup
   * @since 0.14.6
   */
  public static ConfigurationSnapshot loggingSnapshot() {
    return LoggingSetup.diagnosticSnapshot();
  }

  /**
   * Configures logback from the first candidate file that loads.
   *
   * @param factory    The SLF4J logger factory.
   * @param candidates The logback configuration files in the order to try.
   * @param label      Names a file in the messages, with the folder it is in.
   * @param recorder   Records what is done with each file.
   * @param nativeProperty The native configuration location property, if it is set
   * @return <code>true</code> if logback is configured;
   *         <code>false</code> if no file exists or logback is not used.
   */
  @SuppressWarnings("java:S1181") // LinkageError: an unsupported logback version must not prevent Berlioz from starting
  private static boolean configureLogback(ILoggerFactory factory, List<File> candidates, Function<File, String> label,
      LoggingSetup.Recorder recorder, @Nullable String nativeProperty) {
    // Compare names so that no logback class is loaded when logback is absent
    if (!LogbackSetup.LOGGER_CONTEXT_CLASS.equals(factory.getClass().getName())) {
      for (File file : candidates) {
        if (file.exists()) {
          console(Phase.INIT, "(!) Logging: found "+label.apply(file)+" but SLF4J does not use logback ("+factory.getClass().getName()+"), file ignored");
        }
      }
      recordIgnored(candidates, recorder);
      return false;
    }
    try {
      LogbackSetup.Result result = LogbackSetup.configure(factory, candidates, label, message -> console(Phase.INIT, message));
      for (LogbackSetup.Attempt attempt : result.attempts()) {
        recorder.candidate(LOGBACK, attempt.file(), attempt.outcome().label(), attempt.problems(), attempt.failure());
      }
      File loaded = result.loaded();
      if (result.consoleDefault()) recorder.consoleDefault();
      else if (loaded != null) recorder.configured(LOGBACK, loaded);
      if (nativeProperty != null && result.isConfigured()) {
        String used = loaded != null ? label.apply(loaded) + " was used" : "Berlioz applied its console default";
        console(Phase.INIT, "(!) Logging: '" + nativeProperty + "' is set, but " + used
            + "; set berlioz.logging=native to leave configuration to the backend");
      }
      return result.isConfigured();
    } catch (LinkageError error) {
      console(Phase.INIT, "(!) Logging: unsupported logback version, logging configuration files ignored");
      console(Phase.INIT, error.toString());
      recordIgnored(candidates, recorder);
      return false;
    }
  }

  private static void recordIgnored(List<File> candidates, LoggingSetup.Recorder recorder) {
    for (File file : candidates) {
      recorder.candidate(LOGBACK, file, file.exists() ? "ignored" : "absent", List.of(), null);
    }
  }

  /**
   * Attempts to configure the logger through reflection.
   *
   * <p>Log4j 1 configuration files are deprecated and will no longer be loaded in Berlioz 1.0.
   *
   * @param configuration The log4j configuration file.
   * @param name          Names the file in the messages, with the folder it is in.
   * @param recorder      Records what is done with the file.
   * @return <code>true</code> if configuration was successful;
   *         <code>false</code> in case of any error.
   */
  private static boolean configureLog4j(File configuration, String name, LoggingSetup.Recorder recorder) {
    boolean configured = false;
    if (configuration.exists()) {
      console(Phase.INIT, "Logging: found "+name+" [log4j config file]");
      try {
        Class<?> configurator = Class.forName("org.apache.log4j.PropertyConfigurator");
        Method m = configurator.getDeclaredMethod("configure", String.class);
        m.invoke(null, configuration.getAbsolutePath());
        configured = true;
        console(Phase.INIT, "Logging: log4j config file OK");
        reportLegacyLog4j(recorder.backend());
        console(Phase.INIT, "Logging: OK ---------------------------------------------------");
        recorder.candidate(LOG4J, configuration, "loaded", List.of(), null);
        recorder.configured(LOG4J, configuration);
      } catch (ClassNotFoundException ex) {
        console(Phase.INIT, "(!) Logging: attempt to load Log4j configuration failed!");
        console(Phase.INIT, "(!) Logging: Log4j could not be found on classpath!");
        recorder.candidate(LOG4J, configuration, "failed", List.of(), "Log4j could not be found on the classpath");
      } catch (Exception ex) {
        console(Phase.INIT, "(!) Logging: attempt to load Log4j configuration failed!");
        consoleException(Phase.INIT, ex);
        Throwable cause = ex instanceof InvocationTargetException && ex.getCause() != null ? ex.getCause() : ex;
        recorder.candidate(LOG4J, configuration, "failed", List.of(), cause.toString());
      }
    } else {
      recorder.candidate(LOG4J, configuration, "absent", List.of(), null);
    }
    return configured;
  }

  /**
   * Reports that Log4j 1 configuration files are deprecated, and that SLF4J may not use Log4j 1.
   *
   * @param backend The logging backend that SLF4J uses.
   */
  private static void reportLegacyLog4j(LoggingBackend backend) {
    console(Phase.INIT, "(!) Logging: Log4j 1 configuration files are deprecated and will not be loaded in Berlioz 1.0");
    if (backend != LoggingBackend.UNKNOWN) {
      console(Phase.INIT, "(!) Logging: SLF4J uses " + backend.label() + "; this legacy configuration may not configure Berlioz logs");
    }
  }

  // Global settings
  // ----------------------------------------------------------------------------------------------

  /**
   * Checking that the global setting is loaded properly.
   */
  @SuppressWarnings("removal") // XML_HEADER_VERSION removed in 1.0; logged during init until then
  private static void loadSettings() {
    File modeConfigFile = GlobalSettings.getModeConfigFile();
    File defaultConfigFile = GlobalSettings.getDefaultConfigFile();
    String mode = GlobalSettings.getMode();
    if (modeConfigFile != null || defaultConfigFile != null) {
      File appData = GlobalSettings.getAppData();
      File webInf = GlobalSettings.getWebInf();
      if (modeConfigFile != null) {
        console(Phase.INIT, "Config: found "+toLabelledPath(modeConfigFile, appData, webInf));
      }
      if (defaultConfigFile != null) {
        console(Phase.INIT, "Config: found "+toLabelledPath(defaultConfigFile, appData, webInf));
      }
      boolean loaded = GlobalSettings.load();
      if (loaded) {
        console(Phase.INIT, "Config: loaded OK ("+GlobalSettings.countProperties()+" properties found)");
        console(Phase.INIT, "Config: HTTP Compression = "+GlobalSettings.get(BerliozOption.HTTP_COMPRESSION));
        console(Phase.INIT, "Config: XSLT Caching = "+GlobalSettings.get(BerliozOption.XSLT_CACHE));
        console(Phase.INIT, "Config: XSLT Sensitivity = "+GlobalSettings.get(BerliozOption.XSLT_SENSITIVITY));
        console(Phase.INIT, "Config: XML Strict Parse = "+GlobalSettings.get(BerliozOption.XML_PARSE_STRICT));
        console(Phase.INIT, "Config: XML Header Version = "+GlobalSettings.get(BerliozOption.XML_HEADER_VERSION));
        console(Phase.INIT, "Config: OK ----------------------------------------------------");
      } else {
        console(Phase.INIT, "(!) Unable to load global settings ");
        console(Phase.INIT, "Config: FAIL --------------------------------------------------");
      }
    } else {
      console(Phase.INIT, "(!) Could not find config.xml, config.properties, config-"+mode+".xml or config-"+mode+".properties");
      console(Phase.INIT, "Config: FAIL --------------------------------------------------");
    }
  }

  // Lifecycle listeners
  // ----------------------------------------------------------------------------------------------

  /**
   * Checking that the global settings are loaded properly.
   *
   * @param listenerClass The lifecycle listener class.
   */
  protected void registerListener(String listenerClass) {
    LifecycleListener listener = null;
    // Instantiate
    try {
      Class<? extends LifecycleListener> c = Class.forName(listenerClass).asSubclass(LifecycleListener.class);
      listener = c.getDeclaredConstructor().newInstance();
    } catch (ClassNotFoundException ex) {
      console(Phase.INIT, "Lifecycle: (!) Unable to find class for listener:");
      console(Phase.INIT, "  "+listenerClass);
    } catch (ClassCastException ex) {
      console(Phase.INIT, "Lifecycle: (!) Class does not implement LifecycleListener:");
      console(Phase.INIT, "  "+listenerClass);
    } catch (IllegalAccessException ex) {
      console(Phase.INIT, "Lifecycle: (!) Unable to access lifecycle listener:");
      console(Phase.INIT, "  "+ex.getMessage());
    } catch (InstantiationException ex) {
      console(Phase.INIT, "Lifecycle: (!) Unable to instantiate lifecycle listener:");
      console(Phase.INIT, "  "+ex.getMessage());
    } catch (NoSuchMethodException ex) {
      console(Phase.INIT, "Lifecycle: (!) Unable to find no-arg constructor for lifecycle listener:");
      console(Phase.INIT, "  "+ex.getMessage());
    } catch (InvocationTargetException ex) {
      console(Phase.INIT, "Lifecycle: (!) Unable to instantiate lifecycle listener:");
      Throwable cause = ex.getCause();
      console(Phase.INIT, "  "+(cause != null ? cause.getMessage() : ex.getMessage()));
    }
    // Start
    if (listener != null) {
      this.listeners.add(listener);
    }
  }

  /**
   * Checking that the global settings are loaded properly.
   */
  private void startListeners() {
    // Start
    if (!this.listeners.isEmpty()) {
      boolean ok = true;
      for (LifecycleListener listener : this.listeners) {
        try {
          ok = ok && listener.start();
          console(Phase.INIT, "Lifecycle: started "+listener.getClass().getSimpleName());
        } catch (Exception ex) {
          ok = false;
          consoleException(Phase.INIT, ex);
        }
      }
      if (ok) {
        console(Phase.INIT, "Lifecycle: OK -------------------------------------------------");
      } else {
        console(Phase.INIT, "(!) Unable to start Lifecycle listener");
        console(Phase.INIT, "Lifecycle: FAIL -----------------------------------------------");
      }

    } else {
      console(Phase.INIT, "Lifecycle: OK (No listeners)");
    }
  }

  /**
   * Returns the path of the file relative to the folder that contains it, labelled
   * <code>[appdata]</code> or <code>[webinf]</code>.
   *
   * <p>The mode configuration may be found in either folder, and the application data folder
   * may be the <code>WEB-INF</code> folder or be inside it, so the deeper folder is tried first.
   *
   * @param file    The file.
   * @param appData The application data folder, if known.
   * @param webInf  The <code>WEB-INF</code> folder, if known.
   * @return the labelled relative path if the file is in one of the folders; the full path otherwise.
   */
  static String toLabelledPath(File file, @Nullable File appData, @Nullable File webInf) {
    Path path = file.toPath().toAbsolutePath().normalize();
    Path app = appData != null ? appData.toPath().toAbsolutePath().normalize() : null;
    Path web = webInf != null ? webInf.toPath().toAbsolutePath().normalize() : null;
    boolean appDataFirst = app != null && (web == null || (!app.equals(web) && app.startsWith(web)));
    if (appDataFirst && path.startsWith(app)) return "[appdata]/" + toSlashPath(app.relativize(path));
    if (web != null && path.startsWith(web)) return "[webinf]/" + toSlashPath(web.relativize(path));
    if (app != null && path.startsWith(app)) return "[appdata]/" + toSlashPath(app.relativize(path));
    return file.getPath();
  }

  private static String toSlashPath(Path relative) {
    return relative.toString().replace('\\', '/');
  }

  /**
   * Log what the initializer is doing in the console.
   *
   * @param phase   the initialization phase.
   * @param message the message to log.
   */
  @SuppressWarnings("java:S106") // Writing to System.out is intentional here; logging isn't configured yet!
  private static void console(Phase phase, String message) {
    System.out.println(ConsoleStyle.DEFAULT.line("[BERLIOZ_"+phase+"]", message));
  }

  private static void consoleException(Phase phase, Exception ex) {
    console(phase, ex.toString());
    for (StackTraceElement el : ex.getStackTrace()) {
      console(phase, "    at " + el);
    }
    Throwable cause = ex.getCause();
    if (cause != null) {
      console(phase, "Caused by: " + cause);
    }
  }

}
