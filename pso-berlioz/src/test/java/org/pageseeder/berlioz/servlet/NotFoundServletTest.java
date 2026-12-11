package org.pageseeder.berlioz.servlet;

import static org.junit.jupiter.api.Assertions.assertEquals;

import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.Test;

class NotFoundServletTest {

  @Test
  void service_sendsNotFoundForAnyMethod() throws Exception {
    for (String method : new String[]{"GET", "HEAD", "POST", "PUT", "DELETE", "OPTIONS", "PROPFIND"}) {
      HttpServletRequest req = ServletTestSupport.request().method(method).uri("/index.jsp").build();
      ServletTestSupport.ResponseRecorder recorder = ServletTestSupport.response();

      new NotFoundServlet().service((ServletRequest) req, (ServletResponse) recorder.build());

      assertEquals(404, recorder.status, method);
      assertEquals("", recorder.content(), method);
    }
  }

}
