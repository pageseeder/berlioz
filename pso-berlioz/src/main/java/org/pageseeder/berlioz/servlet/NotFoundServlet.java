/*
 * Copyright 2026 Allette Systems (Australia)
 * http://www.allette.com.au
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *    http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.pageseeder.berlioz.servlet;

import java.io.IOException;

import javax.servlet.http.HttpServlet;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

/**
 * Answers every request with {@code 404 Not Found}, whatever its method.
 *
 * <p>Map it to the extensions that the container would otherwise handle in a way that does not suit
 * a Berlioz application. The kickstart web fragment maps it to the JSP extensions ({@code *.jsp},
 * {@code *.jspf}, {@code *.jspx}, {@code *.xsp} and their upper case), which Jetty's default
 * descriptor sends to its JSP servlet: without JSP support, it answers {@code 500}. Mapping them to
 * the container's default servlet instead would serve the source of such a file.
 *
 * <p>The error is sent with {@link HttpServletResponse#sendError(int)}, so the application's error
 * pages apply.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.8
 * @since 0.14.8
 */
public final class NotFoundServlet extends HttpServlet {

  private static final long serialVersionUID = 1L;

  @Override
  protected void service(HttpServletRequest req, HttpServletResponse res) throws IOException {
    res.sendError(HttpServletResponse.SC_NOT_FOUND);
  }

}
