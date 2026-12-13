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
package org.pageseeder.mock.servlet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.servlet.ServletContext;
import javax.servlet.http.HttpSession;
import javax.servlet.http.HttpSessionContext;

/**
 * A mock HTTP session that keeps its attributes in memory.
 *
 * @author Christophe Lauret
 *
 * @version 0.13.1
 * @since 0.11.1
 */
public class MockHttpSession implements HttpSession {

  private long creationTime = System.currentTimeMillis();

  private long lastAccessedTime = this.creationTime;

  private String id = UUID.randomUUID().toString();

  private Map<String, Object> attributes = new HashMap<>();

  private boolean valid = true;

  private boolean isNew = true;

  private int maxInactiveInterval = 60;

  @Override
  public long getCreationTime() {
    checkIfValid();
    return this.creationTime;
  }

  @Override
  public String getId() {
    return this.id;
  }

  @Override
  public long getLastAccessedTime() {
    checkIfValid();
    return this.lastAccessedTime;
  }

  @Override
  public ServletContext getServletContext() {
    return null;
  }

  @Override
  public void setMaxInactiveInterval(int interval) {
    this.maxInactiveInterval = interval;
  }

  @Override
  public int getMaxInactiveInterval() {
    return this.maxInactiveInterval;
  }

  @Override
  @SuppressWarnings("deprecation")
  public HttpSessionContext getSessionContext() {
    throw new UnsupportedOperationException();
  }

  @Override
  public Object getAttribute(String name) {
    checkIfValid();
    return this.attributes.get(name);
  }

  @Override
  public Object getValue(String name) {
    return getAttribute(name);
  }

  @Override
  public Enumeration<String> getAttributeNames() {
    checkIfValid();
    return Collections.enumeration(this.attributes.keySet());
  }

  @Override
  public String[] getValueNames() {
    checkIfValid();
    List<String> names = new ArrayList<>(this.attributes.keySet());
    return names.toArray(new String[names.size()]);
  }

  @Override
  public void setAttribute(String name, Object value) {
    checkIfValid();
    this.attributes.put(name, value);
  }

  @Override
  public void putValue(String name, Object value) {
    setAttribute(name, value);
  }

  @Override
  public void removeAttribute(String name) {
    checkIfValid();
    this.attributes.remove(name);
  }

  @Override
  public void removeValue(String name) {
    removeAttribute(name);
  }

  @Override
  public void invalidate() {
    this.valid = false;
    this.attributes.clear();
  }

  @Override
  public boolean isNew() {
    checkIfValid();
    return this.isNew;
  }

  public String changeId() {
    checkIfValid();
    String newId = UUID.randomUUID().toString();
    this.id = newId;
    return newId;
  }

  public void access() {
    checkIfValid();
    this.lastAccessedTime = System.currentTimeMillis();
    this.isNew = false;
  }

  private void checkIfValid() {
    if (!this.valid) throw new IllegalStateException("HttpSession is no longer valid");
  }
}
