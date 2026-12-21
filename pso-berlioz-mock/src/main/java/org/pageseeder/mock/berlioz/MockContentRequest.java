/*
 * Copyright 2016 Allette Systems (Australia)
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
package org.pageseeder.mock.berlioz;

import java.io.File;
import java.text.ParseException;
import java.util.Date;
import java.util.Enumeration;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpSession;

import org.pageseeder.berlioz.content.ContentRequest;
import org.pageseeder.berlioz.content.ContentStatus;
import org.pageseeder.berlioz.content.Environment;
import org.pageseeder.berlioz.content.Location;
import org.pageseeder.berlioz.servlet.HttpEnvironment;
import org.pageseeder.berlioz.servlet.HttpLocation;
import org.pageseeder.berlioz.servlet.HttpRequestWrapper;
import org.pageseeder.berlioz.util.ISO8601;
import org.pageseeder.mock.servlet.MockHttpServletRequest;

/**
 * A mock {@link ContentRequest} backed by a {@link MockHttpServletRequest}, for testing content generators.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.2
 * @since 0.11.1
 */
public class MockContentRequest implements ContentRequest{

  private final MockHttpServletRequest http;

  private Environment environment;

  private String redirectURL;

  private ContentStatus status;

  public MockContentRequest() {
    this(new MockHttpServletRequest());
  }

  public MockContentRequest(MockHttpServletRequest http) {
    this.http = http;
    this.environment = new HttpEnvironment(new File("."), new File("."), "");
  }

  @Override
  public Object getAttribute(String name) {
    return this.http.getAttribute(name);
  }

  @Override
  public String getBerliozPath() {
    return HttpRequestWrapper.getBerliozPath(this.http);
  }

  @Override
  public Cookie[] getCookies() {
    return this.http.getCookies();
  }

  @Override
  public Date getDateParameter(String name) {
    String value = getParameter(name);
    if (value == null) return null;
    try {
      return ISO8601.parseAuto(value);
    } catch (ParseException ex) {
      return null;
    }
  }

  @Override
  public Environment getEnvironment() {
    return this.environment;
  }

  @Override
  public int getIntParameter(String name, int fallback) {
    String value = getParameter(name);
    if (value == null || "".equals(value)) return fallback;
    try {
      return Integer.parseInt(value);
    } catch (NumberFormatException ex) {
      return fallback;
    }
  }

  @Override
  public long getLongParameter(String name, long fallback) {
    String value = getParameter(name);
    if (value == null || "".equals(value)) return fallback;
    try {
      return Long.parseLong(value);
    } catch (NumberFormatException ex) {
      return fallback;
    }
  }

  @Override
  public Location getLocation() {
    return HttpLocation.build(this.http);
  }

  @Override
  public String getParameter(String name) {
    String value = this.http.getParameter(name);
    return "".equals(value) ? null : value;
  }

  @Override
  public String getParameter(String name, String fallback) {
    String value = getParameter(name);
    return value == null ? fallback : value;
  }

  @Override
  public Enumeration<String> getParameterNames() {
    return this.http.getParameterNames();
  }

  @Override
  public String[] getParameterValues(String name) {
    return this.http.getParameterValues(name);
  }

  @Override
  public HttpSession getSession() {
    return this.http.getSession(false);
  }

  @Override
  public void setAttribute(String name, Object value) {
    this.http.setAttribute(name, value);
  }

  @Override
  public void setRedirect(String url, ContentStatus status) {
    this.redirectURL = url;
    this.status = status;
  }

  @Override
  public void setStatus(ContentStatus status) {
    this.status = status;
  }

  public ContentStatus getStatus() {
    return this.status;
  }

  public String getRedirectURL() {
    return this.redirectURL;
  }

  public void setEnvironment(Environment environment) {
    this.environment = environment;
  }

  public void setParameter(String name, String value) {
    this.http.setParameter(name, value);
  }

}
