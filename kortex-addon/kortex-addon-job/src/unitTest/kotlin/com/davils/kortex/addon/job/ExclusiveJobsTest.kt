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

package com.davils.kortex.addon.job

import com.davils.kollect.core.health.HealthStatus
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.addon.job.fixture.Bench
import com.davils.kortex.addon.job.fixture.Served
import com.davils.kortex.addon.job.fixture.outcomeOf
import com.davils.kortex.addon.job.fixture.refusal
import com.davils.kortex.core.coordination.Acquisition
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.fixture.refusalOf
import com.davils.kron.core.JobId
import com.davils.kron.core.JobOutcome
import com.davils.kron.core.trigger.every
import com.davils.kron.core.trigger.once
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val HANDED_OVER: Int = 4
private val outage: Duration = 3.minutes
private val ledger: JobId = JobId("ledger")
private val period: Duration = 1.minutes
private val settled: Duration = 1.seconds
private val lifetime: Duration = 30.seconds

private fun recording(seen: MutableList<Pair<Instant, Long?>>): JobsBuilder.() -> Unit = {
    ttl = lifetime
    job(ledger, every(interval = period, initialDelay = period)) { action { seen += scheduledAt to fence?.token } }
}

class ExclusiveJobsTest : FunSpec({
    context("two instances") {
        test("run every due time once, and the next one takes over when the leader stops") {
            runTest {
                val bench = Bench(this)
                val seen = mutableListOf<Pair<Instant, Long?>>()
                bench.serve(configure = recording(seen)) { second ->
                    bench.serve(configure = recording(seen)) { first ->
                        delay(settled)
                        val served = listOf(first, second)
                        served.count { found -> found.board.leading.value } shouldBe 1
                        val follower = served.single { found -> !found.board.leading.value }
                        val idle = follower.job(ledger)
                        idle.status.value shouldBe JobStatus.Standby
                        idle.runNow().refusal() shouldBe JobRefusal.Standby
                        idle.pause().refusal() shouldBe null
                        idle.resume().refusal() shouldBe null
                        delay(period * 2)
                    }
                    delay(period * 2)
                    second.board.leading.value shouldBe true
                    val due = List(seen.size) { number -> Bench.START + period * (number + 1) }
                    seen.map { (at, _) -> at } shouldBe due
                    seen.size shouldBe HANDED_OVER
                    bench.coordination.acquisition = Acquisition.Failed
                    delay(lifetime)
                    val standing = second.job(ledger)
                    standing.cancel().refusal() shouldBe null
                    second.board[ledger] shouldBe null
                }
            }
        }

        test("hand over with a higher fence when the leader is expelled") {
            runTest {
                val bench = Bench(this)
                val seen = mutableListOf<Pair<Instant, Long?>>()
                bench.serve(configure = recording(seen)) { served ->
                    delay(period + settled)
                    bench.coordination.acquisition = Acquisition.Failed
                    delay(lifetime)
                    served.board.leading.value shouldBe false
                    served.job(ledger).status.value shouldBe JobStatus.Standby
                    bench.coordination.expel()
                    bench.coordination.acquisition = null
                    delay(period)
                    served.board.leading.value shouldBe true
                    seen.map { (_, fence) -> fence } shouldContainExactly listOf(1L, 2L)
                    val changes = bench.heard<JobsEvent.LeadershipChanged>()
                    changes.map { change -> change.isLeading } shouldBe listOf(true, false, true)
                }
            }
        }

        test("give up on a run that does not end when the leadership does") {
            runTest {
                val bench = Bench(this)
                val texts = mutableListOf<String>()
                val stubborn: JobsBuilder.() -> Unit = {
                    ttl = lifetime
                    job(ledger, every(interval = period, initialDelay = period)) {
                        action {
                            texts += toString()
                            withContext(NonCancellable) { delay(outage) }
                        }
                    }
                }
                bench.serve(configure = stubborn) { served ->
                    delay(period + settled)
                    texts.single() shouldBe "JobScope(ledger, scheduledAt=${Bench.START + period}, fence=1)"
                    bench.coordination.acquisition = Acquisition.Failed
                    delay(period)
                    served.job(ledger).status.value shouldBe JobStatus.Standby
                    bench.heard<JobsEvent.Interrupted>().single().timeout shouldBe 7.5.seconds
                }
            }
        }

        test("catch up once on what was missed while none of them ran") {
            runTest {
                val bench = Bench(this)
                val seen = mutableListOf<Pair<Instant, Long?>>()
                bench.serve(configure = recording(seen)) { delay(period + settled) }
                delay(outage)
                bench.serve(configure = recording(seen)) { delay(settled) }
                seen.map { (at, _) -> at }.size shouldBe 2
                bench.coordination.records.keys shouldBe setOf(ledger.value)
            }
        }
    }

    context("a run") {
        test("does not happen when it was claimed before") {
            runTest {
                val bench = Bench(this)
                val seen = mutableListOf<Pair<Instant, Long?>>()
                val due = Bench.START + period
                bench.coordination.claims += "$ledger.${due.toEpochMilliseconds()}"
                bench.serve(configure = recording(seen)) { served ->
                    delay(period + settled)
                    seen.shouldBeEmpty()
                    served.job(ledger).lastRun.value shouldBe null
                    val taken = bench.heard<JobsEvent.Taken>().single()
                    taken.scheduledAt shouldBe due
                    delay(period)
                    seen.map { (at, _) -> at } shouldBe listOf(due + period)
                }
            }
        }

        test("fails when the coordination does not grant it") {
            runTest {
                val bench = Bench(this)
                val seen = mutableListOf<Pair<Instant, Long?>>()
                bench.coordination.claimFailure = CoordinationFailure.Unavailable
                bench.serve(configure = recording(seen)) { served ->
                    delay(period + settled)
                    seen.shouldBeEmpty()
                    served.outcomeOf(ledger) shouldBe JobOutcome.Failed
                    bench.heard<JobsEvent.Unclaimed>().single().failure shouldBe CoordinationFailure.Unavailable
                }
            }
        }
    }

    context("the state of a job") {
        test("is awaited before the job runs, and its loss degrades the health until it is kept again") {
            runTest {
                val bench = Bench(this)
                val seen = mutableListOf<Pair<Instant, Long?>>()
                bench.coordination.isThrowing = true
                bench.serve(configure = recording(seen)) { served ->
                    delay(settled)
                    served.job(ledger).status.value shouldBe JobStatus.Pending
                    served.health() shouldBe HealthStatus.Degraded
                    val lost = bench.heard<JobsEvent.StateFailed>().single()
                    lost.operation shouldBe "load"
                    lost.failure shouldBe CoordinationFailure.Indeterminate
                    bench.coordination.isThrowing = false
                    delay(period)
                    served.health() shouldBe HealthStatus.Up
                    bench.coordination.saveFailure = CoordinationFailure.Unavailable
                    delay(period)
                    seen.shouldNotBeEmpty()
                    served.health() shouldBe HealthStatus.Degraded
                    bench.heard<JobsEvent.StateFailed>().last().operation shouldBe "save"
                    bench.coordination.saveFailure = null
                    delay(period)
                    served.health() shouldBe HealthStatus.Up
                }
            }
        }

        test("is reported when it is unreadable or belongs to another job, and the job runs without it") {
            runTest {
                val seen = mutableListOf<Pair<Instant, Long?>>()
                val source = Bench(this)
                source.serve(configure = { job(JobId("foreign"), once(period)) { action { } } }) { delay(period * 2) }
                val foreign = source.coordination.records.getValue("foreign")
                listOf("no: record", foreign).forEach { text ->
                    val bench = Bench(this)
                    bench.coordination.records[ledger.value] = text
                    bench.serve(configure = recording(seen)) { served ->
                        delay(settled)
                        val lost = bench.heard<JobsEvent.StateFailed>().single()
                        lost.operation shouldBe "decode"
                        lost.failure shouldBe null
                        served.job(ledger).status.value shouldBe JobStatus.Waiting(Bench.START + period)
                    }
                }
            }
        }

        test("ends with the job, but not with the service") {
            runTest {
                val bench = Bench(this)
                val seen = mutableListOf<Pair<Instant, Long?>>()
                bench.serve(configure = recording(seen)) { served ->
                    delay(period + settled)
                    bench.coordination.records.keys shouldBe setOf(ledger.value)
                    val job = served.job(ledger)
                    job.cancel().refusal() shouldBe null
                    bench.coordination.records shouldBe emptyMap()
                }
            }
        }
    }

    context("the coordination") {
        test("is needed for an exclusive job") {
            val exclusive: JobsBuilder.() -> Unit = { job(ledger, every(period)) { action { } } }
            refusalOf { install(Jobs) { exclusive() } } shouldContain "Exclusive jobs need the agent of the mesh"
        }

        test("is not asked while no exclusive job exists") {
            runTest {
                val bench = Bench(this)
                bench.serve(configure = { }) { served ->
                    delay(period)
                    served.board.leading.value shouldBe false
                    val late = jobDefinition(ledger, every(period)) { action { } }
                    served.board.schedule(late).refusal() shouldBe null
                    delay(settled)
                    served.board.leading.value shouldBe true
                }
            }
        }

        test("may refuse the instance, which degrades the health and is tried again") {
            runTest {
                val bench = Bench(this)
                val seen = mutableListOf<Pair<Instant, Long?>>()
                bench.coordination.acquisition = Acquisition.Rejected
                bench.serve(configure = recording(seen)) { served: Served ->
                    delay(period * 2)
                    seen.shouldBeEmpty()
                    served.health() shouldBe HealthStatus.Degraded
                    bench.heard<JobsEvent.CampaignFailed>().single().lease shouldBe "jobs"
                }
            }
        }
    }
})
