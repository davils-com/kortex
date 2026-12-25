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

package com.davils.kortex.controlplane.internal.registry

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.fixture.roleOf
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.controlplane.internal.api.Parts
import com.davils.kortex.network.api.controlplane.model.ControlPlaneKind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRole
import com.davils.kortex.network.api.controlplane.model.ControlPlaneVerb
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.kv.KeyValueStore
import com.davils.kvant.core.txn.TxnBuilder
import com.davils.kvant.core.txn.TxnResult
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.io.bytestring.ByteString
import kotlinx.io.bytestring.encodeToByteString

private const val ATTEMPTS: Int = 4

private val guard: ByteString = "/kortex/control-plane/guards/${Kinds.roles.name.value}".encodeToByteString()

private fun named(name: String): ControlPlaneRole = roleOf(name, ControlPlaneKind.ROLES, ControlPlaneVerb.GET)

private fun racing(inner: EtcdClient, races: Int): EtcdClient = object : EtcdClient by inner {
    private var left: Int = races

    override val kv: KeyValueStore = object : KeyValueStore by inner.kv {
        override suspend fun txn(configure: TxnBuilder.() -> Unit): TxnResult {
            if (left > 0) inner.kv.put(key = guard, value = guard)
            left -= 1
            return inner.kv.txn(configure)
        }
    }
}

private fun exclusiveOf(parts: Parts, races: Int = 0, isClashing: Boolean = false): Exclusive<ControlPlaneRole> {
    val client = racing(inner = parts.client, races = races)
    val resources = Resources(client, Kinds.roles)
    return Exclusive(client = client, kind = Kinds.roles, resources = resources) { _, _ -> isClashing }
}

class ExclusiveTest : FunSpec({
    context("a resource that must not clash with another one") {
        test("is written although others wrote meanwhile, and given up once that happened too often") {
            withParts { parts, _ ->
                val written = exclusiveOf(parts, races = ATTEMPTS - 1).put(named(FIRST))
                val stored = parts.roles.get(FIRST).getOrNull()
                stored?.resource shouldBe written.getOrNull()
                val given = exclusiveOf(parts, races = ATTEMPTS).put(named(SECOND))
                given shouldBe Outcome.Failure(ControlPlaneFailure.Unavailable)
                parts.roles.get(SECOND) shouldBe Outcome.Failure(ControlPlaneFailure.Missing)
            }
        }

        test("is refused when it clashes, and unavailable while etcd cannot tell") {
            withParts { parts, broken ->
                val clashing = exclusiveOf(parts, isClashing = true)
                val first = clashing.put(named(FIRST)).getOrNull()
                first?.run { metadata.name } shouldBe FIRST
                clashing.put(named(SECOND)) shouldBe Outcome.Failure(ControlPlaneFailure.Conflict)
                broken.failing = setOf("range")
                exclusiveOf(parts).put(named(SECOND)) shouldBe Outcome.Failure(ControlPlaneFailure.Unavailable)
            }
        }
    }
})
