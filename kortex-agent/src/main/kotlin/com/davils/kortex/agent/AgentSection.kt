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

package com.davils.kortex.agent

import com.davils.konfig.core.configuration
import com.davils.konfig.core.validated
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.configuration.section

private const val SECTION: String = "agent"

/**
 * The section `agent` of the configuration of a service, which configures [Agent] from an [AgentModel].
 *
 * ```kotlin
 * val agent = AgentSection.prepare(model, materials).getOrNull() ?: return
 * service(scope, dispatcher) {
 *     install(Agent, agent) {
 *         credentials = meshCredentials
 *         discovery = found
 *     }
 * }
 * ```
 *
 * The section sets the primitives of the materials; the credentials of the mesh and its discovery are objects of the
 * code, set after the section.
 *
 * @since 1.0.0
 */
public val AgentSection: Section<AgentModel, AgentBuilder> =
    section(configuration<AgentModel>(SECTION) { validated() }) { model ->
        val primitives = materials.crypto
        configure {
            crypto = primitives
            host = model.host
            hostId = model.hostId
            zone = model.zone
            controlPlane = model.controlPlane
            authority = model.authority
            heartbeat = model.heartbeat
            instanceTtl = model.instanceTtl
            bundleRefresh = model.bundleRefresh
            isAccessEnforced = model.isAccessEnforced
            keyType = model.keyType
        }
    }
