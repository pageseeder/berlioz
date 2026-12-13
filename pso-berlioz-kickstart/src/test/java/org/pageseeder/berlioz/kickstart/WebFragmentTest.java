package org.pageseeder.berlioz.kickstart;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies the security-relevant settings of the kickstart web fragment.
 */
class WebFragmentTest {

  @Test
  void sourceServletRequiresControl() throws Exception {
    Map<String, String> params = initParams("BerliozSource");
    assertEquals("true", params.get("requires-control"));
    assertEquals("IDENTITY", params.get("stylesheet"));
    assertTrue(params.get("cache-control").startsWith("private"), params.get("cache-control"));
  }

  @Test
  void otherServletsDoNotRequireControl() throws Exception {
    for (String name : new String[]{"BerliozHTML", "BerliozXML", "BerliozJSON"}) {
      assertNull(initParams(name).get("requires-control"), name);
    }
  }

  @Test
  void jspExtensionsAreMappedByListener() throws Exception {
    // A fragment mapping would clash with an application mapping the same extension in its web.xml
    assertEquals(List.of(), urlPatterns(JspNotFoundListener.SERVLET_NAME));
    assertEquals("org.pageseeder.berlioz.servlet.NotFoundServlet", servletClass(JspNotFoundListener.SERVLET_NAME));
    assertTrue(listenerClasses().contains(JspNotFoundListener.class.getName()));
  }

  private static List<String> listenerClasses() throws Exception {
    List<String> classes = new ArrayList<>();
    NodeList listeners = fragment().getElementsByTagNameNS("*", "listener");
    for (int i = 0; i < listeners.getLength(); i++) {
      classes.add(text((Element) listeners.item(i), "listener-class"));
    }
    return classes;
  }

  private static List<String> urlPatterns(String servletName) throws Exception {
    List<String> patterns = new ArrayList<>();
    NodeList mappings = fragment().getElementsByTagNameNS("*", "servlet-mapping");
    for (int i = 0; i < mappings.getLength(); i++) {
      Element mapping = (Element) mappings.item(i);
      if (servletName.equals(text(mapping, "servlet-name"))) {
        NodeList urlPatterns = mapping.getElementsByTagNameNS("*", "url-pattern");
        for (int j = 0; j < urlPatterns.getLength(); j++) {
          patterns.add(urlPatterns.item(j).getTextContent().trim());
        }
      }
    }
    return patterns;
  }

  private static String servletClass(String servletName) throws Exception {
    return text(servlet(servletName), "servlet-class");
  }

  private static Map<String, String> initParams(String servletName) throws Exception {
    Element servlet = servlet(servletName);
    Map<String, String> params = new HashMap<>();
    NodeList initParams = servlet.getElementsByTagNameNS("*", "init-param");
    for (int j = 0; j < initParams.getLength(); j++) {
      Element param = (Element) initParams.item(j);
      params.put(text(param, "param-name"), text(param, "param-value"));
    }
    return params;
  }

  private static Element servlet(String servletName) throws Exception {
    NodeList servlets = fragment().getElementsByTagNameNS("*", "servlet");
    for (int i = 0; i < servlets.getLength(); i++) {
      Element servlet = (Element) servlets.item(i);
      if (servletName.equals(text(servlet, "servlet-name"))) return servlet;
    }
    throw new AssertionError("Servlet not found: " + servletName);
  }

  private static Document fragment() throws Exception {
    DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
    factory.setNamespaceAware(true);
    try (InputStream in = Objects.requireNonNull(
        WebFragmentTest.class.getResourceAsStream("/META-INF/web-fragment.xml"))) {
      return factory.newDocumentBuilder().parse(in);
    }
  }

  private static String text(Element parent, String name) {
    return parent.getElementsByTagNameNS("*", name).item(0).getTextContent().trim();
  }
}
