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

package com.davils.kortex.raft.fixture

import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.kortex.client.ClientsBuilder
import com.davils.kortex.core.Service
import com.davils.kortex.core.ServiceState
import com.davils.kortex.server.ServerBuilder
import java.util.UUID

internal class IpcWiring(names: List<String>) : Wiring {
    private val addresses: Map<String, IpcAddress> = names.associateWith { _ -> addressOf() }

    override fun ServerBuilder.listen(name: String) {
        ipc { address = addresses.getValue(name) }
    }

    override fun ClientsBuilder.reach(name: String) {
        addresses.filterKeys { peer -> peer != name }.forEach { (peer, address) -> target(peer) { ipc(address) } }
    }

    override fun principalOf(name: String, peer: String): String = principal

    override fun started(name: String, service: Service) {
        check(service.state.value == ServiceState.Running) { "The service $name did not start" }
    }

    private companion object {
        private const val SUFFIX_LENGTH: Int = 8

        private val process: ProcessHandle.Info = ProcessHandle.current().info()

        private val principal: String = "ipc:" + process.user().orElseThrow()

        private fun addressOf(): IpcAddress {
            val random = UUID.randomUUID().toString()
            return IpcAddress.Named(IpcName("kortex-raft-" + random.take(SUFFIX_LENGTH)))
        }
    }
}
