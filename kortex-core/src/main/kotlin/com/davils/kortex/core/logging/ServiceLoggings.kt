/*
 * Copyright 2026 Davils
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.davils.kortex.core.logging

import com.davils.kaddon.core.extension.Cardinality
import com.davils.kaddon.core.extension.ExtensionPoint
import com.davils.kaddon.core.extension.extensionPoint

/**
 * The extension point through which an addon provides the logging of the service, such as `Logging` of
 * `kortex-core`. It takes one [LoggingProvider]; a second one is refused.
 *
 * The service declares it, so an addon that extends it is refused in a host that `kortex { }` did not describe. The
 * service opens the logging as soon as its host is described, before anything starts, and hands it every record
 * written until then. It follows the point while the host runs: a logging that is unloaded is closed, one that is
 * loaded is opened.
 *
 * @since 1.0.0
 */
public val ServiceLoggings: ExtensionPoint<LoggingProvider> = extensionPoint(name = "kortex.service.logging") {
    cardinality = Cardinality.Single
}
