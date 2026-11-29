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

import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.store.LeaseId
import com.davils.kortex.store.StoreFailure
import com.davils.kortex.store.put
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration.Companion.milliseconds

private const val CHANGES: Int = 2
private const val LARGE: Int = 1_048_577
private const val SPEC_TIMEOUT: Long = 60_000L

private val settle = 200.milliseconds

class ResourcesTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("the resources of a kind") {
        test("are created once, replaced only at their version, deleted once and watched as they change") {
            withParts { parts, _ ->
                val instances = parts.instances
                val written = checkNotNull(instances.put(instanceOf(FIRST)).getOrNull())
                instances.put(instanceOf(FIRST)).failureOrNull() shouldBe ControlPlaneFailure.Conflict
                instances.put(instanceOf(FIRST, version = 1L)).failureOrNull() shouldBe ControlPlaneFailure.Conflict
                val replaced = checkNotNull(instances.put(written).getOrNull())
                instances.get(FIRST).getOrNull()?.resource shouldBe replaced
                instances.get(SECOND).failureOrNull() shouldBe ControlPlaneFailure.Missing
                instances.delete(SECOND, null).failureOrNull() shouldBe ControlPlaneFailure.Missing
                val plain = instanceOf(SECOND)
                val large = plain.copy(metadata = plain.metadata.copy(labels = mapOf("a" to "x".repeat(LARGE))))
                instances.put(large).failureOrNull() shouldBe ControlPlaneFailure.Invalid
                parts.client.put(Kinds.instances.keyOf("broken"), "not json".encodeToByteString())
                val listed = checkNotNull(instances.list().getOrNull())
                listed.items.size shouldBe 1
                instances.get("broken").failureOrNull() shouldBe ControlPlaneFailure.Missing
                val history = instances.watch(0L)
                val changes = history.take(CHANGES).toList()
                changes.first().shouldBeInstanceOf<Change.Put<*>>()
                instances.delete(FIRST, null).getOrNull() shouldBe Unit
                val coming = instances.watch(null)
                val later = async { coming.take(1).toList() }
                delay(settle)
                instances.put(instanceOf(SECOND))
                val arrived = later.await()
                arrived.single().shouldBeInstanceOf<Change.Put<*>>()
            }
        }

        test("answer that they cannot act while the store fails") {
            withParts { parts, broken ->
                val instances = parts.instances
                instances.put(instanceOf(FIRST))
                broken.failing = setOf("txn")
                instances.put(instanceOf(SECOND)).failureOrNull() shouldBe ControlPlaneFailure.Unavailable
                instances.delete(FIRST, null).failureOrNull() shouldBe ControlPlaneFailure.Unavailable
                broken.failing = setOf("range")
                instances.delete(FIRST, null).failureOrNull() shouldBe ControlPlaneFailure.Unavailable
            }
        }

        test("name the failures of the store") {
            failureOf(StoreFailure.QuotaExceeded(used = 1L, quota = 1L)) shouldBe ControlPlaneFailure.Invalid
            failureOf(StoreFailure.TooLarge(1L)) shouldBe ControlPlaneFailure.Invalid
            failureOf(StoreFailure.LeaseNotFound(LeaseId(1L))) shouldBe ControlPlaneFailure.Missing
            failureOf(StoreFailure.Unavailable) shouldBe ControlPlaneFailure.Unavailable
        }
    }
})
