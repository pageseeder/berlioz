package org.pageseeder.berlioz.fixture;

import java.io.IOException;

import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/** Refuses every request with the status in its path, such as {@code /refuse/404}, without reading its body. */
public final class RefusingServlet extends HttpServlet {

  private static final long serialVersionUID = 1L;

  @Override
  protected void service(HttpServletRequest req, HttpServletResponse res) throws IOException {
    res.sendError(Integer.parseInt(req.getPathInfo().substring(1)));
  }

}
