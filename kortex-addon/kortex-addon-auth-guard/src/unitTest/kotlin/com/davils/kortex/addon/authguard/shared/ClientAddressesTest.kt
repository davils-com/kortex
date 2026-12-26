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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.addon.authguard.shared

import com.davils.konnect.internetprotocol.address.IpAddress
import com.davils.konnect.internetprotocol.network.IpNetwork
import com.davils.kore.core.annotation.DavilsInternal
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val PROXY: String = "10.0.0.1"
private const val USER: String = "192.0.2.7"
private const val FORGED: String = "198.51.100.1"
private val addresses: ClientAddresses =
    ClientAddresses(listOf("10.0.0.0/8", "2001:db8::/32").mapNotNull(IpNetwork::parseOrNull))

private fun of(peer: String?, vararg forwarded: String): String? =
    addresses.of(peer?.let(IpAddress::parseOrNull), forwarded.toList())?.let { found -> "$found" }

class ClientAddressesTest : FunSpec({
    context("the address of a caller") {
        test("is the one of the connection, unless a load balancer says more") {
            of(peer = null) shouldBe null
            of(USER) shouldBe USER
            of(USER, FORGED) shouldBe USER
            of(PROXY, USER) shouldBe USER
            of("::ffff:$PROXY", USER) shouldBe USER
            of("2001:db8::1", "$FORGED, $USER", PROXY) shouldBe USER
        }

        test("stays the last one known when the rest cannot be read or is a load balancer too") {
            of(PROXY) shouldBe PROXY
            of(PROXY, "unknown") shouldBe PROXY
            of(PROXY, "$USER, unknown, 10.0.0.2") shouldBe "10.0.0.2"
        }
    }
})
