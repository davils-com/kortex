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

package com.davils.kortex.controlplane.internal.coordination

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.getOrNull
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.controlplane.fixture.withEtcdParts
import com.davils.kortex.controlplane.fixture.withParts
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.core.coordination.Leadership
import com.davils.kortex.fixture.etcd.CONFLICT
import com.davils.kvant.core.failure.EtcdFailure
import com.davils.kvant.core.failure.ServerError
import com.davils.kvant.core.failure.StatusCode
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private const val SPEC_TIMEOUT: Long = 60_000L
private const val ORDERS: String = "orders"
private const val LEASE: String = "kron.default"
private const val OTHER: String = "other"
private const val FIRST: String = "first"
private const val SECOND: String = "second"
private const val JOB: String = "job"
private const val GRANT: String = "grant"
private const val TXN: String = "txn"
private const val OTHER_JOB: String = "second-job"
private const val OTHER_SERVICE: String = "payments"
private const val RANGE: String = "range"
private const val VALUE: String = "value"
private const val LATER: Long = 100L

private val ttl: Duration = 10.seconds
private val patience: Duration = 20.seconds

private fun Outcome<Tenure, CoordinationFailure>.fence(): Fence =
    (checkNotNull(getOrNull()) { "Expected a tenure, got $this" } as Tenure.Held).fence

class CoordinatorTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("the leases") {
        test("are taken once, renewed by their holder, refused to others and released only by their fence") {
            withParts { parts, broken ->
                val coordinator = parts.coordinator
                val scope = Scope(service = ORDERS, lease = LEASE)
                val fence = coordinator.acquire(scope = scope, holder = FIRST, ttl = ttl).fence()
                coordinator.acquire(scope = scope, holder = FIRST, ttl = ttl).fence() shouldBe fence
                coordinator.acquire(scope = scope, holder = SECOND, ttl = ttl).getOrNull() shouldBe Tenure.Other
                val other = coordinator.acquire(
                    scope = Scope(service = ORDERS, lease = OTHER),
                    holder = SECOND,
                    ttl = ttl,
                )
                other.fence().token shouldBe fence.token + 1L
                coordinator.release(
                    scope = scope,
                    fence = Fence(fence.token + LATER),
                ) shouldBe Outcome.Failure(CoordinationFailure.Fenced)
                coordinator.release(scope = scope, fence = fence) shouldBe Outcome.Success(Unit)
                coordinator.release(scope = scope, fence = fence) shouldBe Outcome.Success(Unit)
                val next = coordinator.acquire(scope = scope, holder = SECOND, ttl = ttl).fence()
                (next.token > fence.token) shouldBe true
                broken.failing = setOf(GRANT)
                coordinator.acquire(
                    scope = Scope(service = ORDERS, lease = "third"),
                    holder = FIRST,
                    ttl = ttl,
                ) shouldBe
                    Outcome.Failure(CoordinationFailure.Unavailable)
                broken.failing = setOf(RANGE)
                coordinator.release(
                    scope = scope,
                    fence = next,
                ) shouldBe Outcome.Failure(CoordinationFailure.Unavailable)
                broken.failing = setOf("keepAlive")
                coordinator.acquire(
                    scope = scope,
                    holder = SECOND,
                    ttl = ttl,
                ) shouldBe Outcome.Failure(CoordinationFailure.Unavailable)
                broken.failing = emptySet()
            }
        }

        test("are refused when another holder took them first and released while etcd lost their lease") {
            withEtcdParts { parts, broken, etcd ->
                val coordinator = parts.coordinator
                broken.failing = setOf(CONFLICT)
                coordinator.acquire(scope = Scope(service = ORDERS, lease = LEASE), holder = FIRST, ttl = ttl) shouldBe
                    Outcome.Success(Tenure.Other)
                broken.failing = setOf(TXN)
                coordinator.acquire(scope = Scope(service = ORDERS, lease = LEASE), holder = FIRST, ttl = ttl) shouldBe
                    Outcome.Failure(CoordinationFailure.Unavailable)
                broken.failing = emptySet()
                val scope = Scope(service = ORDERS, lease = LEASE)
                val fence = coordinator.acquire(scope = scope, holder = FIRST, ttl = ttl).fence()
                broken.failing = setOf("revoke")
                coordinator.release(
                    scope = scope,
                    fence = fence,
                ) shouldBe Outcome.Failure(CoordinationFailure.Unavailable)
                broken.failing = emptySet()
                etcd.faults.fail(ServerError.NO_LEADER, method = "etcdserverpb.Lease/LeaseRevoke")
                coordinator.release(
                    scope = scope,
                    fence = fence,
                ) shouldBe Outcome.Failure(CoordinationFailure.Unavailable)
                etcd.faults.fail(ServerError.LEASE_NOT_FOUND, method = "etcdserverpb.Lease/LeaseRevoke")
                coordinator.release(scope = scope, fence = fence) shouldBe Outcome.Success(Unit)
                broken.failing = setOf(CONFLICT)
                coordinator.claim(scope = scope, fence = fence, key = "key", retention = 1.minutes) shouldBe
                    Outcome.Failure(CoordinationFailure.Fenced)
                coordinator.remove(scope = scope, fence = fence, key = JOB) shouldBe
                    Outcome.Failure(CoordinationFailure.Fenced)
                broken.failing = setOf(RANGE)
                coordinator.load(scope = scope, key = JOB) shouldBe Outcome.Failure(CoordinationFailure.Unavailable)
                broken.failing = emptySet()
            }
        }

        test("refuse a name, a holder or a time to live that breaks its rule") {
            withParts { parts, _ ->
                val coordinator = parts.coordinator
                val invalid = Outcome.Failure(CoordinationFailure.Invalid)
                coordinator.acquire(
                    scope = Scope(service = ORDERS, lease = "Bad"),
                    holder = FIRST,
                    ttl = ttl,
                ) shouldBe invalid
                coordinator.acquire(
                    scope = Scope(service = "Bad", lease = LEASE),
                    holder = FIRST,
                    ttl = ttl,
                ) shouldBe invalid
                coordinator.acquire(
                    scope = Scope(service = ORDERS, lease = LEASE),
                    holder = "with space",
                    ttl = ttl,
                ) shouldBe invalid
                coordinator.acquire(
                    scope = Scope(service = ORDERS, lease = LEASE),
                    holder = FIRST,
                    ttl = 1.seconds,
                ) shouldBe invalid
                coordinator.acquire(
                    scope = Scope(service = ORDERS, lease = LEASE),
                    holder = FIRST,
                    ttl = 6.minutes,
                ) shouldBe invalid
                val shortest = coordinator.acquire(
                    scope = Scope(service = ORDERS, lease = LEASE),
                    holder = FIRST,
                    ttl = 2.seconds,
                )
                shortest.getOrNull().shouldBeInstanceOf<Tenure.Held>()
                coordinator.release(scope = Scope(service = ORDERS, lease = "Bad"), fence = Fence(1L)) shouldBe invalid
            }
        }
    }

    context("a write that is cancelled before etcd answers") {
        test("leaves no lease behind, neither of a claim nor of a holder") {
            withParts { parts, broken ->
                val coordinator = parts.coordinator
                val scope = Scope(service = ORDERS, lease = LEASE)
                val fence = coordinator.acquire(scope = scope, holder = FIRST, ttl = ttl).fence()
                val held = parts.client.leases.leases()
                broken.hanging = setOf(TXN)
                val claimed = withTimeoutOrNull(LATER) {
                    coordinator.claim(scope = scope, fence = fence, key = JOB, retention = 30.days)
                }
                claimed shouldBe null
                val acquired = withTimeoutOrNull(LATER) {
                    coordinator.acquire(scope = Scope(service = ORDERS, lease = OTHER), holder = FIRST, ttl = ttl)
                }
                acquired shouldBe null
                broken.calls[GRANT] shouldBe held.size + 2
                parts.client.leases.leases() shouldBe held
            }
        }
    }

    context("the claims") {
        test("are taken once per key, only by the fence that holds the lease") {
            withParts { parts, broken ->
                val coordinator = parts.coordinator
                val scope = Scope(service = ORDERS, lease = LEASE)
                val fence = coordinator.acquire(scope = scope, holder = FIRST, ttl = ttl).fence()
                coordinator.claim(
                    scope = scope,
                    fence = fence,
                    key = "1700000000000",
                    retention = 1.minutes,
                ) shouldBe Outcome.Success(Claim.CLAIMED)
                coordinator.claim(
                    scope = scope,
                    fence = fence,
                    key = "1700000000000",
                    retention = 1.minutes,
                ) shouldBe Outcome.Success(Claim.TAKEN)
                coordinator.claim(
                    scope = scope,
                    fence = Fence(fence.token + 1L),
                    key = "1700000001000",
                    retention = 1.minutes,
                ) shouldBe
                    Outcome.Failure(CoordinationFailure.Fenced)
                coordinator.claim(
                    scope = scope,
                    fence = fence,
                    key = "Bad",
                    retention = 1.minutes,
                ) shouldBe Outcome.Failure(CoordinationFailure.Invalid)
                coordinator.claim(
                    scope = scope,
                    fence = fence,
                    key = "key",
                    retention = Duration.ZERO,
                ) shouldBe Outcome.Failure(CoordinationFailure.Invalid)
                coordinator.claim(scope = scope, fence = fence, key = "key", retention = 31.days) shouldBe
                    Outcome.Failure(CoordinationFailure.Invalid)
                broken.failing = setOf(TXN)
                coordinator.claim(
                    scope = scope,
                    fence = fence,
                    key = "key",
                    retention = 1.minutes,
                ) shouldBe Outcome.Failure(CoordinationFailure.Unavailable)
                broken.failing = setOf(GRANT)
                coordinator.claim(
                    scope = scope,
                    fence = fence,
                    key = "key",
                    retention = 1.minutes,
                ) shouldBe Outcome.Failure(CoordinationFailure.Unavailable)
                broken.failing = emptySet()
            }
        }

        test("are limited in number for every service, while those it has are still told as taken") {
            withParts { _, broken ->
                val coordinator = Coordinator(client = broken, maxClaims = 1)
                val scope = Scope(service = ORDERS, lease = LEASE)
                val fence = coordinator.acquire(scope = scope, holder = FIRST, ttl = ttl).fence()
                val claimed = listOf(JOB, JOB, OTHER_JOB).map { key ->
                    coordinator.claim(scope = scope, fence = fence, key = key, retention = 1.minutes)
                }
                val refused = Outcome.Failure(CoordinationFailure.Unavailable)
                claimed shouldBe listOf(Outcome.Success(Claim.CLAIMED), Outcome.Success(Claim.TAKEN), refused)
                val other = Scope(service = OTHER_SERVICE, lease = LEASE)
                val held = coordinator.acquire(scope = other, holder = FIRST, ttl = ttl).fence()
                coordinator.claim(scope = other, fence = held, key = JOB, retention = 1.minutes) shouldBe
                    Outcome.Success(Claim.CLAIMED)
            }
        }

        test("report a claim whose outcome is unknown") {
            withEtcdParts { parts, _, etcd ->
                val coordinator = parts.coordinator
                val scope = Scope(service = ORDERS, lease = LEASE)
                val fence = coordinator.acquire(scope = scope, holder = FIRST, ttl = ttl).fence()
                etcd.faults.corrupt(method = "etcdserverpb.KV/Txn")
                coordinator.claim(
                    scope = scope,
                    fence = fence,
                    key = "key",
                    retention = 1.minutes,
                ) shouldBe Outcome.Failure(CoordinationFailure.Indeterminate)
            }
        }
    }

    context("the records") {
        test("are read by anyone of the service and written and removed only by the fence that holds the lease") {
            withParts { parts, broken ->
                val coordinator = parts.coordinator
                val scope = Scope(service = ORDERS, lease = LEASE)
                val fence = coordinator.acquire(scope = scope, holder = FIRST, ttl = ttl).fence()
                val stale = Fence(fence.token + 1L)
                coordinator.load(scope = scope, key = JOB) shouldBe Outcome.Success(null)
                coordinator.save(
                    scope = scope,
                    fence = fence,
                    key = JOB,
                    value = "x".repeat(Coordinates.MAX_VALUE_LENGTH),
                ) shouldBe Outcome.Success(Unit)
                coordinator.load(
                    scope = scope,
                    key = JOB,
                ) shouldBe Outcome.Success("x".repeat(Coordinates.MAX_VALUE_LENGTH))
                coordinator.save(
                    scope = scope,
                    fence = fence,
                    key = JOB,
                    value = "x".repeat(Coordinates.MAX_VALUE_LENGTH + 1),
                ) shouldBe
                    Outcome.Failure(CoordinationFailure.Invalid)
                coordinator.save(
                    scope = scope,
                    fence = stale,
                    key = JOB,
                    value = "late",
                ) shouldBe Outcome.Failure(CoordinationFailure.Fenced)
                coordinator.remove(
                    scope = scope,
                    fence = stale,
                    key = JOB,
                ) shouldBe Outcome.Failure(CoordinationFailure.Fenced)
                coordinator.remove(scope = scope, fence = fence, key = JOB) shouldBe Outcome.Success(Unit)
                coordinator.load(scope = scope, key = JOB) shouldBe Outcome.Success(null)
                coordinator.load(scope = scope, key = "Bad") shouldBe Outcome.Failure(CoordinationFailure.Invalid)
                coordinator.remove(
                    scope = scope,
                    fence = fence,
                    key = "Bad",
                ) shouldBe Outcome.Failure(CoordinationFailure.Invalid)
                coordinator.load(
                    scope = Scope(service = ORDERS, lease = OTHER),
                    key = JOB,
                ) shouldBe Outcome.Success(null)
                coordinator.load(
                    scope = Scope(service = OTHER_SERVICE, lease = LEASE),
                    key = JOB,
                ) shouldBe Outcome.Success(null)
                broken.failing = setOf(RANGE)
                coordinator.load(scope = scope, key = JOB) shouldBe Outcome.Failure(CoordinationFailure.Unavailable)
                broken.failing = setOf(TXN)
                coordinator.save(
                    scope = scope,
                    fence = fence,
                    key = JOB,
                    value = VALUE,
                ) shouldBe Outcome.Failure(CoordinationFailure.Unavailable)
                broken.failing = emptySet()
            }
        }

        test("are limited in number for every service, while those it has can still be written") {
            withParts { _, broken ->
                val coordinator = Coordinator(client = broken, maxRecords = 1)
                val scope = Scope(service = ORDERS, lease = LEASE)
                val fence = coordinator.acquire(scope = scope, holder = FIRST, ttl = ttl).fence()
                val written = listOf(JOB to FIRST, JOB to SECOND, OTHER_JOB to FIRST).map { (key, value) ->
                    coordinator.save(scope = scope, fence = fence, key = key, value = value)
                }
                val refused = Outcome.Failure(CoordinationFailure.Invalid)
                written shouldBe listOf(Outcome.Success(Unit), Outcome.Success(Unit), refused)
                coordinator.load(scope = scope, key = OTHER_JOB) shouldBe Outcome.Success(null)
                val other = Scope(service = OTHER_SERVICE, lease = LEASE)
                val held = coordinator.acquire(scope = other, holder = FIRST, ttl = ttl).fence()
                coordinator.save(scope = other, fence = held, key = JOB, value = FIRST) shouldBe Outcome.Success(Unit)
            }
        }

        test("name the failures of etcd") {
            val code = StatusCode.entries.first()
            coordinationFailureOf(EtcdFailure.Server(ServerError.NO_SPACE, code)) shouldBe
                CoordinationFailure.Unavailable
            coordinationFailureOf(
                EtcdFailure.Server(ServerError.NO_LEADER, code),
            ) shouldBe CoordinationFailure.Unavailable
            coordinationFailureOf(EtcdFailure.Server(ServerError.REQUEST_TOO_LARGE, code)) shouldBe
                CoordinationFailure.Invalid
            coordinationFailureOf(EtcdFailure.Refused(ViolationCode.DUPLICATE)) shouldBe CoordinationFailure.Invalid
            coordinationFailureOf(EtcdFailure.OutcomeUnknown(code)) shouldBe CoordinationFailure.Indeterminate
            coordinationFailureOf(EtcdFailure.Malformed) shouldBe CoordinationFailure.Indeterminate
            coordinationFailureOf(EtcdFailure.Unreachable) shouldBe CoordinationFailure.Unavailable
            coordinationFailureOf(EtcdFailure.Closed) shouldBe CoordinationFailure.Unavailable
            coordinationFailureOf(EtcdFailure.Compacted(1L)) shouldBe CoordinationFailure.Unavailable
            coordinationFailureOf(EtcdFailure.Transport(code)) shouldBe CoordinationFailure.Unavailable
            coordinationFailureOf(EtcdFailure.DeadlineExceeded) shouldBe CoordinationFailure.Unavailable
        }
    }

    context("the coordination of the own service") {
        test("elects one holder, hands the lease on when the leader stops and refuses an invalid campaign") {
            withParts { parts, _ ->
                val local = LocalCoordination(parts.coordinator, service = ORDERS, timeSource = TimeSource.Monotonic)
                local.toString() shouldBe "LocalCoordination(orders)"
                shouldThrow<IllegalArgumentException> { local.campaign(lease = LEASE, holder = FIRST, ttl = 1.seconds) }
                coroutineScope {
                    val leading = local.campaign(lease = LEASE, holder = FIRST, ttl = 2.seconds)
                    val first = leading.take(2).toList()
                    first.last().shouldBeInstanceOf<Leadership.Leading>()
                    val second = async {
                        withTimeout(patience) {
                            val waiting = local.campaign(lease = LEASE, holder = SECOND, ttl = 2.seconds)
                            waiting.first { found -> found is Leadership.Leading }
                        }
                    }
                    second.await().shouldBeInstanceOf<Leadership.Leading>()
                }
                val again = local.campaign(lease = LEASE, holder = FIRST, ttl = 2.seconds)
                val firstOfAgain = again.take(1).toList()
                firstOfAgain shouldBe listOf(Leadership.Following)
                val jobs = parts.coordinator.acquire(
                    scope = Scope(service = ORDERS, lease = "jobs"),
                    holder = FIRST,
                    ttl = ttl,
                )
                val held = jobs.fence()
                local.claim(
                    lease = "jobs",
                    fence = held,
                    key = "key",
                    retention = 1.minutes,
                ) shouldBe Outcome.Success(Claim.CLAIMED)
                local.save(lease = "jobs", fence = held, key = "key", value = VALUE) shouldBe Outcome.Success(Unit)
                local.load(lease = "jobs", key = "key") shouldBe Outcome.Success(VALUE)
                local.remove(lease = "jobs", fence = held, key = "key") shouldBe Outcome.Success(Unit)
                acquisitionOf(Outcome.Failure(CoordinationFailure.Unavailable)).toString() shouldBe "Failed"
                acquisitionOf(Outcome.Success(Tenure.Other)).toString() shouldBe "Refused"
            }
        }
    }
})
