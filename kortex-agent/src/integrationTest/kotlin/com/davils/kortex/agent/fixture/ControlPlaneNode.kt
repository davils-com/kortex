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

import com.davils.konnect.core.port.Port
import com.davils.kortex.authority.IssuingAuthority
import com.davils.kortex.controlplane.Registry
import com.davils.kortex.core.Service
import com.davils.kortex.raft.RaftNode
import com.davils.kortex.raft.Role
import com.davils.kortex.server.Listeners

internal class ControlPlaneNode(
    val name: String,
    val service: Service,
    val authority: IssuingAuthority,
    val registry: Registry,
    val listeners: Listeners,
    val raft: RaftNode?,
) {
    val meshPort: Port get() = Port(checkNotNull(listeners.meshPort))

    val isLeader: Boolean get() = raft?.run { status.value.role } == Role.Leader
}
