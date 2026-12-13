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
package org.pageseeder.berlioz.kickstart;

import java.util.List;

import javax.servlet.ServletContext;
import javax.servlet.ServletContextEvent;
import javax.servlet.ServletContextListener;
import javax.servlet.ServletRegistration;

/**
 * Maps the JSP extensions to the {@code NotFound} servlet of the kickstart web fragment, so that
 * they get a {@code 404}.
 *
 * <p>Jetty's default descriptor maps these extensions to its JSP servlet, which answers {@code 500}
 * without JSP support. Mapping them to the container's default servlet instead would serve the
 * source of such a file.
 *
 * <p>Each extension is mapped on its own, and only if the application has not mapped it already:
 * an application can map some of them to its own servlet in its {@code web.xml} without a
 * conflicting mapping, and the others still get a {@code 404}. To declare no mapping at all, set
 * the context parameter {@value #DISABLE_PARAMETER} to {@code false}.
 *
 * <p>This listener must be declared in a deployment descriptor (here, the kickstart web fragment):
 * the Servlet specification does not let a listener added programmatically add servlet mappings.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.8
 * @since 0.14.8
 */
public final class JspNotFoundListener implements ServletContextListener {

  /**
   * The context parameter that turns the JSP mappings off when set to {@code false}.
   */
  public static final String DISABLE_PARAMETER = "org.pageseeder.berlioz.kickstart.jsp-not-found";

  /**
   * The name of the servlet that answers 404, declared by the kickstart web fragment.
   */
  static final String SERVLET_NAME = "NotFound";

  /**
   * The extensions that Jetty's default descriptor ({@code webdefault-ee8.xml}) maps to its JSP servlet.
   */
  static final List<String> PATTERNS = List.of(
      "*.jsp", "*.jspf", "*.jspx", "*.xsp", "*.JSP", "*.JSPF", "*.JSPX", "*.XSP");

  @Override
  public void contextInitialized(ServletContextEvent event) {
    ServletContext context = event.getServletContext();
    if ("false".equals(context.getInitParameter(DISABLE_PARAMETER))) return;
    ServletRegistration notFound = context.getServletRegistration(SERVLET_NAME);
    if (notFound == null) return;
    for (String pattern : PATTERNS) {
      // One pattern per call: when any pattern of a call is already mapped, none of them is added
      notFound.addMapping(pattern);
    }
  }

  @Override
  public void contextDestroyed(ServletContextEvent event) {
    // Nothing to release
  }

}
