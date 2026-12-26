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

package com.davils.kortex.network.client.internal

import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.kore.core.random.SecureEntropy
import com.davils.kortex.network.client.Balancing
import com.davils.kortex.network.client.Discovery
import com.davils.kortex.network.client.Endpoint
import com.davils.kortex.network.client.Timeouts
import com.davils.kortex.network.client.UnreachableServiceException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.HttpClient
import io.ktor.client.plugins.sse.SSE
import io.ktor.client.plugins.sse.SSEClientException
import io.ktor.client.plugins.sse.sse
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val PAYMENTS: String = "payments"

private val local: Endpoint = Endpoint.Ipc(IpcAddress.Named(IpcName("payments")))

private fun engineOf(discovery: Discovery, dispatcher: CoroutineDispatcher = Dispatchers.Default): ServiceEngine {
    val balancer = Balancer(
        balancing = Balancing.RoundRobin,
        isIpcPreferred = true,
        entropy = SecureEntropy,
        timeSource = TimeSource.Monotonic,
    )
    return ServiceEngine(
        service = PAYMENTS,
        identity = PAYMENTS,
        discovery = discovery,
        balancer = balancer,
        ejection = { Ejection(failures = 1, duration = 1.seconds) },
        tls = null,
        timeouts = Timeouts.DEFAULT,
        ipcDispatcher = dispatcher,
    )
}

class ServiceEngineTest : FunSpec({
    context("the engine of a service") {
        test("has a configuration of its own and closes without a delegate") {
            val engine = engineOf(discovery = Discovery { emptyList() })
            engine.config.pipelining shouldBe false
            engine.close()
        }

        test("sends a stream of server-sent events only over the mesh") {
            val engine = engineOf(discovery = Discovery { listOf(local) })
            HttpClient(engine) { install(SSE) }.use { client ->
                val failure = shouldThrow<SSEClientException> { client.sse("https://payments/events") { } }
                val cause = failure.cause.shouldBeInstanceOf<UnreachableServiceException>()
                cause.message shouldBe "No endpoint of $PAYMENTS can take the call"
            }
            engine.close()
        }
    }
})
