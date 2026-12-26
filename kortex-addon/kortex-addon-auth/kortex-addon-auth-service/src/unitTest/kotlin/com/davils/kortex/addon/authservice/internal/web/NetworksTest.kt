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

package com.davils.kortex.addon.authservice.internal.web

import com.davils.konnect.internetprotocol.address.IpAddress
import com.davils.konnect.internetprotocol.network.IpNetwork
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val PROXY: String = "10.0.0.1"
private const val USER: String = "198.51.100.7"
private const val FORGED: String = "192.0.2.1"

private fun seen(peer: String?, vararg forwarded: String): String {
    val networks = Networks(listOf("10.0.0.0/8", "2001:db8:ffff::/48").map(IpNetwork::parse))
    return networks.of(peer?.let(IpAddress::parse), forwarded.toList())
}

class NetworksTest : FunSpec({
    context("the network of a user") {
        test("is the address of the peer, and a whole site for IPv6") {
            seen(USER) shouldBe USER
            seen("::ffff:$USER") shouldBe USER
            seen("2001:db8:1:2:3:4:5:6") shouldBe "2001:db8:1:2::/64"
            seen(null) shouldBe "unknown"
        }

        test("is what a proxy says, and never what the user says") {
            seen(PROXY, USER) shouldBe USER
            seen(PROXY, "$FORGED, $USER") shouldBe USER
            seen(PROXY, FORGED, USER) shouldBe USER
            seen(PROXY, "$FORGED, $USER, 10.9.9.9") shouldBe USER
            seen("2001:db8:ffff::1", USER) shouldBe USER
            seen(USER, FORGED) shouldBe USER
        }

        test("is the last proxy when nothing further can be read") {
            seen(PROXY) shouldBe PROXY
            seen(PROXY, "$USER, nonsense") shouldBe PROXY
            seen(PROXY, "10.0.0.2") shouldBe "10.0.0.2"
        }
    }
})
