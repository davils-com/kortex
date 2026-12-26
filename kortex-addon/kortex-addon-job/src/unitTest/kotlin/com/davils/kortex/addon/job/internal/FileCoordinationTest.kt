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

package com.davils.kortex.addon.job.internal

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.file.getOrNull
import com.davils.katalog.core.fileSystem
import com.davils.katalog.core.memory.MemoryProvider
import com.davils.katalog.core.memory.memory
import com.davils.katalog.core.memory.memoryProvider
import com.davils.katalog.core.path.Path
import com.davils.katalog.core.path.Scheme
import com.davils.katalog.core.readText
import com.davils.katalog.core.writeText
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.core.coordination.Leadership
import com.davils.kron.testing.VirtualClock
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import com.davils.katalog.core.file.getOrNull as contentOrNull

private const val MOUNT: String = "state"
private const val LEASE: String = "jobs"
private const val HOLDER: String = "one"
private const val KEY: String = "ledger"
private const val LISTED: Int = 50
private const val NEXT: Long = 8L
private val ttl: Duration = 10.seconds
private val fencePath: Path = Path.parse("state://jobs/jobs/fence")

private suspend fun filesOn(test: TestScope, provider: MemoryProvider = memoryProvider()): FileSystem =
    fileSystem(test.backgroundScope) { mount(Scheme.of(MOUNT)) { memory(provider) } }

private fun TestScope.coordinationOn(files: FileSystem, clock: Clock): FileCoordination = FileCoordination(
    files = files,
    places = Places(mount = MOUNT, directory = "jobs", lease = LEASE),
    timeSource = testScheduler.timeSource,
    clock = clock,
)

private suspend fun leading(
    test: TestScope,
    files: FileSystem,
    block: suspend (FileCoordination, Fence, VirtualClock) -> Unit,
) {
    val clock = VirtualClock(test.testScheduler.timeSource)
    val coordination = test.coordinationOn(files, clock)
    coordination.prepare() shouldBe null
    val campaign = coordination.campaign(lease = LEASE, holder = HOLDER, ttl = ttl)
    val held = test.backgroundScope.launch { campaign.collect { } }
    delay(1.seconds)
    val fence = checkNotNull(files.readText(fencePath).contentOrNull()).toLong()
    block(coordination, Fence(fence), clock)
    held.cancel()
    held.join()
}

class FileCoordinationTest : FunSpec({
    context("the coordination in files") {
        test("keeps records and claims for the holder of the fence only") {
            runTest {
                leading(this, filesOn(this)) { coordination, fence, _ ->
                    val save = coordination.save(lease = LEASE, fence = fence, key = KEY, value = "one")
                    save.failureOrNull() shouldBe null
                    coordination.load(lease = LEASE, key = KEY).getOrNull() shouldBe "one"
                    coordination.remove(lease = LEASE, fence = fence, key = KEY).failureOrNull() shouldBe null
                    coordination.remove(lease = LEASE, fence = fence, key = KEY).failureOrNull() shouldBe null
                    coordination.load(lease = LEASE, key = KEY).getOrNull() shouldBe null
                    val claims = List(2) {
                        coordination.claim(lease = LEASE, fence = fence, key = KEY, retention = 1.hours).getOrNull()
                    }
                    claims shouldBe listOf(Claim.CLAIMED, Claim.TAKEN)
                    val old = Fence(fence.token + 1L)
                    val refused = coordination.save(lease = LEASE, fence = old, key = KEY, value = "two")
                    refused.failureOrNull() shouldBe CoordinationFailure.Fenced
                    val foreign = coordination.claim(lease = LEASE, fence = old, key = KEY, retention = 1.hours)
                    foreign.failureOrNull() shouldBe CoordinationFailure.Fenced
                    coordination.toString() shouldBe "FileCoordination(state://jobs/jobs/lock)"
                }
            }
        }

        test("forgets a claim after its retention, also after a change of the leader") {
            runTest {
                val files = filesOn(this)
                leading(this, files) { coordination, fence, clock ->
                    val claimed = coordination.claim(lease = LEASE, fence = fence, key = KEY, retention = 1.hours)
                    claimed.getOrNull() shouldBe Claim.CLAIMED
                    clock.jump(2.hours)
                    val again = coordination.claim(lease = LEASE, fence = fence, key = KEY, retention = 1.hours)
                    again.getOrNull() shouldBe Claim.CLAIMED
                }
                leading(this, files) { coordination, fence, _ ->
                    fence shouldBe Fence(2L)
                    val taken = coordination.claim(lease = LEASE, fence = fence, key = KEY, retention = 1.hours)
                    taken.getOrNull() shouldBe Claim.TAKEN
                }
            }
        }

        test("has one leader at a time, and refuses everybody who is none") {
            runTest {
                val files = filesOn(this)
                leading(this, files) { _, fence, clock ->
                    val other = coordinationOn(files, clock)
                    val seen = mutableListOf<Leadership>()
                    val campaign = other.campaign(lease = LEASE, holder = "two", ttl = ttl)
                    val running = backgroundScope.launch { campaign.collect { found -> seen += found } }
                    delay(ttl * 2)
                    seen shouldBe listOf(Leadership.Following)
                    val refused = other.claim(lease = LEASE, fence = fence, key = KEY, retention = 1.hours)
                    refused.failureOrNull() shouldBe CoordinationFailure.Fenced
                    running.cancel()
                }
            }
        }

        test("has no term any more once the lock is gone") {
            runTest {
                val files = filesOn(this)
                coordinationOn(files, Clock.System).prepare() shouldBe null
                val guard = Path.parse("$MOUNT://jobs/jobs/lock")
                val lock = files.lock(path = guard, timeout = Duration.ZERO).contentOrNull()
                val term = FileTerm(lock = checkNotNull(lock), fence = Fence(1L), claims = emptyList())
                term.isLed(Fence(1L)) shouldBe true
                lock.release()
                term.isLed(Fence(1L)) shouldBe false
            }
        }

        test("tells that it cannot reach its files") {
            runTest {
                val files = filesOn(this)
                leading(this, files) { coordination, fence, _ ->
                    files.close()
                    val outcomes = listOf(
                        coordination.claim(lease = LEASE, fence = fence, key = KEY, retention = 1.hours),
                        coordination.load(lease = LEASE, key = KEY),
                        coordination.save(lease = LEASE, fence = fence, key = KEY, value = "one"),
                        coordination.remove(lease = LEASE, fence = fence, key = KEY),
                    )
                    val failures = outcomes.map { outcome -> outcome.failureOrNull() }
                    failures.toSet() shouldBe setOf(CoordinationFailure.Unavailable)
                }
                val late = coordinationOn(files, Clock.System)
                val campaign = late.campaign(lease = LEASE, holder = HOLDER, ttl = ttl)
                val seen = mutableListOf<Leadership>()
                val running = backgroundScope.launch { campaign.collect { found -> seen += found } }
                delay(ttl * 2)
                seen shouldBe listOf(Leadership.Following)
                running.cancel()
            }
        }

        test("does not lead while its claims cannot be listed") {
            runTest {
                val files = filesOn(this)
                val coordination = coordinationOn(files, Clock.System)
                val _ = files.createDirectory(Path.parse("$MOUNT://jobs/jobs"))
                val _ = files.writeText(Path.parse("$MOUNT://jobs/jobs/lock"), "")
                val seen = mutableListOf<Leadership>()
                val campaign = coordination.campaign(lease = LEASE, holder = HOLDER, ttl = ttl)
                val running = backgroundScope.launch { campaign.collect { found -> seen += found } }
                delay(ttl * 2)
                seen shouldBe listOf(Leadership.Following)
                running.cancel()
            }
        }

        test("does not lead while its next fence cannot be written") {
            runTest {
                val files = filesOn(this)
                val coordination = coordinationOn(files, Clock.System)
                coordination.prepare() shouldBe null
                val blocked = Path.parse("$MOUNT://jobs/jobs/next.tmp")
                val _ = files.createDirectory(blocked)
                val seen = mutableListOf<Leadership>()
                val campaign = coordination.campaign(lease = LEASE, holder = HOLDER, ttl = ttl)
                val running = backgroundScope.launch { campaign.collect { found -> seen += found } }
                delay(ttl)
                seen shouldBe listOf(Leadership.Following)
                val _ = files.delete(blocked)
                val _ = files.createDirectory(fencePath)
                delay(ttl)
                seen shouldBe listOf(Leadership.Following)
                val _ = files.delete(fencePath)
                delay(ttl)
                seen.last() shouldBe Leadership.Leading(Fence(1L))
                running.cancel()
            }
        }

        test("bounds the claims by what its mount lists") {
            runTest {
                val files = fileSystem(backgroundScope) {
                    mount(Scheme.of(MOUNT)) {
                        memory(memoryProvider())
                        limits { maxEntries = LISTED }
                    }
                }
                leading(this, files) { coordination, fence, _ ->
                    repeat(LISTED) { number ->
                        val _ = coordination.claim(
                            lease = LEASE,
                            fence = fence,
                            key = "$KEY.$number",
                            retention = 1.hours,
                        )
                    }
                    val full = coordination.claim(lease = LEASE, fence = fence, key = KEY, retention = 1.hours)
                    full.failureOrNull() shouldBe CoordinationFailure.Unavailable
                }
            }
        }

        test("does not lead while its fence is unreadable") {
            runTest {
                val files = filesOn(this)
                val clock = VirtualClock(testScheduler.timeSource)
                val coordination = coordinationOn(files, clock)
                coordination.prepare() shouldBe null
                coordination.prepare() shouldBe null
                val seen = mutableListOf<Leadership>()
                val _ = files.writeText(fencePath, "seventh")
                val campaign = coordination.campaign(lease = LEASE, holder = HOLDER, ttl = ttl)
                val running = backgroundScope.launch { campaign.collect { found -> seen += found } }
                delay(ttl)
                seen shouldBe listOf(Leadership.Following)
                val _ = files.writeText(fencePath, "-7")
                delay(ttl)
                seen shouldBe listOf(Leadership.Following)
                val _ = files.writeText(fencePath, "7")
                delay(ttl)
                seen.last() shouldBe Leadership.Leading(Fence(NEXT))
                running.cancel()
            }
        }

        test("needs a mount it can write") {
            runTest {
                val files = fileSystem(backgroundScope) {
                    mount(Scheme.of(MOUNT)) {
                        memory(memoryProvider())
                        isReadOnly = true
                    }
                }
                coordinationOn(files, Clock.System).prepare() shouldNotBe null
            }
        }
    }
})
