/*
 * Copyright 2015 Allette Systems (Australia)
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

/**
 * An interface that can be used to provide methods for when Berlioz starts and stop.
 *
 * <p>Implementations can be used to initialize database connections, indexes, and other I/O
 *  resources, which are common to many generators.
 *
 * <p>Implementations must provide an <code>public</code> empty constructor for the init servlet
 * to invoke through reflection.
 *
 * <p>Listeners are started in the order they are registered, and every listener is started even
 * when another fails to start. They are stopped in the reverse order, so that a listener that
 * depends on another one registered before it stops first. A listener that depends on another
 * must check that what it needs is available when it starts, and return <code>false</code> if not.
 *
 * @author Christophe Lauret
 *
 * @version 0.9.1
 * @since 0.9
 */
@Beta
public interface LifecycleListener {

  /**
   * This method is called when Berlioz starts by the BerliozInit servlet's initialization method.
   *
   * <p>It is called after the system properties and global settings have been loaded.
   *
   * <p>This method should not throw any error. Errors must be handled internally and return <code>false</code>.
   *
   * <p>Feedback on this method may be reported on <code>System.out</code> and prefixed by
   * <code>[BERLIOZ_INIT] </code>. For example:
   * <pre>
   *   [BERLIOZ_INIT] Checking required properties - OK
   *   [BERLIOZ_INIT] Initializing index in /WEB-INF/index - OK
   *   [BERLIOZ_INIT] Initializing database in /WEB-INF/db - OK
   * </pre>
   *
   * @return <code>true</code> if the start was successful.
   */
  boolean start();

  /**
   * This method is called when the destroy method of the BerliozInit servlet is invoked.
   *
   * <p>This method should not throw any error. Errors must be handled internally.
   *
   * <p>Feedback on this method may be reported on <code>System.out</code> and prefixed by
   * <code>[BERLIOZ_STOP] </code>. For example:
   * <pre>
   *   [BERLIOZ_STOP] Releasing all index resources OK
   *   [BERLIOZ_STOP] Closing database connections OK
   * </pre>
   *
   * @return <code>true</code> if the stop was successful.
   */
  boolean stop();

}
