package org.pageseeder.berlioz.servlet.fixtures;

import org.pageseeder.berlioz.content.JsonGenerator;
import org.pageseeder.berlioz.content.Request;
import org.pageseeder.berlioz.content.Response;
import org.pageseeder.berlioz.error.HttpException;
import org.pageseeder.berlioz.json.JsonWriter;

/** Always signals 404, for tests of how a client error thrown by a generator is logged. */
public final class NotFoundJsonGenerator implements JsonGenerator {

  @Override
  public Response generate(Request req, JsonWriter json) {
    throw new HttpException("No such item", 404) {};
  }
}
