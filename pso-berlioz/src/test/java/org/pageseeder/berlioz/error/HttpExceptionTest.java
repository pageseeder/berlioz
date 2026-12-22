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
package org.pageseeder.berlioz.error;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class HttpExceptionTest {

  @Test
  void headers_defaultEmpty() {
    HttpException ex = new HttpException("busy", 503) {};
    assertTrue(ex.headers().isEmpty());
  }

  @Test
  void header_setsValueRetrievableViaHeaders() {
    HttpException ex = new HttpException("busy", 503) {}.header("Retry-After", "30");
    assertEquals("30", ex.headers().get("Retry-After"));
  }

  @Test
  void header_returnsSameInstanceForChaining() {
    HttpException ex = new HttpException("busy", 503) {};
    HttpException chained = ex.header("Retry-After", "30");
    assertSame(ex, chained);
  }

  @Test
  void header_sameNameTwice_lastCallWins() {
    HttpException ex = new HttpException("busy", 503) {}
        .header("Retry-After", "30")
        .header("Retry-After", "60");
    assertEquals("60", ex.headers().get("Retry-After"));
    assertEquals(1, ex.headers().size());
  }

  @Test
  void header_replacesIgnoringCaseAndPreservesPreviousSnapshot() {
    HttpException ex = new HttpException("busy", 503) {}.header("Retry-After", "30");
    Map<String, String> original = ex.headers();
    ex.header("retry-after", "60");

    assertEquals("30", original.get("RETRY-AFTER"));
    assertEquals(1, ex.headers().size());
    assertEquals("60", ex.headers().get("Retry-After"));
  }

  @Test
  void header_keepsLastNameSpelling() {
    HttpException ex = new HttpException("busy", 503) {}
        .header("retry-after", "30")
        .header("Retry-After", "60");

    assertEquals(Map.of("Retry-After", "60"), Map.copyOf(ex.headers()));
  }

  @Test
  void header_multipleNames_allPresent() {
    HttpException ex = new HttpException("busy", 503) {}
        .header("Retry-After", "30")
        .header("X-Rate-Limit-Reset", "1700000000");
    assertEquals(Map.of("Retry-After", "30", "X-Rate-Limit-Reset", "1700000000"), ex.headers());
  }

  @Test
  void header_invalidName_throwsIllegalArgumentException() {
    HttpException ex = new HttpException("busy", 503) {};
    assertThrows(IllegalArgumentException.class, () -> ex.header("Invalid Name", "30"));
  }

  @Test
  void header_invalidValue_throwsIllegalArgumentException() {
    HttpException ex = new HttpException("busy", 503) {};
    assertThrows(IllegalArgumentException.class, () -> ex.header("Retry-After", "30\r\nX-Injected: true"));
  }

  @Test
  void header_nullName_throwsNullPointerException() {
    HttpException ex = new HttpException("busy", 503) {};
    assertThrows(NullPointerException.class, () -> ex.header(null, "30"));
  }

  @Test
  void header_nullValue_throwsNullPointerException() {
    HttpException ex = new HttpException("busy", 503) {};
    assertThrows(NullPointerException.class, () -> ex.header("Retry-After", null));
  }

  @Test
  void headers_returnsUnmodifiableView() {
    HttpException ex = new HttpException("busy", 503) {}.header("Retry-After", "30");
    Map<String, String> headers = ex.headers();
    assertThrows(UnsupportedOperationException.class, () -> headers.put("X", "y"));
  }

  // findIn ---------------------------------------------------------------------------------------

  @Test
  void findIn_directMatch_returnsSameInstance() {
    HttpException ex = new HttpException("busy", 503) {};
    assertSame(ex, HttpException.findIn(ex));
  }

  @Test
  void findIn_wrappedInCause_findsOriginal() {
    HttpException ex = new HttpException("busy", 503) {}.header("Retry-After", "30");
    Exception wrapper = new Exception("wrapped", ex);
    assertSame(ex, HttpException.findIn(wrapper));
  }

  @Test
  void findIn_noHttpExceptionInChain_returnsNull() {
    Exception plain = new RuntimeException("boom", new IllegalStateException("cause"));
    assertNull(HttpException.findIn(plain));
  }

  @Test
  void findIn_cyclicCauseChain_returnsNull() {
    Exception first = new RuntimeException("first");
    Exception second = new RuntimeException("second");
    first.initCause(second);
    second.initCause(first);

    assertTimeoutPreemptively(Duration.ofSeconds(1),
        () -> assertNull(HttpException.findIn(first)));
  }

  @Test
  void findIn_atMaximumCauseDepth_findsHttpException() {
    HttpException signal = new HttpException("busy", 503) {};
    Throwable wrapper = signal;
    for (int depth = 1; depth < 100; depth++) {
      wrapper = new RuntimeException("wrapper " + depth, wrapper);
    }

    assertSame(signal, HttpException.findIn(wrapper));
  }

  @Test
  void findIn_beyondMaximumCauseDepth_returnsNull() {
    HttpException signal = new HttpException("busy", 503) {};
    Throwable wrapper = signal;
    for (int depth = 0; depth < 100; depth++) {
      wrapper = new RuntimeException("wrapper " + depth, wrapper);
    }

    assertNull(HttpException.findIn(wrapper));
  }

  @Test
  void findIn_null_returnsNull() {
    assertNull(HttpException.findIn(null));
  }

  // Problem returned by a subclass --------------------------------------------------------------

  @Test
  void forHttpException_matchingStatus_usesProblemOfSubclass() {
    ProblemDetails problem = ProblemDetails.of(451).title("Legal Hold");
    assertSame(problem, Problems.forHttpException(new CustomException(451, problem)));
  }

  @Test
  void forHttpException_differentStatus_usesDefaultProblem() {
    HttpException ex = new CustomException(503, ProblemDetails.of(200).title("Not an error"));
    assertDefaultProblem(Problems.forHttpException(ex));
    assertDefaultProblem(Problems.forHttpException(ex, DetailLevel.MINIMAL));
  }

  @Test
  void forHttpException_nullProblem_usesDefaultProblem() {
    assertDefaultProblem(Problems.forHttpException(new CustomException(503, null)));
  }

  private static void assertDefaultProblem(ProblemDetails problem) {
    assertEquals(new HttpException("custom", 503) {}.toProblem().toJson(), problem.toJson());
  }

  private static final class CustomException extends HttpException {

    private static final long serialVersionUID = 1L;

    private final transient ProblemDetails problem;

    CustomException(int code, ProblemDetails problem) {
      super("custom", code);
      this.problem = problem;
    }

    @Override
    public ProblemDetails toProblem() {
      return this.problem;
    }
  }

  // headersIn ------------------------------------------------------------------------------------

  @Test
  void headersIn_wrappedSignal_returnsSignalHeaders() {
    HttpException signal = new HttpException("busy", 503) {}.header("Retry-After", "30");
    Exception wrapper = new RuntimeException("wrapped", signal);

    assertSame(signal.headers(), HttpException.headersIn(wrapper));
  }

  @Test
  void headersIn_noSignal_returnsEmptyMap() {
    assertTrue(HttpException.headersIn(new RuntimeException("boom")).isEmpty());
  }

  @Test
  void headersIn_null_returnsEmptyMap() {
    assertTrue(HttpException.headersIn(null).isEmpty());
  }

}
