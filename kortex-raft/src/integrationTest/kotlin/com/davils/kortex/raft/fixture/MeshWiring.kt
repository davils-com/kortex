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

import com.davils.konnect.core.port.Port
import com.davils.kortex.client.ClientsBuilder
import com.davils.kortex.client.Discovery
import com.davils.kortex.client.Endpoint
import com.davils.kortex.core.Service
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshClient
import com.davils.kortex.fixture.pki.meshServer
import com.davils.kortex.server.Server
import com.davils.kortex.server.ServerBuilder
import com.davils.krypt.tls.TlsContext
import java.util.concurrent.ConcurrentHashMap

internal class MeshWiring private constructor(
    private val pki: TestPki,
    private val servers: Map<String, TlsContext>,
    private val clients: Map<Pair<String, String>, TlsContext>,
    private val forged: Pair<String, String>?,
) : Wiring, Discovery {
    private val known: ConcurrentHashMap<String, Endpoint> = ConcurrentHashMap()

    override fun ServerBuilder.listen(name: String) {
        mesh {
            host = LOOPBACK
            port = Port(0)
            tls = servers.getValue(name)
        }
    }

    override fun ClientsBuilder.reach(name: String) {
        discovery = this@MeshWiring
        clients.filterKeys { (from, _) -> from == name }.forEach { (pair, context) ->
            target(
                pair.second,
            ) { tls = context }
        }
    }

    override fun principalOf(name: String, peer: String): String {
        val claimed = INTRUDER.takeIf { forged == name to peer } ?: peer
        return pki.idOf(claimed).toString()
    }

    override fun started(name: String, service: Service) {
        val listeners = checkNotNull(service.plugin(Server))
        known[name] = Endpoint.Mesh(host = LOOPBACK, port = Port(checkNotNull(listeners.meshPort)))
    }

    override suspend fun endpoints(service: String): List<Endpoint> = listOfNotNull(known[service])

    companion object {
        private const val LOOPBACK: String = "127.0.0.1"
        private const val INTRUDER: String = "intruder"

        suspend fun of(names: List<String>, forged: Pair<String, String>? = null): MeshWiring {
            val pki = TestPki.create()
            val servers = names.associateWith { name -> pki.meshServer(name) }
            val pairs = names.flatMap { name -> names.filter { peer -> peer != name }.map { peer -> name to peer } }
            val clients = pairs.associateWith { (name, peer) -> pki.meshClient(service = name, peer = peer) }
            return MeshWiring(pki = pki, servers = servers, clients = clients, forged = forged)
        }
    }
}
