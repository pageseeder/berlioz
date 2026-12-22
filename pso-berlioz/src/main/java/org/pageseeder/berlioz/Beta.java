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

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;

/**
 * Indicates that an API is still settling and may change or be removed in any release.
 *
 * <p>Beta APIs are supported and can be used in production. Where practical, they are deprecated
 * before an incompatible change or removal, but this is not guaranteed. Such changes are listed in
 * the changelog and the upgrade guide.
 *
 * <p>On a generator, this also applies to the output it writes.
 *
 * <p>This annotation is informational only: it does not change how Berlioz behaves. It is retained at
 * runtime so that tools can report the beta APIs in use, such as generators, through reflection.
 *
 * @author Christophe Lauret
 *
 * @version 0.14.10
 * @since 0.7
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
public @interface Beta {

}
