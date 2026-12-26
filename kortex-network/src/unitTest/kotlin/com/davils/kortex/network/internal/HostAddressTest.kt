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

package com.davils.kortex.network.internal

import com.davils.konnect.core.port.Port
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.string
import io.kotest.property.checkAll

private const val SHARED: Int = 9_443
private const val LITERAL: String = "fd00::7"

private fun shown(text: String): String? {
    val address = HostAddress.parseOrNull(text) ?: return null
    return "${address.authority} ${address.port(Port(SHARED)).value}"
}

class HostAddressTest : FunSpec({
    context("the address of a host") {
        test("takes the shared port unless it names its own") {
            shown("control-plane-1") shouldBe "control-plane-1 $SHARED"
            shown("control_plane.internal:19443") shouldBe "control_plane.internal 19443"
            shown("127.0.0.1:1") shouldBe "127.0.0.1 1"
            shown("127.0.0.1:65535") shouldBe "127.0.0.1 65535"
        }

        test("puts a literal of the sixth version of the protocol into brackets") {
            shown(LITERAL) shouldBe "[$LITERAL] $SHARED"
            shown("[$LITERAL]") shouldBe "[$LITERAL] $SHARED"
            shown("[$LITERAL]:9444") shouldBe "[$LITERAL] 9444"
            HostAddress.parseOrNull("[$LITERAL]:9444")?.host shouldBe LITERAL
        }

        test("writes a literal of the sixth version in its short form") {
            shown("[fd00:0:0:0:0:0:0:7]:9444") shouldBe "[fd00::7] 9444"
            shown("FE80:0::1%eth0") shouldBe "[fe80::1%eth0] $SHARED"
        }

        test("refuses what names no host or no port") {
            val refused = listOf(
                "",
                " ",
                ":9443",
                "host:",
                "host:0",
                "host:65536",
                "host:+1",
                "host:99999999999",
                "host:port",
                "host/path",
                "user@host",
                "host name",
                "[]",
                "[$LITERAL",
                "[$LITERAL]9443",
                "[$LITERAL]:0",
                "[host/]",
                "[host]",
                "[10.0.0.7]",
                "[10.0.0.7]:9443",
                "[]:9443",
                "1:2:3",
                "fd00::7%",
                "h".repeat(254),
            )
            refused.filter { text -> HostAddress.parseOrNull(text) != null } shouldBe emptyList()
        }

        test("is a host only without a port") {
            val hosts = listOf("control-plane-1", "10.0.0.7", LITERAL, "[$LITERAL]", "fe80::1%eth0")
            hosts.filterNot(HostAddress::isHost) shouldBe emptyList()
            val refused = listOf(
                "",
                "127.0.0.1:46185",
                "127.0.0.1:46185/ledger/entries/7#",
                "ledger/entries",
                "ledger?page=1",
                "ledger#",
                "user@ledger",
                "ledger ",
                "[$LITERAL]:9443",
            )
            refused.filter(HostAddress::isHost) shouldBe emptyList()
        }

        test("never hands out a host that leaves its place in an address") {
            checkAll(Arb.string()) { text ->
                val host = HostAddress.parseOrNull(text)?.host.orEmpty()
                host.none { char -> char.isWhitespace() || char in "/@?#[]\\" } shouldBe true
            }
        }
    }
})
