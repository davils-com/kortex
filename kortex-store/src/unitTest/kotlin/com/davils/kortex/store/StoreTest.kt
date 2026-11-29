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

package com.davils.kortex.store

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.store.fixture.bytesOf
import com.davils.kortex.store.fixture.keyOf
import com.davils.kortex.store.fixture.value
import com.davils.kortex.testing.withTestService
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.yield
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

private const val ORDERS: String = "spiffe://kortex.test/service/orders"
private const val TOO_LONG: Int = 2_049
private const val OVER_LIMITS: Int = 5
private const val FIRST_GRANT: String = "access.grants[0]"

private fun refusalsOf(configure: StoreBuilder.() -> Unit): List<Pair<String, ViolationCode>> {
    val builder = StoreBuilder()
    builder.configure()
    return builder.validate().errors.map { violation -> violation.path.toString() to violation.code }
}

class StoreTest : FunSpec({
    context("the defaults") {
        test("keep 64 MiB, ten thousand revisions and lock out every peer") {
            val configuration = StoreBuilder().build()
            configuration.quotaBytes shouldBe StoreBuilder.DEFAULT_QUOTA_BYTES
            configuration.retention shouldBe StoreBuilder.DEFAULT_RETENTION
            configuration.maxLeases shouldBe StoreBuilder.DEFAULT_LEASES
            configuration.maxWatchers shouldBe StoreBuilder.DEFAULT_WATCHERS
            configuration.watchBuffer shouldBe StoreBuilder.DEFAULT_WATCH_BUFFER
            configuration.leaseCheck shouldBe StoreBuilder.DEFAULT_LEASE_CHECK
            configuration.access.grants shouldBe emptyList()
            configuration.toString() shouldContain "Access(0 grants)"
        }
    }

    context("a description") {
        test("refuses every number out of its range") {
            refusalsOf {
                quotaBytes = StoreBuilder.MIN_QUOTA_BYTES - 1
                retention = 0L
                maxLeases = 0
                maxWatchers = StoreBuilder.MAX_WATCHERS + 1
                watchBuffer = 0
                leaseCheck = 1.milliseconds
            } shouldContainExactlyInAnyOrder listOf(
                "quotaBytes" to ViolationCodes.OUT_OF_RANGE,
                "retention" to ViolationCodes.OUT_OF_RANGE,
                "maxLeases" to ViolationCodes.OUT_OF_RANGE,
                "maxWatchers" to ViolationCodes.OUT_OF_RANGE,
                "watchBuffer" to ViolationCodes.OUT_OF_RANGE,
                "leaseCheck" to ViolationCodes.OUT_OF_RANGE,
            )
            refusalsOf {
                quotaBytes = StoreBuilder.MAX_QUOTA_BYTES + 1
                retention = StoreBuilder.MAX_RETENTION + 1
                maxLeases = StoreBuilder.MAX_LEASES + 1
                watchBuffer = StoreBuilder.MAX_WATCH_BUFFER + 1
                leaseCheck = StoreBuilder.MAX_LEASE_CHECK + 1.milliseconds
            }.size shouldBe OVER_LIMITS
            refusalsOf {
                quotaBytes = StoreBuilder.MAX_QUOTA_BYTES
                retention = StoreBuilder.MAX_RETENTION
                maxLeases = StoreBuilder.MAX_LEASES
                maxWatchers = StoreBuilder.MAX_WATCHERS
                watchBuffer = StoreBuilder.MAX_WATCH_BUFFER
                leaseCheck = StoreBuilder.MIN_LEASE_CHECK
            } shouldBe emptyList()
        }

        test("keeps a replicated store within one snapshot of Raft and its wait for a leader within its range") {
            refusalsOf {
                isReplicated = true
                quotaBytes = StoreBuilder.MAX_REPLICATED_QUOTA_BYTES
                leaderWait = StoreBuilder.MAX_LEADER_WAIT
            } shouldBe emptyList()
            refusalsOf {
                isReplicated = true
                quotaBytes = StoreBuilder.MAX_REPLICATED_QUOTA_BYTES + 1L
            } shouldBe listOf("quotaBytes" to ViolationCodes.OUT_OF_RANGE)
            refusalsOf { leaderWait = StoreBuilder.MAX_LEADER_WAIT + 1.milliseconds }.size shouldBe 1
            refusalsOf { leaderWait = (-1).milliseconds }.size shouldBe 1
            val replicated = StoreBuilder()
            replicated.isReplicated = true
            val configuration = replicated.build()
            listOf(
                configuration.isReplicated,
                configuration.leaderWait,
            ) shouldBe listOf(true, StoreBuilder.DEFAULT_LEADER_WAIT)
            configuration.toString() shouldContain "replicated=true"
        }

        test("refuses a grant without a grantee or a permission, and too many grants") {
            refusalsOf { access { allow(" ") { read(KeyRange.All) } } } shouldBe
                listOf(FIRST_GRANT to ViolationCodes.INVALID_GRANTEE)
            refusalsOf { access { allowRole("r".repeat(TOO_LONG)) { write(KeyRange.All) } } } shouldBe
                listOf(FIRST_GRANT to ViolationCodes.INVALID_GRANTEE)
            refusalsOf {
                access {
                    allow(
                        ORDERS,
                    ) { }
                }
            } shouldBe listOf(FIRST_GRANT to ViolationCodes.NO_PERMISSION)
            refusalsOf {
                access {
                    repeat(
                        Access.MAX_GRANTS + 1,
                    ) { allow(ORDERS) { isCompactAllowed = true } }
                }
            } shouldBe
                listOf("access.grants" to ViolationCodes.TOO_MANY_GRANTS)
        }

        test("refuses every change once evaluated") {
            val builder = StoreBuilder()
            builder.build()
            shouldThrow<IllegalStateException> { builder.quotaBytes = 1L }
            shouldThrow<IllegalStateException> { builder.retention = 1L }
            shouldThrow<IllegalStateException> { builder.maxLeases = 1 }
            shouldThrow<IllegalStateException> { builder.maxWatchers = 1 }
            shouldThrow<IllegalStateException> { builder.watchBuffer = 1 }
            shouldThrow<IllegalStateException> { builder.leaseCheck = 1.seconds }
            shouldThrow<IllegalStateException> { builder.isReplicated = true }
            shouldThrow<IllegalStateException> { builder.leaderWait = 1.seconds }
            shouldThrow<IllegalStateException> { builder.access { } }
            val grant = GrantBuilder(principal = ORDERS, role = null)
            grant.isCompactAllowed shouldBe false
            grant.read(KeyRange.All)
            val built = grant.build()
            built.toString() shouldContain "reads=1"
            val admin = GrantBuilder(principal = null, role = "admin")
            admin.isCompactAllowed = true
            admin.build().toString() shouldContain "role admin"
            shouldThrow<IllegalStateException> { grant.read(KeyRange.All) }
            shouldThrow<IllegalStateException> { grant.write(KeyRange.All) }
            shouldThrow<IllegalStateException> { grant.isCompactAllowed = true }
        }
    }

    context("the plugin") {
        test("needs the plugin Raft to replicate") {
            val refused = shouldThrow<ValidationException> {
                withTestService(configure = { install(Store) { isReplicated = true } }) { }
            }
            refused.message shouldContain "raft"
        }

        test("keeps the keys of the service, ends its leases on the time of the pipeline and closes with it") {
            val time = TestTimeSource()
            val store = withTestService(configure = {
                telemetry { timeSource = time }
                install(Store) { leaseCheck = StoreBuilder.MIN_LEASE_CHECK }
            }) { tested ->
                val store = checkNotNull(tested.plugin(Store))
                val client = store.client
                client.put(keyOf("a"), bytesOf("1")).value() shouldBe Revision(2L)
                client.get(keyOf("a")).value()?.value shouldBe bytesOf("1")
                val lease = client.grant(1.seconds).value()
                client.put(keyOf("b"), bytesOf("1"), lease.id).value()
                time += 2.seconds
                while (client.status().value().leases > 0) yield()
                client.get(keyOf("b")) shouldBe Outcome.Success(null)
                client.delete(keyOf("a")).value() shouldBe true
                client.delete(keyOf("a")).value() shouldBe false
                store.toString() shouldContain "KeyValueStore"
                store
            }
            store.client.status().failureOrNull() shouldBe StoreFailure.Closed
        }
    }
})
