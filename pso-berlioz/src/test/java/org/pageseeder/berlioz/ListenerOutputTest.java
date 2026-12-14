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
package org.pageseeder.berlioz;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

final class ListenerOutputTest {

  /** Records the messages it receives. */
  private static final class Recorder implements ListenerOutput.Receiver {
    final List<String> messages = new ArrayList<>();
    @Override public void info(String message) { this.messages.add("info " + message); }
    @Override public void warn(String message) { this.messages.add("warn " + message); }
  }

  @Test
  void insideCall_messagesAreReceived() {
    Recorder recorder = new Recorder();

    boolean result = ListenerOutput.call(recorder, () -> {
      ListenerOutput.info("Opening indexes");
      ListenerOutput.warn("Index needs rebuilding");
      return true;
    });

    assertTrue(result);
    assertEquals(List.of("info Opening indexes", "warn Index needs rebuilding"), recorder.messages);
  }

  @Test
  void outsideCall_messagesAreNotReceived() {
    Recorder recorder = new Recorder();
    ListenerOutput.call(recorder, () -> true);

    ListenerOutput.info("After the call");
    ListenerOutput.warn("After the call");

    assertEquals(List.of(), recorder.messages);
  }

  @Test
  void receiverIsRemoved_evenWhenTheListenerThrows() {
    Recorder recorder = new Recorder();

    assertThrows(IllegalStateException.class, () -> ListenerOutput.call(recorder, () -> {
      ListenerOutput.info("Before failing");
      throw new IllegalStateException("failed");
    }));
    ListenerOutput.info("After failing");

    assertEquals(List.of("info Before failing"), recorder.messages);
  }

  @Test
  void otherThreads_areNotReceived() {
    Recorder recorder = new Recorder();

    ListenerOutput.call(recorder, () -> {
      Thread thread = new Thread(() -> ListenerOutput.warn("From another thread"));
      thread.start();
      try {
        thread.join();
      } catch (InterruptedException ex) {
        Thread.currentThread().interrupt();
      }
      return true;
    });

    assertEquals(List.of(), recorder.messages);
  }

  @Test
  void nestedCall_restoresTheOuterReceiver() {
    Recorder outer = new Recorder();
    Recorder inner = new Recorder();

    ListenerOutput.call(outer, () -> {
      ListenerOutput.call(inner, () -> {
        ListenerOutput.warn("inner");
        return true;
      });
      ListenerOutput.warn("outer");
      return true;
    });

    assertEquals(List.of("warn inner"), inner.messages);
    assertEquals(List.of("warn outer"), outer.messages);
  }

  @Test
  void controlCharacters_areReplaced() {
    Recorder recorder = new Recorder();

    ListenerOutput.call(recorder, () -> {
      ListenerOutput.info("Opening \u001B[31mred\u0001 index");
      return true;
    });

    assertEquals(List.of("info Opening  [31mred  index"), recorder.messages);
  }

}
