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

package com.davils.kortex.agent.fixture

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.Unconfigured
import com.davils.kaddon.core.addon.UnconfiguredBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.kortex.agent.Agent
import com.davils.kortex.core.coordination.Coordination
import com.davils.kortex.core.extension.serviceExtensions

internal val coordinated: Addon<UnconfiguredBuilder, Unconfigured, () -> Coordination> =
    createAddon(id = "com.acme.coordinated") {
        requires(Agent)
        val extensions = serviceExtensions()
        start {
            val points = extensions.get()
            val found = { checkNotNull(points.coordination) { "The agent brings a coordination" } }
            found
        }
    }
