/*
 * Copyright 2015 Allette Systems (Australia)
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

import java.io.Serializable;

import javax.servlet.http.HttpServletRequest;

import org.pageseeder.berlioz.content.PathInfo;
import org.pageseeder.berlioz.xml.XmlWriter;

/**
 * An implementation of the path info based on HTTP servlets.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.10
 * @since 0.9.13
 */
public final class HttpPathInfo implements PathInfo, Serializable {

  /**
   * As per requirement for <code>Serializable</code>.
   */
  private static final long serialVersionUID = -2025665764421725251L;

  /**
   * The Web application context.
   */
  private final String context;

  /**
   * The extension including the dot, or the empty string.
   */
  private final String extension;

  /**
   * The servlet prefix, or the empty string.
   */
  private final String prefix;

  /**
   * The berlioz path.
   */
  private final String path;

  /**
   * Creates a new PathInfo for HTTP.
   *
   * @param req the HTTP servlet request.
   *
   * @throws NullPointerException if the request is <code>null</code>
   */
  HttpPathInfo(HttpServletRequest req) {
    this.context = req.getContextPath();
    String pathInfo = req.getPathInfo();
    String servletPath = req.getServletPath();
    if (pathInfo != null) {
      this.path = pathInfo;
      this.prefix = servletPath;
      this.extension = "";
    } else {
      this.path = withoutExtension(servletPath);
      this.prefix = "";
      this.extension = servletPath.substring(this.path.length());
    }
  }

  /** Returns the path for service lookup without constructing the full location. */
  static String routingPath(HttpServletRequest req) {
    String pathInfo = req.getPathInfo();
    return pathInfo != null ? pathInfo : withoutExtension(req.getServletPath());
  }

  private static String withoutExtension(String servletPath) {
    int dot = servletPath.lastIndexOf('.');
    return dot == -1 ? servletPath : servletPath.substring(0, dot);
  }

  @Override
  public String context() {
    return this.context;
  }

  @Override
  public String extension() {
    return this.extension;
  }

  @Override
  public String path() {
    return this.path;
  }

  @Override
  public String prefix() {
    return this.prefix;
  }

  @Override
  public XmlWriter toXml(XmlWriter xml) {
    xml.openElement("path");
    if (!this.context.isEmpty()) {
      xml.attribute("context", this.context);
    }
    if (!this.prefix.isEmpty()) {
      xml.attribute("prefix", this.prefix);
    }
    xml.attribute("info", this.path);
    if (!this.extension.isEmpty()) {
      xml.attribute("extension", this.extension);
    }
    xml.closeElement();
    return xml;
  }

  @Override
  public String toString() {
    return this.context +this.prefix +this.path +this.extension;
  }
}
