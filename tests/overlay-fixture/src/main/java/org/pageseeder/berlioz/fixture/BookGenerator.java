package org.pageseeder.berlioz.fixture;

import org.pageseeder.berlioz.content.Generator;
import org.pageseeder.berlioz.content.Request;
import org.pageseeder.berlioz.content.Response;
import org.pageseeder.berlioz.output.OutputWriter;

/** Reports the path and effective book parameters seen by a packaged generator. */
public final class BookGenerator implements Generator {
  @Override public Response generate(Request request, OutputWriter out) {
    out.startObject("book");
    out.field("path", request.getBerliozPath());
    out.field("id", request.getParameter("id", ""));
    out.field("label", request.getParameter("label", ""));
    out.field("title", request.getParameter("title", ""));
    out.field("tags", String.join(",", request.parameterValues("tag")));
    out.endObject();
    return Response.ok();
  }
}
