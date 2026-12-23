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

package com.davils.kortex.core.coordination

import com.davils.kaddon.core.extension.Cardinality
import com.davils.kaddon.core.extension.ExtensionPoint
import com.davils.kaddon.core.extension.extensionPoint

/**
 * The extension point through which the agent of a mesh, or the control plane for its own service, brings the
 * [Coordination] of the service; it takes one, a second one is refused. The coordination serves once the addon that
 * brings it started, so an addon uses it from its `started` block or later, never from its `start` block, whose order
 * among the addons is not fixed.
 *
 * @since 1.0.0
 */
public val Coordinations: ExtensionPoint<Coordination> = extensionPoint(name = "kortex.coordination") {
    cardinality = Cardinality.Single
}
