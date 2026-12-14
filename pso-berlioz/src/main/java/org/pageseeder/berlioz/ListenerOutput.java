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

import java.util.function.BooleanSupplier;

import org.jspecify.annotations.Nullable;
import org.pageseeder.berlioz.util.SafeStrings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Reports the progress of a lifecycle listener in the <i>Lifecycle</i> section of the startup
 * and shutdown report.
 *
 * <p>Call {@link #info(String)} and {@link #warn(String)} from {@link LifecycleListener#start()}
 * or {@link LifecycleListener#stop()}, on the thread that Berlioz calls them on. For example:
 * <pre>
 *   public boolean start() {
 *     ListenerOutput.info("Opening indexes");
 *     if (needsRebuild) ListenerOutput.warn("Index needs rebuilding");
 *     return true;
 *   }
 * </pre>
 *
 * <p>Called from another thread, or after the listener method has returned, the message is logged
 * instead, at <code>INFO</code> or <code>WARN</code>. Control characters in messages are replaced.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.8
 * @since 0.14.8
 */
@Beta
public final class ListenerOutput {

  private static final Logger LOGGER = LoggerFactory.getLogger(ListenerOutput.class);

  /**
   * The receiver of the listener method running on this thread, if any.
   */
  private static final ThreadLocal<@Nullable Receiver> CURRENT = new ThreadLocal<>();

  private ListenerOutput() {
  }

  /**
   * Reports progress in the <i>Lifecycle</i> section at <code>normal</code> and
   * <code>verbose</code>. The <code>quiet</code> console hides progress and the
   * <code>legacy</code> console prints it with the startup or shutdown prefix.
   *
   * @param message The message, such as <code>Opening indexes</code>
   */
  public static void info(String message) {
    String text = SafeStrings.forDiagnostic(message);
    Receiver receiver = CURRENT.get();
    if (receiver != null) receiver.info(text);
    else LOGGER.info("{}", text);
  }

  /**
   * Reports a warning with the listener name and includes it in the summary count at
   * <code>quiet</code>, <code>normal</code> and <code>verbose</code>. The <code>legacy</code>
   * console prints the phase prefix and <code>(!)</code> without a listener name or count.
   *
   * @param message The message, such as <code>Index needs rebuilding</code>
   */
  public static void warn(String message) {
    String text = SafeStrings.forDiagnostic(message);
    Receiver receiver = CURRENT.get();
    if (receiver != null) receiver.warn(text);
    else LOGGER.warn("{}", text);
  }

  /**
   * Calls a listener method, sending the messages it reports from this thread to the receiver.
   *
   * <p>Berlioz calls this method when it starts or stops a listener; applications do not need to.
   *
   * @param receiver Receives the messages of the listener
   * @param method   The listener method to call
   *
   * @return the value returned by the method
   */
  public static boolean call(Receiver receiver, BooleanSupplier method) {
    Receiver previous = CURRENT.get();
    CURRENT.set(receiver);
    try {
      return method.getAsBoolean();
    } finally {
      if (previous != null) CURRENT.set(previous);
      else CURRENT.remove();
    }
  }

  /**
   * Receives the messages of a listener method, with control characters already replaced.
   *
   * <p>Implemented by Berlioz to add them to the startup or shutdown report.
   */
  public interface Receiver {

    /**
     * @param message The progress of the listener
     */
    void info(String message);

    /**
     * @param message A warning of the listener
     */
    void warn(String message);
  }

}
