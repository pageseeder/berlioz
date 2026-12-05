package org.pageseeder.berlioz.servlet.fixtures;

import org.pageseeder.berlioz.content.JsonGenerator;
import org.pageseeder.berlioz.content.Request;
import org.pageseeder.berlioz.content.Response;
import org.pageseeder.berlioz.error.HttpException;
import org.pageseeder.berlioz.json.JsonWriter;

/** Always signals 501, for tests that a 501 of the application is not taken for a rejected method. */
public final class NotImplementedJsonGenerator implements JsonGenerator {

  @Override
  public Response generate(Request req, JsonWriter json) {
    throw new HttpException("Feature not available", 501) {};
  }
}
