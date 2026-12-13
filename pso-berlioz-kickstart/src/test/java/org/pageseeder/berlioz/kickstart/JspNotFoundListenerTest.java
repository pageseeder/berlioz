package org.pageseeder.berlioz.kickstart;

import org.junit.jupiter.api.Test;

import javax.servlet.ServletContext;
import javax.servlet.ServletContextEvent;
import javax.servlet.ServletRegistration;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class JspNotFoundListenerTest {

  @Test
  void mapsEveryJspExtension() {
    FakeContext context = new FakeContext();
    context.servlets.add(JspNotFoundListener.SERVLET_NAME);
    initialize(context);
    assertEquals(JspNotFoundListener.PATTERNS, context.mappedTo(JspNotFoundListener.SERVLET_NAME));
    // One pattern per call, so that a clash on one does not prevent the others
    assertEquals(JspNotFoundListener.PATTERNS.size(), context.calls);
  }

  @Test
  void keepsTheApplicationMappings() {
    FakeContext context = new FakeContext();
    context.servlets.add(JspNotFoundListener.SERVLET_NAME);
    context.mappings.put("*.jsp", "jsp");
    context.mappings.put("*.JSP", "jsp");
    initialize(context);
    assertEquals("jsp", context.mappings.get("*.jsp"));
    assertEquals("jsp", context.mappings.get("*.JSP"));
    assertEquals(List.of("*.jspf", "*.jspx", "*.xsp", "*.JSPF", "*.JSPX", "*.XSP"),
        context.mappedTo(JspNotFoundListener.SERVLET_NAME));
  }

  @Test
  void mapsNothingWhenDisabled() {
    FakeContext context = new FakeContext();
    context.servlets.add(JspNotFoundListener.SERVLET_NAME);
    context.parameters.put(JspNotFoundListener.DISABLE_PARAMETER, "false");
    initialize(context);
    assertTrue(context.mappings.isEmpty());
  }

  @Test
  void mapsWhenParameterIsNotFalse() {
    FakeContext context = new FakeContext();
    context.servlets.add(JspNotFoundListener.SERVLET_NAME);
    context.parameters.put(JspNotFoundListener.DISABLE_PARAMETER, "true");
    initialize(context);
    assertEquals(JspNotFoundListener.PATTERNS, context.mappedTo(JspNotFoundListener.SERVLET_NAME));
  }

  @Test
  void mapsNothingWithoutServlet() {
    FakeContext context = new FakeContext();
    initialize(context);
    assertTrue(context.mappings.isEmpty());
  }

  private static void initialize(FakeContext context) {
    new JspNotFoundListener().contextInitialized(new ServletContextEvent(context.proxy()));
  }

  /**
   * The parts of a servlet context that the listener uses, with the clash rule of
   * {@link ServletRegistration#addMapping(String...)}.
   */
  private static final class FakeContext {

    final Map<String, String> parameters = new HashMap<>();
    final List<String> servlets = new ArrayList<>();
    final Map<String, String> mappings = new LinkedHashMap<>();
    int calls = 0;

    List<String> mappedTo(String servlet) {
      List<String> patterns = new ArrayList<>();
      mappings.forEach((pattern, name) -> { if (name.equals(servlet)) patterns.add(pattern); });
      return patterns;
    }

    ServletContext proxy() {
      return (ServletContext) Proxy.newProxyInstance(getClass().getClassLoader(),
          new Class<?>[]{ServletContext.class}, (p, method, args) -> {
            switch (method.getName()) {
              case "getInitParameter": return parameters.get((String) args[0]);
              case "getServletRegistration":
                return servlets.contains((String) args[0]) ? registration((String) args[0]) : null;
              default: throw new UnsupportedOperationException(method.getName());
            }
          });
    }

    private ServletRegistration registration(String name) {
      return (ServletRegistration) Proxy.newProxyInstance(getClass().getClassLoader(),
          new Class<?>[]{ServletRegistration.class}, (p, method, args) -> {
            if (!"addMapping".equals(method.getName())) throw new UnsupportedOperationException(method.getName());
            calls++;
            String[] patterns = (String[]) args[0];
            Set<String> clash = new HashSet<>();
            for (String pattern : patterns) {
              if (mappings.containsKey(pattern)) clash.add(pattern);
            }
            if (clash.isEmpty()) {
              for (String pattern : patterns) mappings.put(pattern, name);
            }
            return clash;
          });
    }
  }
}
