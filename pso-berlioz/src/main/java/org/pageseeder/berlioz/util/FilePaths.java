package org.pageseeder.berlioz.util;

import java.io.File;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.GlobalSettings;

/**
 * Writes the paths of files to the log relative to the folders of the application, as the startup
 * report does: {@code [webinf]} for the {@code WEB-INF} folder, {@code [appdata]} for the
 * application data folder, and {@code [webroot]} for the files elsewhere in the web application.
 *
 * <p>The path of a file outside these folders is written in full, as is every path before
 * {@link GlobalSettings} is set up. Paths are compared as they are written, without accessing the
 * file system, so a file reached through a symbolic link may also be written in full.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.9
 * @since 0.14.9
 */
public final class FilePaths {

  private static final String WEBINF_NAME = "WEB-INF";

  private FilePaths() {}

  /**
   * Returns the path of the file to write to the log.
   *
   * @param file the file
   * @return the path relative to the folder of the application that contains it, such as
   *         {@code [webinf]/config/services.xml}, or its absolute path; control characters are escaped.
   *         A path that the file system does not allow is returned as it was given, but escaped
   */
  public static String forLog(File file) {
    Path path;
    try {
      path = file.toPath();
    } catch (InvalidPathException ex) {
      // Logging must not fail, nor hide the problem being reported
      return escape(file.getPath());
    }
    return forLog(path);
  }

  /**
   * Returns the path of the file to write to the log, as {@link #forLog(File)}.
   *
   * @param file the file
   * @return the path to write to the log
   */
  public static String forLog(Path file) {
    Path path = file.toAbsolutePath().normalize();
    String labelled = toLabelledPath(path);
    return escape(labelled != null ? labelled : path.toString());
  }

  /** @return the path relative to a folder of the application, or {@code null} if it is in none */
  private static @Nullable String toLabelledPath(Path path) {
    File webInfFolder = GlobalSettings.getWebInf();
    File appDataFolder = GlobalSettings.getAppData();
    if (webInfFolder == null || appDataFolder == null) return null;
    Path webInf = webInfFolder.toPath().toAbsolutePath().normalize();
    Path appData = appDataFolder.toPath().toAbsolutePath().normalize();
    // Either folder may be inside the other
    boolean inAppData = isInside(path, appData);
    if (inAppData && appData.getNameCount() > webInf.getNameCount()) return label("[appdata]", appData, path);
    if (isInside(path, webInf)) return label("[webinf]", webInf, path);
    if (inAppData) return label("[appdata]", appData, path);
    Path root = webInf.getParent();
    if (root != null && webInf.endsWith(WEBINF_NAME) && isInside(path, root)) return label("[webroot]", root, path);
    return null;
  }

  private static boolean isInside(Path path, Path folder) {
    // The root of the file system contains every file
    return folder.getNameCount() > 0 && path.startsWith(folder);
  }

  private static String label(String label, Path folder, Path path) {
    if (path.equals(folder)) return label;
    return label + '/' + folder.relativize(path).toString().replace(File.separatorChar, '/');
  }

  private static String escape(String path) {
    return SafeStrings.forLog(path, path.length());
  }

}
