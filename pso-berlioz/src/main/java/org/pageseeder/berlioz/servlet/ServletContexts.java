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

import java.io.File;

import javax.servlet.ServletContext;

/**
 * Locates the folder of a web application from its servlet context.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.8
 * @since 0.14.8
 */
final class ServletContexts {

  private ServletContexts() {
  }

  /**
   * Returns the root folder of the web application, which contains <code>WEB-INF</code>.
   *
   * <p>Berlioz reads its configuration from files in <code>WEB-INF</code>, so the web
   * application must be unpacked. A container that serves a WAR without unpacking it gives
   * no real path.
   *
   * @param context The servlet context
   * @return the root folder of the web application
   * @throws IllegalStateException if the servlet context has no real path, such as for a WAR that was not unpacked
   */
  static File root(ServletContext context) {
    String root = context.getRealPath("/");
    if (root == null) {
      throw new IllegalStateException("Berlioz requires an unpacked web application, but '"
          + context.getContextPath() + "' has no real path: configure the container to unpack the WAR"
          + " (Tomcat unpackWARs=\"true\", Jetty extractWAR=true)");
    }
    return new File(root);
  }

}
