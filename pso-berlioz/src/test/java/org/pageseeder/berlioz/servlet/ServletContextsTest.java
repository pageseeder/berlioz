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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.lang.reflect.Proxy;
import java.util.List;

import javax.servlet.ServletContext;

import org.junit.jupiter.api.Test;
import org.pageseeder.berlioz.LifecycleListener;

class ServletContextsTest {

  @Test
  void root_isRealPath() {
    assertEquals(new File("/work/app"), ServletContexts.root(context("/work/app")));
  }

  @Test
  void root_withoutRealPath_explainsThatTheWarMustBeUnpacked() {
    ServletContext context = context(null);
    IllegalStateException ex = assertThrows(IllegalStateException.class, () -> ServletContexts.root(context));
    assertTrue(ex.getMessage().contains("'/app'"), ex.getMessage());
    assertTrue(ex.getMessage().contains("unpack the WAR"), ex.getMessage());
  }

  @Test
  void appInitializer_withoutRealPath_failsWithClearMessage() {
    ServletContext context = context(null);
    List<LifecycleListener> none = List.of();
    IllegalStateException ex = assertThrows(IllegalStateException.class, () -> AppInitializer.newInstance(context, none));
    assertTrue(ex.getMessage().startsWith("Berlioz requires an unpacked web application"), ex.getMessage());
  }

  private static ServletContext context(String realPath) {
    return (ServletContext) Proxy.newProxyInstance(ServletContext.class.getClassLoader(),
        new Class<?>[] {ServletContext.class}, (proxy, m, args) -> {
          if ("getRealPath".equals(m.getName())) return realPath;
          if ("getContextPath".equals(m.getName())) return "/app";
          return ServletTestSupport.defaultValue(m.getReturnType());
        });
  }

}
