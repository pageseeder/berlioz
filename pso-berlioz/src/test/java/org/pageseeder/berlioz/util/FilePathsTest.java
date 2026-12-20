package org.pageseeder.berlioz.util;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pageseeder.berlioz.GlobalSettings;
import org.pageseeder.berlioz.InitEnvironment;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class FilePathsTest {

  @TempDir
  Path temporary;

  private Path root;
  private Path webInf;
  private Path appData;
  private File previousWebInf;

  @BeforeEach
  void setup() throws IOException {
    this.previousWebInf = GlobalSettings.getWebInf();
    this.root = this.temporary.resolve("my app");
    this.webInf = Files.createDirectories(this.root.resolve("WEB-INF"));
    this.appData = Files.createDirectories(this.temporary.resolve("data"));
    GlobalSettings.setup(InitEnvironment.create(this.webInf.toFile()).appData(this.appData.toFile()));
  }

  @AfterEach
  void restore() {
    if (this.previousWebInf != null) GlobalSettings.setup(this.previousWebInf);
  }

  @Test
  void forLog_labelsDeepestFolder() {
    assertEquals("[webinf]/config/services.xml", FilePaths.forLog(this.webInf.resolve("config/services.xml")));
    assertEquals("[webinf]", FilePaths.forLog(this.webInf.toFile()));
    assertEquals("[appdata]/a.xml", FilePaths.forLog(this.appData.resolve("a.xml")));
    assertEquals("[webroot]/style/a.css", FilePaths.forLog(this.root.resolve("style/a.css")));
    assertEquals("[webroot]/a.css", FilePaths.forLog(this.webInf.resolve("../a.css")));
  }

  @Test
  void forLog_appDataInsideWebInf() throws IOException {
    Path inside = Files.createDirectories(this.webInf.resolve("data"));
    GlobalSettings.setup(InitEnvironment.create(this.webInf.toFile()).appData(inside.toFile()));
    assertEquals("[appdata]/a.xml", FilePaths.forLog(inside.resolve("a.xml")));
    assertEquals("[webinf]/a.xml", FilePaths.forLog(this.webInf.resolve("a.xml")));
  }

  @Test
  void forLog_webInfInsideAppData() {
    GlobalSettings.setup(InitEnvironment.create(this.webInf.toFile()).appData(this.temporary.toFile()));
    assertEquals("[webinf]/a.xml", FilePaths.forLog(this.webInf.resolve("a.xml")));
    assertEquals("[appdata]/a.xml", FilePaths.forLog(this.temporary.resolve("a.xml")));
  }

  @Test
  void forLog_appDataSameAsWebInf() {
    GlobalSettings.setup(this.webInf.toFile());
    assertEquals("[webinf]/a.xml", FilePaths.forLog(this.webInf.resolve("a.xml")));
  }

  @Test
  void forLog_symbolicLinkKeepsFullPath() throws IOException {
    Path link = Files.createSymbolicLink(this.temporary.resolve("link").toAbsolutePath(), this.webInf);
    assertEquals(link.resolve("a.xml").toString(), FilePaths.forLog(link.resolve("a.xml")));
  }

  @Test
  void forLog_outsideKeepsFullPath() {
    Path sibling = this.temporary.resolve("data2/a.xml").toAbsolutePath();
    assertEquals(sibling.toString(), FilePaths.forLog(sibling));
  }

  @Test
  void forLog_webRootOnlyForWebInfFolder() {
    GlobalSettings.setup(this.appData.toFile());
    Path outside = this.temporary.resolve("a.css").toAbsolutePath();
    assertEquals(outside.toString(), FilePaths.forLog(outside));
  }

  @Test
  void forLog_escapesControlCharacters() {
    assertEquals("[webinf]/a\\u000ab.xml", FilePaths.forLog(this.webInf.resolve("a\nb.xml")));
  }

  @Test
  void forLog_invalidPathIsEscaped() {
    File invalid = new File(this.webInf.toFile(), "a\0b.xml");
    assertEquals(this.webInf + File.separator + "a\\u0000b.xml", FilePaths.forLog(invalid));
  }

  @Test
  void forLog_otherFileSystem() throws IOException {
    URI jar = URI.create("jar:" + this.temporary.resolve("a.jar").toUri());
    try (FileSystem files = FileSystems.newFileSystem(jar, Map.of("create", "true"))) {
      assertEquals("/a.xml", FilePaths.forLog(files.getPath("/a.xml")));
    }
  }

  @Test
  void forLog_followsGlobalSettings() throws IOException {
    Path file = this.appData.resolve("a.xml");
    assertEquals("[appdata]/a.xml", FilePaths.forLog(file));

    // Only the application data folder changes
    Path other = Files.createDirectories(this.temporary.resolve("other"));
    GlobalSettings.setup(InitEnvironment.create(this.webInf.toFile()).appData(other.toFile()));
    assertEquals("[appdata]/a.xml", FilePaths.forLog(other.resolve("a.xml")));
    assertEquals(file.toAbsolutePath().toString(), FilePaths.forLog(file));

    // Only the WEB-INF folder changes
    Path webInf2 = Files.createDirectories(this.temporary.resolve("app2/WEB-INF"));
    GlobalSettings.setup(InitEnvironment.create(webInf2.toFile()).appData(other.toFile()));
    assertEquals("[webinf]/a.xml", FilePaths.forLog(webInf2.resolve("a.xml")));
    assertEquals("[webroot]/a.css", FilePaths.forLog(webInf2.resolveSibling("a.css")));
  }

}
