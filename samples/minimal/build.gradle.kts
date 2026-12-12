plugins {
  // Applies the war plugin and adds appRun, appRunDebug and appRunWar (embedded Jetty 12, EE8)
  alias(libs.plugins.berlioz.dev)
}

description = "Minimal Berlioz sample application"

repositories {
  mavenCentral()
}

java {
  // Jetty 12 requires Java 17 to run; the sample code itself still compiles for Java 11
  toolchain {
    languageVersion.set(JavaLanguageVersion.of(17))
  }
}

tasks.withType<JavaCompile>().configureEach {
  options.release.set(11)
}

dependencies {
  implementation(project(":pso-berlioz-kickstart"))
  runtimeOnly(libs.jackson.core)
  runtimeOnly(libs.saxon.he)
  runtimeOnly(libs.slf4j.simple)
}

// Local development server. @APP_VERSION@ and @APP_DATE@ in WEB-INF/config/config.xml
// are replaced by the plugin, both in the WAR and locally.
berliozDev {
  httpPort = 8998
  httpsPort = 8445
  mode = "local"
  appdata = layout.projectDirectory.dir("local/appdata")
  jvmArgs.add("-Dberlioz.color=always")
}
