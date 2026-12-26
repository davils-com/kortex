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

package com.davils.kortex.network.enrollment

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.pki.meshClient
import com.davils.kortex.fixture.pki.meshServer
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

private const val NAME: String = "orders"
private const val PEER: String = "billing"

class MeshHandshakeTest : FunSpec({
    context("a handshake within the process") {
        test("succeeds between two services that trust the same authority") {
            val pki = TestPki.create()
            val client = pki.meshClient(service = NAME, peer = PEER)
            MeshHandshake.succeeds(client = client, server = pki.meshServer(PEER)) shouldBe true
        }

        test("fails when one side trusts another authority") {
            val pki = TestPki.create()
            val foreign = TestPki.create()
            val client = pki.meshClient(service = NAME, peer = PEER)
            MeshHandshake.succeeds(client = client, server = foreign.meshServer(PEER)) shouldBe false
        }
    }
})
