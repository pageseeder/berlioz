package org.pageseeder.berlioz.http;

import java.net.URI;

import javax.servlet.http.HttpServletRequest;

/**
 * Test policy registered through {@code META-INF/services}: permits exactly one loopback
 * redirect URI, as a native application would register it (RFC 8252).
 */
public final class LoopbackTestRedirectPolicy implements RedirectPolicy {

  static final String LOOPBACK_CALLBACK = "http://127.0.0.1:5000/callback";

  @Override
  public boolean isPermitted(URI target, HttpServletRequest request) {
    return LOOPBACK_CALLBACK.equals(target.toString());
  }

}
