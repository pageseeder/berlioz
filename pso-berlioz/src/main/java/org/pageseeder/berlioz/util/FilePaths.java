package org.pageseeder.berlioz.util;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.GlobalSettings;

/**
 * Writes the paths of files to the log relative to the folders of the application, as the startup
 * report does: {@code [webinf]} for the {@code WEB-INF} folder, {@code [appdata]} for the
 * application data folder, and {@code [webroot]} for the files elsewhere in the web application.
 *
 * <p>The path of a file outside these folders is written in full, as is every path before
 * {@link GlobalSettings} is set up.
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
   * @return the path relative to the deepest folder of the application that contains it, such as
   *         {@code [webinf]/config/services.xml}, or its absolute path; control characters are escaped
   */
  public static String forLog(File file) {
    return forLog(file.toPath());
  }

  /**
   * Returns the path of the file to write to the log, as {@link #forLog(File)}.
   *
   * @param file the file
   * @return the path to write to the log
   */
  public static String forLog(Path file) {
    Path path = file.toAbsolutePath().normalize();
    String labelled = path.toString();
    for (Folder folder : folders()) {
      if (path.startsWith(folder.path)) {
        String relative = folder.path.relativize(path).toString().replace('\\', '/');
        labelled = relative.isEmpty() ? folder.label : folder.label + '/' + relative;
        break;
      }
    }
    return SafeStrings.forLog(labelled, labelled.length());
  }

  /**
   * Returns the message to write to the log, where the folders of the application are replaced by
   * their label, whether they are written as a path or as a {@code file:} URL.
   *
   * @param message the message, such as that of an exception
   * @return the message, or an empty string if it is {@code null}
   */
  public static String inMessage(@Nullable String message) {
    if (message == null) return "";
    String result = message;
    for (Folder folder : folders()) {
      result = folder.pattern().matcher(result).replaceAll(Matcher.quoteReplacement(folder.label));
    }
    return result;
  }

  /** @return the folders of the application, the deepest first as one may be inside another */
  private static List<Folder> folders() {
    File webInf = GlobalSettings.getWebInf();
    if (webInf == null) return List.of();
    List<Folder> folders = new ArrayList<>();
    addFolder(folders, webInf, "[webinf]");
    File appData = GlobalSettings.getAppData();
    if (appData != null) addFolder(folders, appData, "[appdata]");
    File root = webInf.getAbsoluteFile().getParentFile();
    if (root != null && WEBINF_NAME.equals(webInf.getName())) addFolder(folders, root, "[webroot]");
    // The sort is stable: WEB-INF comes first when it is also the application data folder
    folders.sort(Comparator.comparingInt((Folder folder) -> folder.path.getNameCount()).reversed());
    return folders;
  }

  /** Adds the folder, and its canonical path if it is different, such as through a symbolic link. */
  private static void addFolder(List<Folder> folders, File file, String label) {
    Path absolute = file.toPath().toAbsolutePath().normalize();
    // The root of the filesystem contains every file
    if (absolute.getNameCount() == 0) return;
    folders.add(new Folder(absolute, label));
    try {
      Path canonical = file.getCanonicalFile().toPath();
      if (!canonical.equals(absolute) && canonical.getNameCount() > 0) folders.add(new Folder(canonical, label));
    } catch (IOException ex) {
      // The absolute path is used
    }
  }

  /** A folder of the application and the label that replaces it. */
  private static final class Folder {

    private final Path path;
    private final String label;

    private Folder(Path path, String label) {
      this.path = path;
      this.label = label;
    }

    /** Matches the whole folder only: not within a longer path, nor a sibling sharing its prefix. */
    private Pattern pattern() {
      String uriPath = this.path.toUri().getRawPath();
      if (uriPath.endsWith("/")) uriPath = uriPath.substring(0, uriPath.length() - 1);
      return Pattern.compile("(?:file:(?://)?" + Pattern.quote(uriPath)
          + "|(?<![\\w.~/\\\\-])" + Pattern.quote(this.path.toString()) + ")(?![\\w~-]|\\.\\w)");
    }
  }

}
