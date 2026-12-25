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

package com.davils.kortex.agent.internal

import com.davils.kollect.core.health.HealthStatus
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.seconds

private const val NAME: String = "0193f0a0-0000-7000-8000-000000000003"
private const val PORT: Int = 8444
private const val NODE: String = "node-a"
private const val TTL_SECONDS: Int = 10
private const val IPC: String = "user:orders"

private fun advertisedOn(hostId: String?, address: String = "10.0.0.7"): Advertised = Advertised(
    name = NAME,
    service = "orders",
    version = "1.2.0",
    host = address,
    hostId = hostId,
    zone = null,
    ttl = TTL_SECONDS.seconds,
)

class AdvertisedTest : FunSpec({
    context("the instance an agent registers") {
        test("names its mesh listener, and its IPC listener only with the name of its host") {
            val local = instanceOf(advertised = advertisedOn(NODE), meshPort = PORT, ipc = IPC, isReady = true)
            local.metadata.name shouldBe NAME
            local.spec.version shouldBe "1.2.0"
            local.spec.endpoint.mesh
                ?.port shouldBe PORT
            local.spec.endpoint.ipc shouldBe IPC
            local.spec.endpoint.host shouldBe NODE
            local.status.ready shouldBe true
            local.ttlSeconds shouldBe TTL_SECONDS
            val remote = instanceOf(advertised = advertisedOn(null), meshPort = null, ipc = IPC, isReady = false)
            remote.spec.endpoint.mesh shouldBe null
            remote.spec.endpoint.ipc shouldBe null
            val silent = instanceOf(advertised = advertisedOn(NODE), meshPort = PORT, ipc = null, isReady = false)
            silent.spec.endpoint.ipc shouldBe null
        }

        test("names an IPv6 address without the brackets of a URL") {
            listOf("fd00::7", "[fd00::7]").forEach { address ->
                val advertised = advertisedOn(NODE, address)
                val instance = instanceOf(advertised = advertised, meshPort = PORT, ipc = IPC, isReady = true)
                val mesh = instance.spec.endpoint.mesh
                mesh?.host shouldBe "fd00::7"
            }
        }

        test("is ready once synced, unless the readiness of the service is down") {
            isReadyOf(isSynced = true, status = null) shouldBe true
            isReadyOf(isSynced = true, status = HealthStatus.Degraded) shouldBe true
            isReadyOf(isSynced = true, status = HealthStatus.Down) shouldBe false
            isReadyOf(isSynced = false, status = HealthStatus.Up) shouldBe false
        }
    }
})
