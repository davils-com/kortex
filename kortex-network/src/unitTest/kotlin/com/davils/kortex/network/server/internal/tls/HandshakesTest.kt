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

package com.davils.kortex.network.server.internal.tls

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.net.InetSocketAddress

private const val FIRST: String = "192.0.2.1"
private const val SECOND: String = "192.0.2.2"
private const val PORT: Int = 40_000

private fun peer(address: String): InetSocketAddress = InetSocketAddress(address, PORT)

class HandshakesTest : FunSpec({
    context("the handshakes of a listener") {
        test("leave room for other sources when one takes its half") {
            val handshakes = Handshakes(limit = 4)
            repeat(times = 2) { handshakes.take(peer(FIRST)) shouldBe null }
            handshakes.take(peer(FIRST)) shouldBe HandshakeRefusal.Source
            handshakes.running shouldBe 2
            handshakes.take(peer(SECOND)) shouldBe null
            handshakes.release(peer(FIRST))
            handshakes.take(peer(FIRST)) shouldBe null
        }

        test("end at the limit of all sources") {
            val handshakes = Handshakes(limit = 2)
            handshakes.take(peer(FIRST)) shouldBe null
            handshakes.take(peer(SECOND)) shouldBe null
            handshakes.take(peer("192.0.2.3")) shouldBe HandshakeRefusal.Limit
            handshakes.running shouldBe 2
            handshakes.release(peer(SECOND))
            handshakes.take(peer("192.0.2.3")) shouldBe null
        }

        test("count the addresses of one IPv6 network as one source") {
            val handshakes = Handshakes(limit = 2)
            handshakes.take(peer("2001:db8::1")) shouldBe null
            handshakes.take(peer("2001:db8::2")) shouldBe HandshakeRefusal.Source
            handshakes.take(peer("2001:db8:0:1::1")) shouldBe null
        }

        test("count every peer without an address as one source") {
            val handshakes = Handshakes(limit = 2)
            handshakes.take(InetSocketAddress.createUnresolved("peer", PORT)) shouldBe null
            handshakes.take(null) shouldBe HandshakeRefusal.Source
            handshakes.take(peer(FIRST)) shouldBe null
        }
    }
})
