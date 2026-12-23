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

package com.davils.kortex.benchmark

import com.davils.konnect.core.port.Port
import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshClient
import com.davils.kortex.fixture.pki.meshServer
import com.davils.kortex.network.client.Clients
import com.davils.kortex.network.client.ServiceClients
import com.davils.kortex.network.server.Server
import com.davils.kortex.network.server.standard.Health
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.Param
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.benchmark.TearDown
import java.util.UUID

@State(Scope.Benchmark)
class CallBenchmark {
    @Param("Mesh", "Ipc")
    var transport: String = ""

    private var harness: Harness? = null
    private var clients: ServiceClients? = null

    @Setup
    fun prepare() {
        val opened = Harness()
        harness = opened
        val pki = opened.joined { TestPki.create() }
        val server = opened.joined { pki.meshServer(CALLEE) }
        val client = opened.joined { pki.meshClient(service = CALLER, peer = CALLEE) }
        val random = UUID.randomUUID().toString()
        val address = IpcAddress.Named(IpcName("kortex-benchmark-" + random.take(SUFFIX)))
        val isIpc = transport == IPC
        val callee = opened.start(name = CALLEE) {
            install(Server) {
                mesh {
                    host = LOOPBACK
                    port = Port(0)
                    tls = server
                }
                ipc { this.address = address }
            }
            install(Health)
        }
        val listeners = checkNotNull(callee.addon(Server)) { "The callee has no listeners" }
        val port = Port(checkNotNull(listeners.meshPort) { "The callee has no mesh listener" })
        val caller = opened.start(name = CALLER) {
            install(Clients) {
                tls = client
                target(CALLEE) {
                    if (isIpc) ipc(address)
                    if (!isIpc) mesh(host = LOOPBACK, port = port)
                }
            }
        }
        clients = checkNotNull(caller.addon(Clients)) { "The caller has no clients" }
        check(call()) { "The call did not reach the callee" }
    }

    @TearDown
    fun release() {
        harness?.close()
    }

    @Benchmark
    fun call(): Boolean {
        val reaching = checkNotNull(clients) { "No clients are open" }
        val running = checkNotNull(harness) { "No service runs" }
        return running.joined { reaching.http(CALLEE).get(LIVE).status == HttpStatusCode.OK }
    }

    private companion object {
        private const val CALLEE: String = "payments"
        private const val CALLER: String = "orders"
        private const val IPC: String = "Ipc"
        private const val LOOPBACK: String = "127.0.0.1"
        private const val LIVE: String = "https://$CALLEE/health/live"
        private const val SUFFIX: Int = 8
    }
}
