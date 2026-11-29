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

package com.davils.kortex.client.internal

import com.davils.konnect.ipc.core.address.IpcAddress
import com.davils.konnect.ipc.core.address.IpcName
import com.davils.kortex.client.ClientsBuilder
import com.davils.kortex.client.Discovery
import com.davils.kortex.client.Endpoint
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe

private const val PAYMENTS: String = "payments"

private val staticAddress: IpcAddress = IpcAddress.Named(IpcName("payments-static"))
private val static: Endpoint = Endpoint.Ipc(staticAddress)
private val found: Endpoint = Endpoint.Ipc(IpcAddress.Named(IpcName("payments-found")))

private fun resolutionOf(discovery: Discovery?): Resolution {
    val builder = ClientsBuilder()
    builder.discovery = discovery
    builder.target(PAYMENTS) { ipc(staticAddress) }
    return Resolution(builder.build().targets, discovery)
}

class ResolutionTest : FunSpec({
    context("the endpoints of a service") {
        test("are the static ones without a discovery") {
            val resolution = resolutionOf(null)
            resolution.endpoints(PAYMENTS) shouldBe listOf(static)
            resolution.endpoints("ledger").shouldBeEmpty()
        }

        test("are those of the discovery when it names any") {
            resolutionOf(Discovery { listOf(found) }).endpoints(PAYMENTS) shouldBe listOf(found)
        }

        test("fall back to the static ones when the discovery names none or fails") {
            resolutionOf(Discovery { emptyList() }).endpoints(PAYMENTS) shouldBe listOf(static)
            resolutionOf(Discovery { error("The discovery is down") }).endpoints(PAYMENTS) shouldBe listOf(static)
        }
    }
})
