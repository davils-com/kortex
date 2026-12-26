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

package com.davils.kortex.addon.job

import com.davils.kollect.core.health.HealthStatus
import com.davils.kortex.addon.job.fixture.Bench
import com.davils.kortex.addon.job.fixture.Traced
import com.davils.kortex.addon.job.fixture.outcomeOf
import com.davils.kortex.addon.job.fixture.refusal
import com.davils.kron.core.JobId
import com.davils.kron.core.JobOutcome
import com.davils.kron.core.job.Overlap
import com.davils.kron.core.trigger.every
import com.davils.kron.core.trigger.once
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private val tick: JobId = JobId("tick")
private val other: JobId = JobId("other")
private val period: Duration = 10.seconds
private val settled: Duration = 1.seconds

private fun after(delays: List<Duration>): List<Instant> = delays.map { delay -> Bench.START + delay }

private fun local(id: JobId = tick, block: JobDefinitionBuilder.() -> Unit): JobDefinition =
    jobDefinition(id, every(interval = period, initialDelay = period)) {
        isExclusive = false
        block()
    }

class JobBoardTest : FunSpec({
    context("a job of every instance") {
        test("runs at its times without a coordination and shows what it did") {
            runTest {
                val bench = Bench(this)
                val seen = mutableListOf<JobScope>()
                val definition = local { action { seen += this } }
                bench.serve(isCoordinated = false, configure = { job(definition) }) { served ->
                    val handle = served.job(tick)
                    delay(settled)
                    handle.status.value shouldBe JobStatus.Waiting(Bench.START + period)
                    handle.lastRun.value shouldBe null
                    delay(period * 2)
                    seen.map { scope -> scope.scheduledAt } shouldBe after(listOf(period, period * 2))
                    val scope = seen.last()
                    scope.addon(Jobs) shouldBe served.board
                    scope.lastRun?.scheduledAt shouldBe Bench.START + period
                    scope.firedAt shouldBe scope.scheduledAt
                    scope.toString() shouldBe "JobScope(tick, scheduledAt=${scope.scheduledAt}, fence=none)"
                    served.outcomeOf(tick) shouldBe JobOutcome.Succeeded
                    handle.toString() shouldContain "JobHandle(tick, origin=com.davils.kortex.jobs, status=Waiting("
                    handle.definition shouldBe definition
                    served.board.leading.value shouldBe false
                    served.board.toString() shouldBe "JobBoard(jobs=1, leading=false)"
                    served.health() shouldBe HealthStatus.Up
                }
            }
        }

        test("is paused, resumed, started and cancelled") {
            runTest {
                val bench = Bench(this)
                val seen = mutableListOf<JobId>()
                bench.serve(configure = { job(local { action { seen += id } }) }) { served ->
                    val handle = served.job(tick)
                    handle.pause().refusal() shouldBe null
                    delay(period * 2)
                    handle.status.value shouldBe JobStatus.Paused
                    seen.shouldBeEmpty()
                    handle.runNow().refusal() shouldBe null
                    delay(settled)
                    seen shouldHaveSize 1
                    handle.resume().refusal() shouldBe null
                    delay(period + settled)
                    seen shouldHaveSize 2
                    handle.cancel().refusal() shouldBe null
                    delay(period * 2)
                    seen shouldHaveSize 2
                    handle.status.value shouldBe JobStatus.Completed
                    served.board[tick] shouldBe null
                    handle.cancel().refusal() shouldBe JobRefusal.Unknown
                    handle.runNow().refusal() shouldBe JobRefusal.Unknown
                }
            }
        }

        test("joins while the service runs, unless its id is taken, the board is full or it needs a coordination") {
            runTest {
                val bench = Bench(this)
                val seen = mutableListOf<JobId>()
                val configured: JobsBuilder.() -> Unit = { maxJobs = 2 }
                val board = bench.serve(isCoordinated = false, configure = configured) { served ->
                    val board = served.board
                    val exclusive = jobDefinition(other, once(period)) { action { seen += id } }
                    board.schedule(exclusive).refusal() shouldBe JobRefusal.Uncoordinated
                    val single = jobDefinition(tick, once(period)) {
                        isExclusive = false
                        action { seen += id }
                    }
                    board.schedule(single).refusal() shouldBe null
                    board.schedule(single).refusal() shouldBe JobRefusal.Duplicate
                    delay(period + settled)
                    seen shouldBe listOf(tick)
                    served.job(tick).status.value shouldBe JobStatus.Completed
                    val completed = served.job(tick)
                    completed.runNow().refusal() shouldBe JobRefusal.Completed
                    board.schedule(local(other) { action { } }).refusal() shouldBe null
                    board.schedule(local(JobId("third")) { action { } }).refusal() shouldBe JobRefusal.Full
                    board.jobs.value.map { job -> job.definition.id } shouldBe listOf(tick, other)
                    board
                }
                board.schedule(local { action { } }).refusal() shouldBe JobRefusal.Closed
                val left = checkNotNull(board[other])
                left.pause().refusal() shouldBe JobRefusal.Closed
            }
        }
    }

    context("a run") {
        test("passes its stages and is repeated as the job says, and degrades the health when it keeps failing") {
            runTest {
                val bench = Bench(this)
                val steps = mutableListOf<String>()
                val failing = local {
                    stages(Traced(steps))
                    retry {
                        maxAttempts = 2
                    }
                    action {
                        steps += "run"
                        error("The job fails")
                    }
                }
                bench.serve(
                    configure = {
                        failureThreshold = 2
                        job(failing)
                    },
                ) { served ->
                    delay(period + 5.seconds)
                    steps shouldBe listOf("stage", "run", "stage", "run")
                    served.outcomeOf(tick) shouldBe JobOutcome.Failed
                    served.health() shouldBe HealthStatus.Up
                    delay(period)
                    served.health() shouldBe HealthStatus.Degraded
                }
            }
        }

        test("does not begin when it waited longer than it may") {
            runTest {
                val bench = Bench(this)
                val seen = mutableListOf<JobId>()
                val waiting = local(other) {
                    maxWait = 2.seconds
                    action { seen += id }
                }
                bench.serve(
                    configure = {
                        parallelism = 1
                        job(local { action { delay(5.seconds) } })
                        job(waiting)
                    },
                ) { served ->
                    delay(period + 6.seconds)
                    seen.shouldBeEmpty()
                    val delayed = bench.heard<JobsEvent.Delayed>().single()
                    delayed.id shouldBe other
                    delayed.waited shouldBe 5.seconds
                    served.outcomeOf(other) shouldBe JobOutcome.Failed
                }
            }
        }

        test("overlaps only when the job allows it") {
            runTest {
                val counts = mutableMapOf<Overlap, Int>()
                Overlap.entries.forEach { choice ->
                    val bench = Bench(this)
                    val running = mutableSetOf<Instant>()
                    val slow = local {
                        overlap = choice
                        action {
                            running += scheduledAt
                            counts[choice] = running.size.coerceAtLeast(counts[choice] ?: 0)
                            delay(period + 5.seconds)
                            running -= scheduledAt
                        }
                    }
                    bench.serve(configure = { job(slow) }) { delay(1.minutes) }
                }
                counts shouldBe mapOf(Overlap.Skip to 1, Overlap.Queue to 1, Overlap.Concurrent to 2)
            }
        }

        test("is skipped when the job was paused while the run waited for the one before") {
            runTest {
                val bench = Bench(this)
                val seen = mutableListOf<Instant>()
                val slow = local {
                    overlap = Overlap.Queue
                    action {
                        seen += scheduledAt
                        delay(period + 5.seconds)
                    }
                }
                bench.serve(configure = { job(slow) }) { served ->
                    delay(period * 2 + settled)
                    val job = served.job(tick)
                    job.pause().refusal() shouldBe null
                    delay(1.minutes)
                    seen shouldBe after(listOf(period))
                }
            }
        }

        test("is cancelled when the service stops and it does not finish in time") {
            runTest {
                val bench = Bench(this)
                val interrupted = mutableListOf<JobId>()
                val endless = local {
                    action {
                        try {
                            awaitCancellation()
                        } finally {
                            interrupted += id
                        }
                    }
                }
                bench.serve(
                    configure = {
                        drainTimeout = 2.seconds
                        job(endless)
                    },
                ) { delay(period + settled) }
                interrupted shouldBe listOf(tick)
                bench.heard<JobsEvent.Interrupted>().single().timeout shouldBe 2.seconds
            }
        }

        test("takes no longer than the job, its overlap and the addon allow") {
            runTest {
                val bench = Bench(this)
                val ended = mutableListOf<Duration>()
                val begun = testScheduler.timeSource.markNow()
                val endless = local {
                    timeout = 3.seconds
                    action {
                        try {
                            awaitCancellation()
                        } finally {
                            ended += begun.elapsedNow()
                        }
                    }
                }
                bench.serve(configure = { job(endless) }) { served ->
                    delay(period + 5.seconds)
                    ended shouldBe listOf(period + 3.seconds)
                    served.outcomeOf(tick) shouldBe JobOutcome.TimedOut
                }
            }
        }
    }

    context("the clock") {
        test("jumps, and the jobs are scheduled anew") {
            runTest {
                val bench = Bench(this)
                val seen = mutableListOf<Instant>()
                val daily = jobDefinition(tick, once(Bench.START + 30.minutes)) {
                    isExclusive = false
                    action { seen += scheduledAt }
                }
                bench.serve(configure = { job(daily) }) {
                    delay(settled)
                    bench.clock.jump(30.minutes)
                    delay(period)
                    seen shouldBe after(listOf(30.minutes))
                    bench.heard<JobsEvent.ClockJumped>().single().delta shouldBe 30.minutes
                }
            }
        }
    }
})
