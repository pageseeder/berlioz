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
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.BooleanSupplier;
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
import org.pageseeder.berlioz.ListenerOutput;
import org.pageseeder.berlioz.InitEnvironment;
import org.pageseeder.berlioz.content.ServiceLoader;
import org.pageseeder.berlioz.content.ServiceSource;
import org.pageseeder.berlioz.content.ServiceSourceKind;
import org.pageseeder.berlioz.servlet.Overlays.Overlay;
import org.pageseeder.berlioz.servlet.StartupReport.Section;
import org.pageseeder.berlioz.util.SafeStrings;
import org.slf4j.ILoggerFactory;
import org.slf4j.LoggerFactory;

/**
 * This class initializes a Berlioz application.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.9
 * @since 0.11.0
 */
public abstract class AppInitializer {

  private static final String CONSOLE_RULE = "===============================================================";

  /**
   * The label of the line with the root of the application.
   */
  private static final String ROOT = "Root";

  private static final String LOGBACK = "logback";

  private static final String LOG4J = "log4j";

  /**
   * The start of the label of a path in the <code>WEB-INF</code> folder.
   */
  private static final String WEBINF_LABEL = "[webinf]/";

  /**
   * The start of the label of a path in the application data folder.
   */
  private static final String APPDATA_LABEL = "[appdata]/";

  /**
   * The start of the name of a mode configuration file, such as <code>config-dev.xml</code>.
   */
  private static final String MODE_CONFIG_PREFIX = "config-";

  /**
   * The list of lifecycle listeners notified when Berlioz starts and stops.
   */
  private final List<LifecycleListener> listeners;

  /**
   * The <code>WEB-INF</code> folder.
   */
  private final File webInf;

  /**
   * The report of the current phase.
   */
  private StartupReport report = new StartupReport("[BERLIOZ_INIT]", ConsoleLevel.NORMAL, ConsoleStyle.DEFAULT,
      AppInitializer::println);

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
    this.webInf = Objects.requireNonNull(webInf, "WEB-INF must be specified");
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
   *
   * <p>If an unexpected exception ends the initialization, what is left of the report is printed,
   * then a last line with the exception, which is rethrown.
   */
  @SuppressWarnings("java:S1181") // Rethrown: only caught to print the report, which would be lost otherwise
  public final void init() {
    this.report = newReport(Phase.INIT);
    String mode;
    try {
      mode = initialize(this.report);
    } catch (RuntimeException | Error ex) {
      long elapsed = this.report.elapsed();
      this.report.abort("Failed to start after " + elapsed + " ms",
          name() + " failed to start after " + elapsed + " ms", ex);
      throw ex;
    }

    // All done
    this.report.legacy("Done!");
    this.report.legacy(CONSOLE_RULE);
    long elapsed = this.report.elapsed();
    String started = successfully(this.report, "started");
    this.report.finish(capitalize(started) + " in " + elapsed + " ms",
        name() + ' ' + started + " in " + elapsed + " ms (mode " + mode + ")");
  }

  /**
   * Runs each step of the initialization, see {@link #init()}.
   *
   * @return the mode
   */
  private String initialize(StartupReport report) {
    report.legacy(CONSOLE_RULE);
    String title = "Starting " + name();
    report.legacy(title + "...");
    report.legacy("Application base: " + this.webInf.getAbsolutePath());
    report.banner(title, facts());
    report.header(ROOT, root());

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
    report.flush(Section.MODE, Section.APPDATA);

    // Set up the Global settings
    GlobalSettings.setup(env);

    // Check for overlays
    deployOverlays();

    // Checking that the 'config/services.xml' is there
    checkServices(env, report);
    report.flush(Section.OVERLAYS, Section.SERVICES);

    // Configuring the logger
    Setting loggingSetting = setting(Option.LOGGING);
    if (loggingSetting != null) report.legacy(loggingSetting.legacy());
    LoggingOption logging = LoggingOption.parse(loggingSetting != null ? loggingSetting.value() : null, message -> {
      report.legacy(message);
      report.warn(Section.LOGGING, "invalid " + StartupReport.code(Option.LOGGING.property)
          + " value, expected " + StartupReport.code("auto") + " or " + StartupReport.code("native")
          + "; using " + StartupReport.code("auto"));
    });
    configureLogger(env, LoggerFactory.getILoggerFactory(), logging, System::getProperty, report);
    report.flush(Section.LOGGING);
    report.loggingReady();

    // Add the lifecycle listener
    addLifecycleListener();

    // Load the global settings (last so that listeners can be notified of the load)
    loadSettings(report);
    report.flush(Section.CONFIG);

    // Send 'start' event to lifecycle listener (after the configuration is loaded)
    startListeners();
    return mode;
  }

  /**
   * Stop the Berlioz application.
   *
   * <p>The lifecycle listeners are stopped with {@link LifecycleListener#stop()}, in the reverse
   * order they were started, so that a listener stops before those it may depend on.
   */
  public final void destroy() {
    this.report = newReport(Phase.STOP);
    this.report.loggingReady();
    this.report.legacy(CONSOLE_RULE);
    this.report.legacy("Stopping " + name() + "...");
    this.report.legacy("Application Base: "+this.webInf.getAbsolutePath());
    this.report.banner("Stopping " + name(), facts());
    this.report.header(ROOT, root());
    if (!this.listeners.isEmpty()) {
      this.report.legacy("Lifecycle: Invoking listeners");
      int stopped = 0;
      List<LifecycleListener> reversed = new ArrayList<>(this.listeners);
      Collections.reverse(reversed);
      for (LifecycleListener listener : reversed) {
        String name = listener.getClass().getSimpleName();
        try {
          if (callListener(name, listener::stop)) {
            stopped++;
            this.report.verbose(Section.LIFECYCLE, "stopped " + StartupReport.code(name));
          } else {
            this.report.fail(Section.LIFECYCLE, StartupReport.code(name) + " failed to stop");
          }
        } catch (Exception ex) {
          this.report.legacy("(!) Unable to stop Lifecycle listener: "+name);
          this.report.fail(Section.LIFECYCLE, StartupReport.code(name) + " failed to stop", ex);
        }
      }
      if (stopped > 0) this.report.ok(Section.LIFECYCLE, StartupReport.plural(stopped, "listener") + " stopped");
      this.listeners.clear();
    } else {
      this.report.legacy("Lifecycle: OK (No listener)");
      this.report.ok(Section.LIFECYCLE, "no listeners");
    }

    this.report.legacy("Bye now!");
    this.report.legacy(CONSOLE_RULE);
    long elapsed = this.report.elapsed();
    String stopped = successfully(this.report, "stopped");
    this.report.finish(capitalize(stopped) + " in " + elapsed + " ms",
        name() + ' ' + stopped + " in " + elapsed + " ms");
  }

  /**
   * @return the absolute path of the root of the application, the folder that contains <code>WEB-INF</code>
   */
  private String root() {
    File absoluteWebInf = this.webInf.getAbsoluteFile();
    File root = absoluteWebInf.getParentFile();
    return (root != null ? root : absoluteWebInf).getPath();
  }

  /**
   * @return the verb followed by <code>successfully</code> when the report has no errors or warnings
   */
  private static String successfully(StartupReport report, String verb) {
    return report.errors() == 0 && report.warnings() == 0 ? verb + " successfully" : verb;
  }

  private static String capitalize(String text) {
    return Character.toUpperCase(text.charAt(0)) + text.substring(1);
  }

  /**
   * Returns a report for the phase, at the level set with <code>berlioz.console</code>.
   *
   * <p>An invalid level is reported as a warning in the Mode section.
   */
  private StartupReport newReport(Phase phase) {
    Setting setting = setting(Option.CONSOLE);
    List<String> invalid = new ArrayList<>(1);
    ConsoleLevel level = ConsoleLevel.parse(setting != null ? setting.value() : null, invalid::add);
    StartupReport created = new StartupReport("[BERLIOZ_" + phase + "]", level, ConsoleStyle.DEFAULT, AppInitializer::println);
    if (phase == Phase.INIT) {
      for (String message : invalid) created.warn(Section.MODE, message);
    }
    return created;
  }

  /**
   * Returns the name and version of Berlioz, such as <code>Berlioz 0.14.8</code>.
   */
  private static String name() {
    return "Berlioz " + GlobalSettings.getVersion();
  }

  /**
   * Returns the facts that follow the title of the first line: the versions of Java and the servlet container.
   */
  private String facts() {
    String separator = ConsoleStyle.DEFAULT.separator();
    StringBuilder line = new StringBuilder();
    line.append(separator).append("Java ").append(System.getProperty("java.version"));
    String server = getServerInfo();
    if (server != null) line.append(separator).append(SafeStrings.forDiagnostic(server));
    return line.toString();
  }

  // Abstract initialization methods to implement
  // --------------------------------------------------------------------------

  /**
   * Returns the value of an initialization option and where it came from.
   *
   * @param option The option
   * @return the setting if the option is specified in the configuration.
   */
  abstract @Nullable Setting setting(Option option);

  /**
   * @return the name and version of the servlet container, if known.
   */
  abstract @Nullable String getServerInfo();

  /**
   * Deploys the overlays
   */
  abstract void deployOverlays();

  /**
   * Adds a lifecycle listener defined in the configuration
   */
  abstract void addLifecycleListener();

  /**
   * An initialization option, with the names it is set with in each place.
   */
  enum Option {

    /** The name of the folder within WEB-INF that contains the configuration. */
    CONFIG("config", "berlioz.config", "BERLIOZ_CONFIG", "Config folder: defined with "),

    /** The path to the application data folder. */
    APPDATA("appdata", "berlioz.appdata", "BERLIOZ_APPDATA", "AppData: defined with "),

    /** The mode, such as <code>dev</code> or <code>production</code>. */
    MODE("mode", "berlioz.mode", "BERLIOZ_MODE", "Mode: defined with "),

    /** How logging is configured, see {@link LoggingOption}. */
    LOGGING("logging", "berlioz.logging", "BERLIOZ_LOGGING", "Logging: option defined with "),

    /** The level of detail of the startup console, see {@link ConsoleLevel}. */
    CONSOLE("console", "berlioz.console", "BERLIOZ_CONSOLE", null);

    /** The name of the servlet init-parameter. */
    private final String parameter;

    /** The name of the context init-parameter and of the system property. */
    private final String property;

    /** The name of the environment variable. */
    private final String variable;

    /** The start of the legacy console line, or <code>null</code> for none. */
    private final @Nullable String legacyPrefix;

    Option(String parameter, String property, String variable, @Nullable String legacyPrefix) {
      this.parameter = parameter;
      this.property = property;
      this.variable = variable;
      this.legacyPrefix = legacyPrefix;
    }
  }

  /**
   * The value of an initialization option and where it came from.
   */
  static final class Setting {

    private final String value;
    private final String origin;
    private final String legacy;

    /**
     * @param value  The value
     * @param origin Where it came from, such as <code>system property berlioz.mode</code>, with the name
     *               marked by {@link StartupReport#code(Object)} for the report
     * @param legacy The line printed by the legacy console, empty for none
     */
    Setting(String value, String origin, String legacy) {
      this.value = value;
      this.origin = origin;
      this.legacy = legacy;
    }

    String value() {
      return this.value;
    }

    String origin() {
      return this.origin;
    }

    String legacy() {
      return this.legacy;
    }
  }

  /**
   * Returns the setting from an initialization parameter, if defined.
   *
   * @param value        The value of the parameter, if defined
   * @param kind         The kind of parameter, such as <code>servlet init-parameter</code>
   * @param name         The name of the parameter
   * @param legacyPrefix The start of the legacy line, such as <code>Mode: defined with </code>, or <code>null</code> for none
   */
  private static @Nullable Setting parameter(@Nullable String value, String kind, String name, @Nullable String legacyPrefix) {
    if (value == null) return null;
    return new Setting(value, kind + " " + StartupReport.code(name), legacyPrefix != null ? legacyPrefix + kind + " '" + name + "'" : "");
  }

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

    private static final String KIND = "servlet init-parameter";

    /**
     * The servlet context.
     */
    private final ServletConfig config;

    public ServletConfigInitializer(ServletConfig config, List<LifecycleListener> listeners) {
      super(config.getServletContext(), listeners);
      this.config = Objects.requireNonNull(config, "Servlet config must be specified");
    }

    @Override
    @Nullable Setting setting(Option option) {
      Setting setting = parameter(this.config.getInitParameter(option.parameter), KIND, option.parameter, option.legacyPrefix);
      return setting != null ? setting : super.setting(option);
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

    private static final String KIND = "context init-parameter";

    /**
     * The servlet context.
     */
    private final ServletContext context;

    public ServletContextInitializer(ServletContext context, List<LifecycleListener> listeners) {
      super(ServletContexts.root(context), listeners);
      this.context = Objects.requireNonNull(context, "Servlet context must be specified");
    }

    @Override
    @Nullable Setting setting(Option option) {
      String value = this.context.getInitParameter(option.property);
      if (option == Option.CONFIG && value != null) {
        // The legacy console names it a servlet init-parameter
        return new Setting(value, KIND + " " + StartupReport.code(option.property),
            option.legacyPrefix + "servlet init-parameter '" + option.property + "'");
      }
      Setting setting = parameter(value, KIND, option.property, option.legacyPrefix);
      return setting != null ? setting : super.setting(option);
    }

    @Override
    @Nullable String getServerInfo() {
      return this.context.getServerInfo();
    }

    @Override
    void deployOverlays() {
      File contextPath = ServletContexts.root(this.context);
      checkOverlays(contextPath, report());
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
   * This application initializer configures the application from system properties and
   * environment variables.
   */
  private static class SystemInitializer extends AppInitializer {

    private final File root;

    public SystemInitializer(File root, List<LifecycleListener> listeners) {
      super(new File(root, "WEB-INF"), listeners);
      this.root = root;
    }

    @Override
    @Nullable Setting setting(Option option) {
      Setting setting = parameter(System.getProperty(option.property), "system property", option.property, option.legacyPrefix);
      return setting != null ? setting
          : parameter(System.getenv(option.variable), "environment variable", option.variable, option.legacyPrefix);
    }

    @Override
    @Nullable String getServerInfo() {
      return null;
    }

    @Override
    void deployOverlays() {
      checkOverlays(this.root, report());
    }

    @Override
    void addLifecycleListener() {
      // No lifecycle listener required for this context
    }

  }


  // Config folder
  // ----------------------------------------------------------------------------------------------

  /**
   * Checks the config folder, reported in the Config section.
   */
  private String setupConfigFolder(File webinf) {
    Setting setting = setting(Option.CONFIG);
    String configFolder = setting != null ? setting.value() : InitEnvironment.DEFAULT_CONFIG_DIRECTORY;
    if (setting != null) this.report.legacy(setting.legacy());
    // Reject names with unsafe characters to prevent path traversal, and use the default instead
    if (!configFolder.matches("^\\w+$")) {
      String name = SafeStrings.forDiagnostic(configFolder);
      return rejectConfigFolder("Config folder name '" + name + "' is invalid; only alphanumerics and underscores are allowed",
          "invalid config folder name " + StartupReport.code(name) + ", expected letters, digits and underscores");
    }
    File config = new File(webinf, configFolder);
    String label = WEBINF_LABEL + configFolder;
    String folder = "config folder " + label;
    boolean inside;
    try {
      inside = config.getCanonicalPath().startsWith(webinf.getCanonicalPath() + File.separator);
    } catch (IOException ex) {
      return configFolderProblem(configFolder, SafeStrings.forDiagnostic(String.valueOf(ex.getMessage())),
          "cannot resolve the " + folder + ": " + reason(ex));
    }
    // Verify the resolved path stays within WEB-INF, such as through a symbolic link
    if (!inside) {
      String legacy = "Config folder '" + configFolder + "' resolves outside the WEB-INF directory";
      String message = folder + " resolves outside WEB-INF";
      // There is no other folder to use instead of the default one
      if (!InitEnvironment.DEFAULT_CONFIG_DIRECTORY.equals(configFolder)) return rejectConfigFolder(legacy, message);
      return configFolderProblem(configFolder, legacy + ".", message);
    }
    if (!config.exists()) {
      return configFolderProblem(configFolder, "The specified config folder '/WEB-INF/" + configFolder + "' does not exist.",
          folder + " does not exist");
    }
    if (!config.isDirectory()) {
      return configFolderProblem(configFolder, "The specified config folder '/WEB-INF/" + configFolder + "' is not a directory.",
          folder + " is not a directory");
    }
    this.report.legacy("Config folder: Using '"+configFolder+"'");
    if (setting != null) {
      this.report.detail(Section.CONFIG, folder + " (" + setting.origin() + ")");
    }
    return configFolder;
  }

  /**
   * Reports that the config folder cannot be used and returns it all the same, as there is no other to use.
   *
   * @param folder  The config folder
   * @param legacy  The line of the legacy console, safe to print
   * @param message The report line, safe to print
   * @return the config folder
   */
  private String configFolderProblem(String folder, String legacy, String message) {
    this.report.legacy("(!) Unable to setup application config folder");
    this.report.legacy("(!) " + legacy);
    this.report.fail(Section.CONFIG, message);
    return folder;
  }

  /**
   * Reports that the config folder cannot be used and returns the default one instead.
   *
   * @param legacy  Why the config folder cannot be used on the legacy console, safe to print, without a final period
   * @param message Why the config folder cannot be used, safe to print
   * @return the default config folder
   */
  private String rejectConfigFolder(String legacy, String message) {
    String folder = InitEnvironment.DEFAULT_CONFIG_DIRECTORY;
    this.report.legacy("(!) Unable to setup application config folder");
    this.report.legacy("(!) " + legacy + "; using '" + folder + "'");
    this.report.fail(Section.CONFIG, message + "; using " + StartupReport.code(folder));
    return folder;
  }

  // Application data folder
  // ----------------------------------------------------------------------------------------------

  /**
   * Configure the AppData directory from the current context.
   */
  private @Nullable File configureAppData() {
    Setting setting = setting(Option.APPDATA);
    if (setting == null) {
      // Fallback on /WEB-INF
      this.report.legacy("AppData: default to Web application /WEB-INF folder");
      this.report.legacy("AppData: OK ---------------------------------------------------");
      this.report.ok(Section.APPDATA, "[webinf] (default)");
      return null;
    }
    this.report.legacy(setting.legacy());
    try {
      File appData = new File(setting.value()).getCanonicalFile();
      String path = SafeStrings.forDiagnostic(appData.getAbsolutePath());
      boolean created = false;

      // Check (and create) directory
      if (!appData.exists()) {
        Files.createDirectories(appData.toPath());
        this.report.legacy("AppData: created specified appdata folder");
        created = true;
      } else if (!appData.isDirectory()) {
        return appDataProblem(setting, "The specified appdata folder " + path + " is not a directory.", path + " is not a directory");
      }

      // Report
      this.report.legacy("AppData: '"+path+"'");
      this.report.legacy("AppData: OK ---------------------------------------------------");
      StartupReport.Entry entry = this.report.ok(Section.APPDATA, path + " (" + setting.origin() + ")");
      if (created) entry.verbose("created");
      return appData;

    } catch (IOException ex) {
      return appDataProblem(setting, SafeStrings.forDiagnostic(String.valueOf(ex.getMessage())), reason(ex));
    }
  }

  /**
   * Reports that the application data folder cannot be used, so that <code>/WEB-INF</code> is used instead.
   *
   * @param setting The setting of the application data folder
   * @param legacy  The line of the legacy console, safe to print
   * @param reason  Why the folder cannot be used, safe to print
   * @return always <code>null</code>
   */
  private @Nullable File appDataProblem(Setting setting, String legacy, String reason) {
    this.report.legacy("(!) Unable to setup application data folder");
    this.report.legacy("(!) " + legacy);
    this.report.legacy("AppData: FAIL --------------------------------------------------");
    this.report.fail(Section.APPDATA, "cannot use the application data folder from " + setting.origin()
        + ": " + reason + "; using [webinf]");
    return null;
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
    Setting setting = setting(Option.MODE);
    String mode;
    String origin;
    if (setting != null) {
      this.report.legacy(setting.legacy());
      mode = setting.value();
      origin = setting.origin();
    } else {
      mode = autoDetect(new File(appData, configFolder), this.report);
      if (mode != null) {
        this.report.legacy("Mode: auto-detected modes configuration file.");
        origin = "auto-detected from " + StartupReport.code(MODE_CONFIG_PREFIX + mode + ".xml");
      } else {
        this.report.legacy("Mode: defaulting to "+InitEnvironment.DEFAULT_MODE);
        mode = InitEnvironment.DEFAULT_MODE;
        origin = "default";
      }
    }
    // Validate mode is safe for use in file paths
    if (!mode.matches("^[a-zA-Z0-9_-]+$")) {
      this.report.legacy("(!) Mode '"+SafeStrings.forDiagnostic(mode)+"' contains invalid characters; defaulting to "+InitEnvironment.DEFAULT_MODE);
      this.report.warn(Section.MODE, "the mode from " + origin + " contains invalid characters; using "
          + StartupReport.code(InitEnvironment.DEFAULT_MODE));
      mode = InitEnvironment.DEFAULT_MODE;
      origin = "default";
    }
    // Report
    this.report.legacy("Mode: '"+mode+"'");
    this.report.legacy("Mode: OK ------------------------------------------------------");
    this.report.ok(Section.MODE, StartupReport.code(mode) + " (" + origin + ")");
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
   * @param report    Where to report what is done.
   * @return the mode if only one file.
   */
  private static @Nullable String autoDetect(File directory, StartupReport report) {
    String mode = null;
    String[] filenames = directory.list();
    if (filenames == null) {
      report.legacy("(!) Unable to list config files!");
      if (directory.isDirectory()) report.warn(Section.MODE, "cannot list the files of the config folder");
      else report.verbose(Section.MODE, "no config folder to auto-detect the mode from");
      return null;
    }
    boolean multiple = false;
    for (String name : filenames) {
      if (name.startsWith(MODE_CONFIG_PREFIX) && name.endsWith(".xml")) {
        if (mode == null) {
          // Found a config file
          mode = name.substring(MODE_CONFIG_PREFIX.length(), name.length() - ".xml".length());
        } else {
          report.legacy("(!) Multiple modes to choose from!");
          report.legacy("(!) Use 'berlioz.mode' or specify only 1 'config-[mode].xml'");
          multiple = true;
          // multiple config files: unable to choose.
          mode = null;
        }
      }
    }
    if (multiple) {
      report.warn(Section.MODE, "several " + StartupReport.code("config-[mode].xml") + " files to choose from; set "
          + StartupReport.code(Option.MODE.property) + " or keep only one");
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
   * @param report      where to report what is done
   */
  static void checkOverlays(File contextPath, StartupReport report) {
    List<Overlay> overlays = Overlays.list(contextPath);
    if (overlays.isEmpty()) return;
    report.legacy("Overlays: found '"+overlays.size()+"' legacy overlay(s) in WEB-INF/overlays");
    Overlay previous = null;
    // Check if there is already an overlay with the same name
    for (Overlay o : overlays) {
      if (previous != null && previous.name().equals(o.name())) {
        report.legacy("(!) Multiple versions of the same overlay found!");
        report.warn(Section.OVERLAYS, "several versions of the legacy overlay " + StartupReport.code(o.name()));
      }
      previous = o;
      File f = o.getSource();
      report.legacy("(!) Overlays: legacy overlay '"+f.getName()+"' is deprecated and will not be unpacked"
          + " in Berlioz 1.0; package it as an overlay JAR");
      StartupReport.Entry entry = report.warn(Section.OVERLAYS, "legacy overlay WEB-INF/overlays/" + f.getName()
          + " is deprecated; package it as an overlay JAR");
      try {
        report.legacy("Overlays: unpacking '"+f.getName()+"'");
        int count = o.unpack(contextPath);
        report.legacy("Overlays: '"+f.getName()+"' - "+count+" files unpacked");
        entry.verbose(StartupReport.plural(count, "file") + " unpacked");
      } catch (IOException ex) {
        report.legacy("(!) Unable to unpack overlay: "+SafeStrings.forDiagnostic(String.valueOf(ex.getMessage())));
        report.warn(Section.OVERLAYS, "cannot unpack the legacy overlay " + StartupReport.code(f.getName()), ex);
      }
    }
  }

  /**
   * Returns the name of an overlay for the console: the name and version of its JAR, such as
   * <code>berlioz-admin 0.6.2</code>, or else its folder on the classpath.
   *
   * @param source the service configuration of the overlay
   * @return its name for the console
   */
  static String overlayName(ServiceSource source) {
    URL url = source.url();
    String path = url.getPath();
    if ("jar".equals(url.getProtocol())) {
      int separator = path.indexOf("!/");
      String jar = separator >= 0 ? path.substring(0, separator) : path;
      String name = jar.substring(jar.lastIndexOf('/') + 1);
      if (name.endsWith(".jar")) name = name.substring(0, name.length() - ".jar".length());
      return splitVersion(name);
    }
    String resource = source.origin().resourcePath();
    return path.endsWith(resource) ? path.substring(0, path.length() - resource.length()) : path;
  }

  /**
   * Separates the name and the version of a JAR file name, such as <code>berlioz-admin-0.6.2</code>,
   * at the first hyphen followed by a digit.
   *
   * @param name the JAR file name, without extension
   * @return the name and version separated by a space, or the name unchanged if there is no version
   */
  private static String splitVersion(String name) {
    for (int i = 1; i < name.length() - 1; i++) {
      char next = name.charAt(i + 1);
      if (name.charAt(i) == '-' && next >= '0' && next <= '9') {
        return name.substring(0, i) + " " + name.substring(i + 1);
      }
    }
    return name;
  }

  // Services
  // ----------------------------------------------------------------------------------------------

  /**
   * Checking that service configuration is available, either as a filesystem
   * '[config]/services.xml' or as one or more overlays.
   *
   * <p>Overlays (ordinary JAR dependencies contributing a <code>META-INF/berlioz/services.xml</code>)
   * are discovered and reported regardless of whether a filesystem services.xml is also present,
   * so overlays packaged as JARs are not silently merged without any trace in the startup console.
   *
   * @param env    The Web application init environment
   * @param report Where to report what is done
   */
  static void checkServices(InitEnvironment env, StartupReport report) {
    String servicesFile = env.configFolder() + "/services.xml";
    String label = WEBINF_LABEL + servicesFile;
    Path services = env.webInf().toPath().resolve(servicesFile);
    boolean hasFilesystemServices = Files.exists(services);

    List<ServiceSource> overlays;
    try {
      overlays = ServiceLoader.getInstance().discoverSources().stream()
          .filter(source -> source.kind() == ServiceSourceKind.CLASSPATH)
          .collect(Collectors.toList());
    } catch (BerliozException ex) {
      report.legacy("(!) Service configuration discovery failed; see server logs");
      legacyException(report, ex);
      report.legacy("Services: FAIL ------------------------------------------------");
      report.fail(Section.SERVICES, "cannot discover the service configuration", ex);
      return;
    }

    if (!overlays.isEmpty()) {
      report.legacy("Overlays: found '" + overlays.size() + "' classpath overlay(s)");
      for (ServiceSource overlay : overlays) {
        report.legacy("Overlays: " + overlay);
      }
    }
    reportOverlays(overlays, report);

    String provided = StartupReport.plural(overlays.size(), "overlay");
    if (hasFilesystemServices) {
      report.legacy("Services: found " + servicesFile);
      report.legacy("Services: OK --------------------------------------------------");
      report.ok(Section.SERVICES, overlays.isEmpty() ? label : label + " and " + provided);
    } else if (!overlays.isEmpty()) {
      report.legacy("Services: no " + servicesFile + " - service configuration provided by classpath");
      report.legacy("Services: OK --------------------------------------------------");
      report.ok(Section.SERVICES, "provided by " + provided).verbose("no " + label);
    } else {
      report.legacy("(!) Could not find " + servicesFile);
      report.legacy("Services: FAIL ------------------------------------------------");
      report.fail(Section.SERVICES, "no service configuration: " + label + " not found and no overlay provides one");
    }
  }

  private static void reportOverlays(List<ServiceSource> overlays, StartupReport report) {
    if (overlays.isEmpty()) {
      report.ok(Section.OVERLAYS, "none");
      return;
    }
    List<String> names = new ArrayList<>(overlays.size());
    for (ServiceSource overlay : overlays) names.add(StartupReport.code(overlayName(overlay)));
    StartupReport.Entry entry = report.ok(Section.OVERLAYS, String.join(", ", names));
    for (ServiceSource overlay : overlays) entry.verbose(overlay.toString());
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
   * @param report     Where to report what is done
   */
  static void configureLogger(InitEnvironment env, ILoggerFactory factory, LoggingOption option,
      UnaryOperator<@Nullable String> properties, StartupReport report) {
    LoggingSetup.Recorder recorder = new LoggingSetup.Recorder(env, factory.getClass().getName());
    String nativeProperty = recorder.backend().nativeProperty();
    String nativeValue = nativeProperty != null ? properties.apply(nativeProperty) : null;
    if (nativeProperty != null && nativeValue != null) recorder.nativeSetting(nativeProperty, nativeValue);
    try {
      if (option == LoggingOption.NATIVE) {
        recorder.nativeConfiguration();
        report.legacy("Logging: berlioz.logging=native, logging is left to the native configuration of "
            + recorder.backend().label());
        report.legacy("Logging: DONE -------------------------------------------------");
        report.ok(Section.LOGGING, "native configuration of " + recorder.backend().label()
            + " (" + StartupReport.code("berlioz.logging=native") + ")");
        return;
      }
      configureFromFiles(env, factory, new LoggingContext(recorder, report, file -> toLabelledPath(file, env.appData(), env.webInf())),
          nativeValue != null ? nativeProperty : null);
    } finally {
      recorder.publish();
    }
  }

  /**
   * What the logging steps need to record and report a candidate file.
   */
  private static final class LoggingContext {

    private final LoggingSetup.Recorder recorder;
    private final StartupReport report;
    private final Function<File, String> label;
    private final List<String> lookedAt = new ArrayList<>();

    LoggingContext(LoggingSetup.Recorder recorder, StartupReport report, Function<File, String> label) {
      this.recorder = recorder;
      this.report = report;
      this.label = label;
    }

    /** Records a candidate file and its outcome, listed at verbose. */
    void candidate(String framework, File file, String outcome, List<String> problems, @Nullable String failure) {
      this.recorder.candidate(framework, file, outcome, problems, failure);
      this.lookedAt.add(this.label.apply(file) + " (" + outcome + ")");
    }

    /** Adds the files looked at to the entry, at verbose. */
    void lookedAt(StartupReport.Entry entry) {
      for (String file : this.lookedAt) entry.verbose("looked at " + file);
    }
  }

  /**
   * Configures logging from the first Berlioz file that loads.
   *
   * @param nativeProperty the native configuration location property, if it is set
   */
  private static void configureFromFiles(InitEnvironment env, ILoggerFactory factory, LoggingContext context,
      @Nullable String nativeProperty) {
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
    if (configureLogback(factory, logback, context, nativeProperty)) return;
    for (File file : log4j) {
      if (configureLog4j(file, context)) return;
    }
    // Unable to configure logging
    StartupReport report = context.report;
    report.legacy("Logging: no logging configured, looked for:");
    for (File file : logback) report.legacy("Logging:   " + context.label.apply(file));
    for (File file : log4j) report.legacy("Logging:   " + context.label.apply(file));
    report.legacy("Logging: DONE -------------------------------------------------");
    context.lookedAt(report.ok(Section.LOGGING, "no configuration file, " + context.recorder.backend().label()
        + " uses its own configuration"));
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
   * @param context    Records and reports what is done with each file.
   * @param nativeProperty The native configuration location property, if it is set
   * @return <code>true</code> if logback is configured;
   *         <code>false</code> if no file exists or logback is not used.
   */
  @SuppressWarnings("java:S1181") // LinkageError: an unsupported logback version must not prevent Berlioz from starting
  private static boolean configureLogback(ILoggerFactory factory, List<File> candidates, LoggingContext context,
      @Nullable String nativeProperty) {
    StartupReport report = context.report;
    // Compare names so that no logback class is loaded when logback is absent
    if (!LogbackSetup.LOGGER_CONTEXT_CLASS.equals(factory.getClass().getName())) {
      for (File file : candidates) {
        if (file.exists()) {
          String label = context.label.apply(file);
          report.legacy("(!) Logging: found "+label+" but SLF4J does not use logback ("+factory.getClass().getName()+"), file ignored");
          report.warn(Section.LOGGING, label + " ignored: SLF4J does not use logback (" + StartupReport.code(factory.getClass().getName()) + ")");
        }
      }
      recordIgnored(candidates, context);
      return false;
    }
    try {
      LogbackSetup.Result result = LogbackSetup.configure(factory, candidates, context.label, report::legacy);
      for (LogbackSetup.Attempt attempt : result.attempts()) {
        context.candidate(LOGBACK, attempt.file(), attempt.outcome().label(), attempt.problems(), attempt.failure());
      }
      reportLogback(result, context);
      File loaded = result.loaded();
      if (nativeProperty != null && result.isConfigured()) {
        String used = loaded != null ? context.label.apply(loaded) + " was used" : "Berlioz applied its console default";
        report.legacy("(!) Logging: '" + nativeProperty + "' is set, but " + used
            + "; set berlioz.logging=native to leave configuration to the backend");
        report.warn(Section.LOGGING, StartupReport.code(nativeProperty) + " is set, but " + used
            + "; set " + StartupReport.code("berlioz.logging=native") + " to leave configuration to the backend");
      }
      return result.isConfigured();
    } catch (LinkageError error) {
      report.legacy("(!) Logging: unsupported logback version, logging configuration files ignored");
      report.legacy(SafeStrings.forDiagnostic(error.toString()));
      report.warn(Section.LOGGING, "unsupported logback version; logging configuration files ignored", error);
      recordIgnored(candidates, context);
      return false;
    }
  }

  /**
   * Reports the outcome of the logback configuration and records it.
   */
  private static void reportLogback(LogbackSetup.Result result, LoggingContext context) {
    StartupReport report = context.report;
    StartupReport.Entry status = null;
    for (LogbackSetup.Attempt attempt : result.attempts()) {
      StartupReport.Entry entry = reportAttempt(attempt, context.label.apply(attempt.file()), report);
      if (entry != null && (status == null || entry.kind() != StartupReport.Kind.FAIL)) status = entry;
      if (entry != null) attempt.problems().forEach(entry::detail);
    }
    File loaded = result.loaded();
    if (result.consoleDefault()) {
      context.recorder.consoleDefault();
      report.detail(Section.LOGGING, "no logback file loaded; using console logging at INFO level");
    } else if (loaded != null) {
      context.recorder.configured(LOGBACK, loaded);
    }
    if (status != null) context.lookedAt(status);
  }

  @SuppressWarnings("java:S1192") // "cannot load " starts different report messages
  private static StartupReport.@Nullable Entry reportAttempt(LogbackSetup.Attempt attempt, String label, StartupReport report) {
    switch (attempt.outcome()) {
      case FAILED:
        return report.fail(Section.LOGGING, "cannot load " + label + ": " + attempt.failure());
      case LOADED_WITH_ERRORS:
        return report.warn(Section.LOGGING, label + " loaded with errors; the logging configuration may be incomplete or not applied");
      case LOADED:
        return report.ok(Section.LOGGING, label);
      default:
        return null;
    }
  }

  private static void recordIgnored(List<File> candidates, LoggingContext context) {
    for (File file : candidates) {
      context.candidate(LOGBACK, file, file.exists() ? "ignored" : "absent", List.of(), null);
    }
  }

  /**
   * Attempts to configure the logger through reflection.
   *
   * <p>Log4j 1 configuration files are deprecated and will no longer be loaded in Berlioz 1.0.
   *
   * @param configuration The log4j configuration file.
   * @param context       Records and reports what is done with the file.
   * @return <code>true</code> if configuration was successful;
   *         <code>false</code> in case of any error.
   */
  private static boolean configureLog4j(File configuration, LoggingContext context) {
    if (!configuration.exists()) {
      context.candidate(LOG4J, configuration, "absent", List.of(), null);
      return false;
    }
    StartupReport report = context.report;
    String name = context.label.apply(configuration);
    report.legacy("Logging: found "+name+" [log4j config file]");
    try {
      Class<?> configurator = Class.forName("org.apache.log4j.PropertyConfigurator");
      Method m = configurator.getDeclaredMethod("configure", String.class);
      m.invoke(null, configuration.getAbsolutePath());
      report.legacy("Logging: log4j config file OK");
      context.candidate(LOG4J, configuration, "loaded", List.of(), null);
      context.lookedAt(report.ok(Section.LOGGING, name + " (Log4j 1)"));
      reportLegacyLog4j(context.recorder.backend(), report);
      report.legacy("Logging: OK ---------------------------------------------------");
      context.recorder.configured(LOG4J, configuration);
      return true;
    } catch (ClassNotFoundException ex) {
      report.legacy("(!) Logging: attempt to load Log4j configuration failed!");
      report.legacy("(!) Logging: Log4j could not be found on classpath!");
      context.candidate(LOG4J, configuration, "failed", List.of(), "Log4j could not be found on the classpath");
      report.fail(Section.LOGGING, "cannot load " + name + ": Log4j is not on the classpath");
    } catch (Exception ex) {
      report.legacy("(!) Logging: attempt to load Log4j configuration failed!");
      legacyException(report, ex);
      Throwable cause = ex instanceof InvocationTargetException && ex.getCause() != null ? ex.getCause() : ex;
      context.candidate(LOG4J, configuration, "failed", List.of(), cause.toString());
      report.fail(Section.LOGGING, "cannot load " + name, cause);
    }
    return false;
  }

  /**
   * Reports that Log4j 1 configuration files are deprecated, and that SLF4J may not use Log4j 1.
   *
   * @param backend The logging backend that SLF4J uses.
   */
  private static void reportLegacyLog4j(LoggingBackend backend, StartupReport report) {
    report.legacy("(!) Logging: Log4j 1 configuration files are deprecated and will not be loaded in Berlioz 1.0");
    report.warn(Section.LOGGING, "Log4j 1 configuration files are deprecated and will not be loaded in Berlioz 1.0");
    if (backend != LoggingBackend.UNKNOWN) {
      report.legacy("(!) Logging: SLF4J uses " + backend.label() + "; this legacy configuration may not configure Berlioz logs");
      report.warn(Section.LOGGING, "SLF4J uses " + backend.label() + "; this Log4j 1 configuration may not configure Berlioz logs");
    }
  }

  // Global settings
  // ----------------------------------------------------------------------------------------------

  /**
   * Checking that the global setting is loaded properly.
   */
  @SuppressWarnings("removal") // XML_HEADER_VERSION removed in 1.0; logged during init until then
  private static void loadSettings(StartupReport report) {
    File modeConfigFile = GlobalSettings.getModeConfigFile();
    File defaultConfigFile = GlobalSettings.getDefaultConfigFile();
    String mode = GlobalSettings.getMode();
    if (modeConfigFile == null && defaultConfigFile == null) {
      String modeXml = MODE_CONFIG_PREFIX + mode + ".xml";
      String modeProperties = MODE_CONFIG_PREFIX + mode + ".properties";
      report.legacy("(!) Could not find config.xml, config.properties, " + modeXml + " or " + modeProperties);
      report.legacy("Config: FAIL --------------------------------------------------");
      report.warn(Section.CONFIG, "no " + StartupReport.code("config.xml") + ", " + StartupReport.code("config.properties")
          + ", " + StartupReport.code(modeXml) + " or " + StartupReport.code(modeProperties) + "; using the defaults");
      ConfigOptions.reportInline(report, name -> null);
      return;
    }
    File appData = GlobalSettings.getAppData();
    File webInf = GlobalSettings.getWebInf();
    List<String> files = new ArrayList<>(2);
    if (modeConfigFile != null) {
      files.add(toLabelledPath(modeConfigFile, appData, webInf));
      report.legacy("Config: found "+files.get(files.size() - 1));
    }
    if (defaultConfigFile != null) {
      files.add(toLabelledPath(defaultConfigFile, appData, webInf));
      report.legacy("Config: found "+files.get(files.size() - 1));
    }
    boolean loaded = GlobalSettings.load();
    if (loaded) {
      int count = GlobalSettings.countProperties();
      report.legacy("Config: loaded OK ("+count+" properties found)");
      report.legacy("Config: HTTP Compression = "+GlobalSettings.get(BerliozOption.HTTP_COMPRESSION));
      report.legacy("Config: XSLT Caching = "+GlobalSettings.get(BerliozOption.XSLT_CACHE));
      report.legacy("Config: XSLT Sensitivity = "+GlobalSettings.get(BerliozOption.XSLT_SENSITIVITY));
      report.legacy("Config: XML Strict Parse = "+GlobalSettings.get(BerliozOption.XML_PARSE_STRICT));
      report.legacy("Config: XML Header Version = "+GlobalSettings.get(BerliozOption.XML_HEADER_VERSION));
      report.legacy("Config: OK ----------------------------------------------------");
      report.ok(Section.CONFIG, String.join(", ", files) + " (" + count + (count == 1 ? " property)" : " properties)"));
      ConfigOptions.report(report);
    } else {
      report.legacy("(!) Unable to load global settings ");
      report.legacy("Config: FAIL --------------------------------------------------");
      report.fail(Section.CONFIG, "cannot load " + String.join(", ", files));
    }
  }

  // Lifecycle listeners
  // ----------------------------------------------------------------------------------------------

  /**
   * Instantiates a lifecycle listener and adds it to the listeners to start.
   *
   * @param listenerClass The lifecycle listener class.
   */
  protected void registerListener(String listenerClass) {
    LifecycleListener listener = null;
    String problem = null;
    // Instantiate
    try {
      Class<? extends LifecycleListener> c = Class.forName(listenerClass).asSubclass(LifecycleListener.class);
      listener = c.getDeclaredConstructor().newInstance();
    } catch (ClassNotFoundException ex) {
      this.report.legacy("Lifecycle: (!) Unable to find class for listener:");
      this.report.legacy("  "+listenerClass);
      problem = "class not found";
    } catch (ClassCastException ex) {
      this.report.legacy("Lifecycle: (!) Class does not implement LifecycleListener:");
      this.report.legacy("  "+listenerClass);
      problem = "class does not implement LifecycleListener";
    } catch (IllegalAccessException ex) {
      this.report.legacy("Lifecycle: (!) Unable to access lifecycle listener:");
      this.report.legacy("  "+SafeStrings.forDiagnostic(String.valueOf(ex.getMessage())));
      problem = "constructor not accessible";
    } catch (InstantiationException ex) {
      this.report.legacy("Lifecycle: (!) Unable to instantiate lifecycle listener:");
      this.report.legacy("  "+SafeStrings.forDiagnostic(String.valueOf(ex.getMessage())));
      problem = "class cannot be instantiated";
    } catch (NoSuchMethodException ex) {
      this.report.legacy("Lifecycle: (!) Unable to find no-arg constructor for lifecycle listener:");
      this.report.legacy("  "+SafeStrings.forDiagnostic(String.valueOf(ex.getMessage())));
      problem = "no constructor without arguments";
    } catch (InvocationTargetException ex) {
      this.report.legacy("Lifecycle: (!) Unable to instantiate lifecycle listener:");
      Throwable cause = ex.getCause();
      this.report.legacy("  "+SafeStrings.forDiagnostic(String.valueOf(cause != null ? cause.getMessage() : ex.getMessage())));
      this.report.fail(Section.LIFECYCLE, "cannot create listener " + StartupReport.code(listenerClass), cause != null ? cause : ex);
    }
    if (problem != null) {
      this.report.fail(Section.LIFECYCLE, "cannot create listener " + StartupReport.code(listenerClass) + ": " + problem);
    }
    // Start
    if (listener != null) {
      this.listeners.add(listener);
    }
  }

  /**
   * Calls a method of a lifecycle listener, so that the messages it sends to
   * {@link ListenerOutput} are added to the <i>Lifecycle</i> section.
   *
   * @param name   The simple name of the listener class
   * @param method The method to call
   * @return the value returned by the method
   */
  private boolean callListener(String name, BooleanSupplier method) {
    return ListenerOutput.call(new ListenerMessages(this.report, name), method);
  }

  /**
   * Adds the messages of a lifecycle listener to the <i>Lifecycle</i> section, or prints them
   * with the prefix of the phase with <code>berlioz.console=legacy</code>.
   */
  private static final class ListenerMessages implements ListenerOutput.Receiver {

    private final StartupReport report;
    private final String listener;

    ListenerMessages(StartupReport report, String listener) {
      this.report = report;
      this.listener = listener;
    }

    @Override
    public void info(String message) {
      if (this.report.level() == ConsoleLevel.LEGACY) this.report.legacy(message);
      else this.report.detail(Section.LIFECYCLE, message);
    }

    @Override
    public void warn(String message) {
      if (this.report.level() == ConsoleLevel.LEGACY) this.report.legacy("(!) " + message);
      else this.report.warn(Section.LIFECYCLE, StartupReport.code(this.listener) + ": " + message);
    }
  }

  /**
   * Starts every lifecycle listener in order, even when one fails.
   */
  private void startListeners() {
    if (this.listeners.isEmpty()) {
      this.report.legacy("Lifecycle: OK (No listeners)");
      this.report.ok(Section.LIFECYCLE, "no listeners");
      this.report.flush(Section.LIFECYCLE);
      return;
    }
    boolean ok = true;
    int started = 0;
    // Every listener is started: a failure is reported, but does not prevent the others from starting
    for (LifecycleListener listener : this.listeners) {
      String name = listener.getClass().getSimpleName();
      try {
        boolean success = callListener(name, listener::start);
        this.report.legacy("Lifecycle: started "+name);
        if (success) {
          started++;
          this.report.verbose(Section.LIFECYCLE, "started " + StartupReport.code(name));
        } else {
          ok = false;
          this.report.fail(Section.LIFECYCLE, StartupReport.code(name) + " failed to start");
        }
      } catch (Exception ex) {
        ok = false;
        legacyException(this.report, ex);
        this.report.fail(Section.LIFECYCLE, StartupReport.code(name) + " failed to start", ex);
      }
    }
    if (ok) {
      this.report.legacy("Lifecycle: OK -------------------------------------------------");
    } else {
      this.report.legacy("(!) Unable to start Lifecycle listener");
      this.report.legacy("Lifecycle: FAIL -----------------------------------------------");
    }
    if (started > 0) {
      this.report.ok(Section.LIFECYCLE, StartupReport.plural(started, "listener") + " started");
    }
    this.report.flush(Section.LIFECYCLE);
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
   * @return the labelled relative path if the file is in one of the folders; the full path otherwise,
   *         or if the file system does not allow the path.
   */
  static String toLabelledPath(File file, @Nullable File appData, @Nullable File webInf) {
    Path path;
    try {
      path = file.toPath().toAbsolutePath().normalize();
    } catch (InvalidPathException ex) {
      // Reporting a path must not fail, nor hide the problem being reported
      return file.getPath();
    }
    Path app = appData != null ? appData.toPath().toAbsolutePath().normalize() : null;
    Path web = webInf != null ? webInf.toPath().toAbsolutePath().normalize() : null;
    boolean appDataFirst = app != null && (web == null || (!app.equals(web) && app.startsWith(web)));
    if (appDataFirst && path.startsWith(app)) return APPDATA_LABEL + toSlashPath(app.relativize(path));
    if (web != null && path.startsWith(web)) return WEBINF_LABEL + toSlashPath(web.relativize(path));
    if (app != null && path.startsWith(app)) return APPDATA_LABEL + toSlashPath(app.relativize(path));
    return file.getPath();
  }

  private static String toSlashPath(Path relative) {
    return relative.toString().replace('\\', '/');
  }

  /**
   * @return the report of the current phase
   */
  StartupReport report() {
    return this.report;
  }

  /**
   * Returns the message of an exception as the reason of a report line: safe to print, without a
   * final period and starting in lowercase.
   */
  private static String reason(Exception ex) {
    String message = SafeStrings.forDiagnostic(String.valueOf(ex.getMessage()));
    String text = message.endsWith(".") ? message.substring(0, message.length() - 1) : message;
    return text.isEmpty() ? text : Character.toLowerCase(text.charAt(0)) + text.substring(1);
  }

  @SuppressWarnings("java:S106") // Writing to System.out is intentional here; logging isn't configured yet!
  private static void println(String line) {
    System.out.println(line);
  }

  private static void legacyException(StartupReport report, Exception ex) {
    report.legacy(SafeStrings.forDiagnostic(ex.toString()));
    for (StackTraceElement el : ex.getStackTrace()) {
      report.legacy("    at " + el);
    }
    Throwable cause = ex.getCause();
    if (cause != null) {
      report.legacy("Caused by: " + SafeStrings.forDiagnostic(cause.toString()));
    }
  }

}
