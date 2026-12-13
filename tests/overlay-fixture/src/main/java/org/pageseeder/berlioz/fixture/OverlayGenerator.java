package org.pageseeder.berlioz.fixture;

import org.pageseeder.berlioz.content.Generator;
import org.pageseeder.berlioz.content.Request;
import org.pageseeder.berlioz.content.Response;
import org.pageseeder.berlioz.output.OutputWriter;

/**
 * A generator packaged in the overlay JAR, proving that overlay services are loaded.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.3
 * @since 0.14.3
 */
public final class OverlayGenerator implements Generator {
  @Override public Response generate(Request request, OutputWriter out) {
    out.startObject("overlay");
    out.field("message", "overlay-from-jar");
    out.field("packaged", getClass().getProtectionDomain().getCodeSource().getLocation().getPath().endsWith(".jar"));
    out.endObject();
    return Response.ok();
  }
}
