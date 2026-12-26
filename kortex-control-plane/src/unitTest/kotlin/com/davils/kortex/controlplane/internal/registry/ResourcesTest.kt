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
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.fixture.FIRST
import com.davils.kortex.controlplane.fixture.SECOND
import com.davils.kortex.controlplane.fixture.instanceOf
import com.davils.kortex.controlplane.fixture.withEtcdParts
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.controlplane.internal.rollout.startOf
import com.davils.kortex.network.api.controlplane.model.ControlPlaneMetadata
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRollout
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutAnalysisResult
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutAnalysisResultVerdict
import com.davils.kortex.network.api.controlplane.model.ControlPlaneRolloutStep
import com.davils.kvant.core.failure.EtcdFailure
import com.davils.kvant.core.failure.ServerError
import com.davils.kvant.core.failure.StatusCode
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeout
import kotlinx.io.bytestring.encodeToByteString
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val CHANGES: Int = 2
private const val INSTANCE_PAGE: Int = 128
private const val PAGE: Int = 8
private const val VALUE: String = "value"
private const val LARGE: Int = 1_048_577
private const val SPEC_TIMEOUT: Long = 60_000L

private val settle = 200.milliseconds
private val patience = 20.seconds

class ResourcesTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("the resources of a kind") {
        test("are created once, replaced only at their version, deleted once and watched as they change") {
            withParts { parts, broken ->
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
                parts.client.kv.put(key = Kinds.instances.keyOf("broken"), value = "not json".encodeToByteString())
                val listed = checkNotNull(instances.list().getOrNull())
                listed.items.size shouldBe 1
                instances.get("broken").failureOrNull() shouldBe ControlPlaneFailure.Unreadable
                val history = instances.watch(0L)
                val changes = history.take(CHANGES).toList()
                changes.first().shouldBeInstanceOf<Change.Put<*>>()
                instances.delete(FIRST, null).getOrNull() shouldBe Unit
                broken.isWatchCrashing = true
                shouldThrow<IllegalStateException> { instances.watch(null).first() }
                broken.isWatchCrashing = false
                val listedAt = checkNotNull(instances.list().getOrNull()).revision
                val fromList = async { instances.watch(listedAt).first() }
                instances.put(instanceOf(SECOND))
                fromList.await().shouldBeInstanceOf<Change.Put<*>>()
                val coming = async { instances.watch(null).first() }
                val arrived = withTimeout(patience) {
                    val numbers = generateSequence(1) { number -> number + 1 }
                    numbers.takeWhile { !coming.isCompleted }.forEach { written ->
                        instances.put(instanceOf("later-$written"))
                        delay(settle)
                    }
                    coming.await()
                }
                arrived.shouldBeInstanceOf<Change.Put<*>>()
            }
        }

        test("refuse a label whose key is too long and an instance that is too large, and take both at the limit") {
            withParts { parts, _ ->
                val labelled = { name: String, labels: Map<String, String> ->
                    val plain = instanceOf(name)
                    plain.copy(metadata = plain.metadata.copy(labels = labels))
                }
                val longest = "k".repeat(RegistryLimits.MAX_LABEL_KEY)
                val written = parts.instances.put(labelled(FIRST, mapOf(longest to VALUE)))
                written.failureOrNull() shouldBe null
                val refused = parts.instances.put(labelled(SECOND, mapOf(longest + "k" to VALUE)))
                refused.failureOrNull() shouldBe ControlPlaneFailure.Invalid
                val filled = labelled(SECOND, mapOf(VALUE to ""))
                val room = RegistryLimits.MAX_INSTANCE_BYTES - Kinds.instances.encoded(filled).size
                val large = parts.instances.put(labelled(SECOND, mapOf(VALUE to "x".repeat(room + 1))))
                large.failureOrNull() shouldBe ControlPlaneFailure.Invalid
                val largest = parts.instances.put(labelled(SECOND, mapOf(VALUE to "x".repeat(room))))
                largest.failureOrNull() shouldBe null
            }
        }

        test("are read in pages no answer of etcd is too small for") {
            val kinds = listOf(Kinds.instances, Kinds.endpointSlices, Kinds.roles, Kinds.configs, Kinds.trustBundles)
            kinds.map { kind -> kind.pageSize } shouldBe listOf(INSTANCE_PAGE, PAGE, PAGE, PAGE, PAGE)
            INSTANCE_PAGE * RegistryLimits.MAX_INSTANCE_BYTES shouldBe RegistryLimits.MAX_PAGE_BYTES
            PAGE * RegistryLimits.MAX_VALUE_BYTES shouldBe RegistryLimits.MAX_PAGE_BYTES
        }

        test("list at most their bound and refuse a list one past it") {
            withParts { parts, _ ->
                parts.instances.put(instanceOf(FIRST))
                parts.instances.put(instanceOf(SECOND))
                val atBound = Resources(parts.client, Kinds.instances, maxListed = 2)
                checkNotNull(atBound.list().getOrNull()).items.size shouldBe 2
                val pastBound = Resources(parts.client, Kinds.instances, maxListed = 1)
                pastBound.list().failureOrNull() shouldBe ControlPlaneFailure.Unavailable
            }
        }

        test("are deleted at the version a caller names only while they still have it") {
            withParts { parts, _ ->
                val first = checkNotNull(parts.instances.put(instanceOf(FIRST)).getOrNull())
                val second = checkNotNull(parts.instances.put(first).getOrNull())
                parts.instances.delete(name = FIRST, version = first.metadata.resourceVersion) shouldBe
                    Outcome.Failure(ControlPlaneFailure.Conflict)
                parts.instances.delete(name = FIRST, version = second.metadata.resourceVersion) shouldBe
                    Outcome.Success(Unit)
                parts.instances.get(FIRST) shouldBe Outcome.Failure(ControlPlaneFailure.Missing)
            }
        }

        test("report a write whose outcome is unknown and never send it twice") {
            withEtcdParts { parts, _, etcd ->
                val before = etcd.revision
                etcd.faults.corrupt(method = "etcdserverpb.KV/Txn")
                parts.instances.put(instanceOf(FIRST)).failureOrNull() shouldBe ControlPlaneFailure.Indeterminate
                (etcd.revision - before <= 1L) shouldBe true
            }
        }

        test("answer that they cannot act while etcd fails") {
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

        test("refuse a resource that cannot be written as JSON as invalid") {
            withParts { parts, _ ->
                val result = ControlPlaneRolloutAnalysisResult(
                    at = 1L,
                    verdict = ControlPlaneRolloutAnalysisResultVerdict.HELD,
                    canaryRequests = 1L,
                    canaryErrors = 0L,
                    stableRequests = 1L,
                    stableErrors = 0L,
                    canaryLatency = Double.POSITIVE_INFINITY,
                )
                val rollout = ControlPlaneRollout(
                    metadata = ControlPlaneMetadata(name = FIRST),
                    service = FIRST,
                    canary = "2.0.0",
                    steps = listOf(ControlPlaneRolloutStep(weight = 1)),
                )
                val status = startOf(rollout).copy(analyses = listOf(result))
                parts.rollouts.put(rollout.copy(status = status)).failureOrNull() shouldBe ControlPlaneFailure.Invalid
            }
        }

        test("name the failures of etcd") {
            val code = StatusCode.entries.first()
            failureOf(EtcdFailure.Server(ServerError.NO_SPACE, code)) shouldBe ControlPlaneFailure.Unavailable
            failureOf(EtcdFailure.Server(ServerError.REQUEST_TOO_LARGE, code)) shouldBe ControlPlaneFailure.Invalid
            failureOf(EtcdFailure.Server(ServerError.LEASE_NOT_FOUND, code)) shouldBe ControlPlaneFailure.Missing
            failureOf(EtcdFailure.Server(ServerError.NO_LEADER, code)) shouldBe ControlPlaneFailure.Unavailable
            failureOf(EtcdFailure.Refused(ViolationCode.DUPLICATE)) shouldBe ControlPlaneFailure.Invalid
            failureOf(EtcdFailure.OutcomeUnknown(code)) shouldBe ControlPlaneFailure.Indeterminate
            failureOf(EtcdFailure.Malformed) shouldBe ControlPlaneFailure.Indeterminate
            failureOf(EtcdFailure.Compacted(1L)) shouldBe ControlPlaneFailure.Unavailable
            failureOf(EtcdFailure.Transport(code)) shouldBe ControlPlaneFailure.Unavailable
            failureOf(EtcdFailure.Unreachable) shouldBe ControlPlaneFailure.Unavailable
            failureOf(EtcdFailure.DeadlineExceeded) shouldBe ControlPlaneFailure.Unavailable
            failureOf(EtcdFailure.Closed) shouldBe ControlPlaneFailure.Unavailable
        }
    }
})
