package org.pageseeder.berlioz.util;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.pageseeder.berlioz.GlobalSettings;
import org.pageseeder.berlioz.InitEnvironment;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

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
  void forLog_appDataSameAsWebInf() {
    GlobalSettings.setup(this.webInf.toFile());
    assertEquals("[webinf]/a.xml", FilePaths.forLog(this.webInf.resolve("a.xml")));
  }

  @Test
  void forLog_canonicalPath() throws IOException {
    assertEquals("[webinf]/a.xml", FilePaths.forLog(this.webInf.toRealPath().resolve("a.xml")));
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
  void inMessage_replacesPathsAndUrls() {
    Path file = this.webInf.resolve("a.xsl");
    assertEquals("Cannot read [webinf]/a.xsl (No such file)",
        FilePaths.inMessage("Cannot read " + file + " (No such file)"));
    assertEquals("Error; SystemID: [webinf]/a.xsl; Line#: 3",
        FilePaths.inMessage("Error; SystemID: " + file.toUri() + "; Line#: 3"));
    assertEquals("jar:[webinf]/lib/a.jar!/b.xsl",
        FilePaths.inMessage("jar:" + this.webInf.resolve("lib/a.jar").toFile().toURI() + "!/b.xsl"));
    assertEquals("In [webroot].", FilePaths.inMessage("In " + this.root + "."));
  }

  @Test
  void inMessage_keepsOtherFolders() {
    String sibling = "Cannot read " + this.appData + "2/a.xml";
    assertEquals(sibling, FilePaths.inMessage(sibling));
    String nested = "Cannot read /other" + this.appData + "/a.xml";
    assertEquals(nested, FilePaths.inMessage(nested));
    assertEquals("", FilePaths.inMessage(null));
  }

}
