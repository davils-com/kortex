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

package com.davils.kortex.plugin.kron

import com.davils.kollect.core.health.HealthStatus
import com.davils.kollect.core.health.Impact
import com.davils.kore.core.identity.UuidV7
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.validation.violation.ViolationCode
import com.davils.kortex.controlplane.ControlPlane
import com.davils.kortex.core.ServiceBuilder
import com.davils.kortex.core.coordination.Claim
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kortex.core.coordination.Fence
import com.davils.kortex.core.coordination.Leadership
import com.davils.kortex.core.plugin.createPlugin
import com.davils.kortex.core.tuning.RemotePatch
import com.davils.kortex.core.tuning.TuningSource
import com.davils.kortex.core.tuning.TuningSources
import com.davils.kortex.etcd.Etcd
import com.davils.kortex.fixture.etcd.memory
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.kortex.plugin.kron.fixture.FakeCoordination
import com.davils.kortex.plugin.kron.fixture.Indicators
import com.davils.kortex.plugin.kron.fixture.coordinating
import com.davils.kortex.plugin.kron.fixture.recording
import com.davils.kortex.testing.withTestService
import com.davils.kron.core.JobId
import com.davils.kron.core.trigger.every
import com.davils.kron.core.trigger.once
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.TimeZone
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val SPEC_TIMEOUT: Long = 240_000L
private const val SERVICE: String = "orders"
private const val PAUSED_JOB: String = "paused-job"
private const val RUNNING_JOB: String = "running-job"

private fun pausing(jobs: List<String>): RemotePatch {
    val listed = JsonArray(jobs.map(::JsonPrimitive))
    return RemotePatch(patch = JsonObject(mapOf("paused" to listed)), source = "test", revision = jobs.size.toLong())
}

private const val CONTRIBUTOR: String = "contributor"
private const val FIRST: String = "first"
private const val SECOND: String = "second"
private const val QUIET_TICKS: Int = 4
private const val CONTRIBUTED: String = "contributed"
private const val DECLARED: String = "declared"

private val tick: Duration = 50.milliseconds
private val patience: Duration = 60.seconds
private val poll: Duration = 20.milliseconds

private fun refusalsOf(configure: SchedulingBuilder.() -> Unit): List<Pair<String, ViolationCode>> {
    val builder = SchedulingBuilder()
    builder.configure()
    return builder.validate().errors.map { violation -> violation.path.toString() to violation.code }
}

private suspend fun awaitThat(condition: () -> Boolean) {
    withTimeout(patience) {
        while (!condition()) delay(poll)
    }
}

class SchedulingTest : FunSpec({
    timeout = SPEC_TIMEOUT

    context("the description") {
        test("refuses every value out of its range at once") {
            val long = "a".repeat(JobDefinition.MAX_COORDINATED_ID_LENGTH + 1)
            refusalsOf {
                name = "Bad"
                parallelism = 0
                failureThreshold = 0
                maxJobs = 0
                eventCapacity = 0
                drainTimeout = Duration.ZERO
                leadership = 1.seconds
                claimRetention = 31.days
                indicator = "Bad-Name"
                zone = TimeZone.UTC
                job(JobId("a"), every(tick)) { }
                job(JobId("a"), every(tick)) { }
                job(JobId(long), every(tick)) { }
            } shouldContainExactlyInAnyOrder listOf(
                "name" to ViolationCodes.INVALID_NAME,
                "parallelism" to ViolationCodes.OUT_OF_RANGE,
                "failureThreshold" to ViolationCodes.OUT_OF_RANGE,
                "maxJobs" to ViolationCodes.OUT_OF_RANGE,
                "eventCapacity" to ViolationCodes.OUT_OF_RANGE,
                "drainTimeout" to ViolationCodes.OUT_OF_RANGE,
                "leadership" to ViolationCodes.OUT_OF_RANGE,
                "claimRetention" to ViolationCodes.OUT_OF_RANGE,
                "indicator" to ViolationCodes.INVALID_INDICATOR,
                "jobs" to ViolationCode.DUPLICATE,
                "jobs" to ViolationCodes.INVALID_JOB,
            )
            refusalsOf {
                name = "a".repeat(SchedulingBuilder.MAX_NAME_LENGTH + 1)
                drainTimeout = SchedulingBuilder.MAX_DRAIN_TIMEOUT * 2
                leadership = SchedulingBuilder.MAX_LEADERSHIP * 2
                claimRetention = Duration.ZERO
            } shouldContainExactlyInAnyOrder listOf(
                "name" to ViolationCodes.INVALID_NAME,
                "drainTimeout" to ViolationCodes.OUT_OF_RANGE,
                "leadership" to ViolationCodes.OUT_OF_RANGE,
                "claimRetention" to ViolationCodes.OUT_OF_RANGE,
            )
            refusalsOf {
                coordination = CoordinationMode.LOCAL
                name = "a".repeat(SchedulingBuilder.MAX_NAME_LENGTH)
                leadership = SchedulingBuilder.MAX_LEADERSHIP
                claimRetention = SchedulingBuilder.MIN_RETENTION
                job(JobId(long), every(tick)) { }
            } shouldBe emptyList()
        }

        test("starts from defaults in UTC that degrade and coordinate when they can") {
            val builder = SchedulingBuilder()
            builder.impact = Impact.Critical
            builder.zone shouldBe TimeZone.UTC
            val configuration = builder.build()
            configuration.indicator shouldBe SchedulingBuilder.DEFAULT_INDICATOR
            configuration.coordination shouldBe CoordinationMode.AUTOMATIC
            configuration.leadership shouldBe SchedulingBuilder.DEFAULT_LEADERSHIP
            configuration.claimRetention shouldBe SchedulingBuilder.DEFAULT_RETENTION
            configuration.drainTimeout shouldBe SchedulingBuilder.DEFAULT_DRAIN_TIMEOUT
            configuration.toString() shouldBe
                "SchedulingConfiguration(name=default, zone=${TimeZone.UTC}, coordination=AUTOMATIC, jobs=0)"
            JobDefinition(JobId("a"), every(tick)) { }.toString() shouldBe "JobDefinition(a, coordinated=true)"
            SchedulingEvent.LeadChanged(isLeading = true).toString() shouldBe "LeadChanged(leading=true)"
            val instant = Clock.System.now()
            SchedulingEvent.Skipped(JobId("a"), instant, SkipReason.TAKEN).toString() shouldBe
                "Skipped(a, scheduledAt=$instant, reason=TAKEN)"
            SchedulingEvent.TOPIC.toString() shouldContain "kortex.scheduling"
            ScheduledJobs.name shouldBe "kortex.scheduling.jobs"
        }
    }

    context("a service on its own") {
        test("runs its jobs and contributed ones on its instance, reports its health and closes on stop") {
            val runs = ConcurrentLinkedQueue<String>()
            val contributor = createPlugin<Unit>(name = CONTRIBUTOR) {
                contribute(ScheduledJobs, JobDefinition(JobId(CONTRIBUTED), every(tick)) { runs += CONTRIBUTED })
                start { }
            }
            val scheduler = withTestService(configure = {
                install(Scheduling) { job(JobId(DECLARED), every(tick)) { runs += DECLARED } }
                install(contributor)
                install(Indicators)
            }) { tested ->
                val contributions = checkNotNull(tested.plugin(Indicators))
                contributions.map { contribution -> contribution.name } shouldBe
                    listOf(SchedulingBuilder.DEFAULT_INDICATOR)
                contributions
                    .single()
                    .indicator
                    .check()
                    .status shouldBe HealthStatus.Up
                awaitThat { DECLARED in runs && CONTRIBUTED in runs }
                checkNotNull(tested.plugin(Scheduling))
            }
            scheduler.isStopped shouldBe true
        }

        test("fails the start when it requires a coordination the service lacks or kron refuses a job") {
            shouldThrow<IllegalStateException> {
                withTestService(configure = { install(Scheduling) { coordination = CoordinationMode.REQUIRED } }) { }
            }
            shouldThrow<IllegalStateException> {
                withTestService(configure = {
                    install(coordinating(FakeCoordination()))
                    install(coordinating(FakeCoordination(), name = "second-coordination"))
                    install(Scheduling) { }
                }) { }
            }
            val contributor = createPlugin<Unit>(name = CONTRIBUTOR) {
                contribute(ScheduledJobs, JobDefinition(JobId("twice"), every(tick)) { })
                start { }
            }
            shouldThrow<IllegalStateException> {
                withTestService(configure = {
                    install(Scheduling) { job(JobId("twice"), every(tick)) { } }
                    install(contributor)
                }) { }
            }
        }
    }

    context("a service with a coordination") {
        test("runs coordinated fires only while it leads and only those it claimed, and says why it skipped others") {
            val fake = FakeCoordination()
            val events = ConcurrentLinkedQueue<SchedulingEvent>()
            val coordinated = ConcurrentLinkedQueue<String>()
            val everywhere = ConcurrentLinkedQueue<String>()
            withTestService(configure = {
                install(coordinating(fake))
                install(recording(events))
                install(Scheduling) {
                    job(JobId("coordinated"), every(tick)) { coordinated += "run" }
                    job(JobId("everywhere"), every(tick), isCoordinated = false) { everywhere += "run" }
                }
            }) { _ ->
                awaitThat { everywhere.size >= 2 }
                coordinated.size shouldBe 0
                fake.leadership.value = Leadership.Leading(Fence(1L))
                awaitThat { coordinated.isNotEmpty() && fake.records.containsKey("coordinated.record") }
                val refusals = listOf(
                    Outcome.Failure(CoordinationFailure.Invalid),
                    Outcome.Failure(CoordinationFailure.Denied),
                    Outcome.Success(Claim.TAKEN),
                    Outcome.Failure(CoordinationFailure.Fenced),
                    Outcome.Failure(CoordinationFailure.Indeterminate),
                    Outcome.Failure(CoordinationFailure.Unavailable),
                )
                fake.claims.addAll(refusals)
                val expected = setOf(
                    SkipReason.TAKEN,
                    SkipReason.FENCED,
                    SkipReason.INDETERMINATE,
                    SkipReason.UNAVAILABLE,
                )
                awaitThat {
                    val reasons = events.filterIsInstance<SchedulingEvent.Skipped>().map { skipped -> skipped.reason }
                    reasons.toSet().containsAll(expected)
                }
                fake.claimed.all { key -> key.startsWith("coordinated.") } shouldBe true
                fake.leadership.value = Leadership.Following
                awaitThat {
                    events.filterIsInstance<SchedulingEvent.LeadChanged>().any { changed -> !changed.isLeading }
                }
                val before = coordinated.size
                delay(tick * QUIET_TICKS)
                coordinated.size shouldBe before
            }
        }

        test("runs every job on every instance when it is told to stay local") {
            val fake = FakeCoordination()
            val runs = ConcurrentLinkedQueue<String>()
            withTestService(configure = {
                install(coordinating(fake))
                install(Scheduling) {
                    coordination = CoordinationMode.REQUIRED
                }
            }) { _ -> }
            withTestService(configure = {
                install(coordinating(fake))
                install(Scheduling) {
                    coordination = CoordinationMode.LOCAL
                    job(JobId("coordinated"), every(tick)) { runs += "run" }
                }
            }) { _ ->
                awaitThat { runs.size >= 2 }
                fake.claimed.isEmpty() shouldBe true
            }
        }
    }

    context("the jobs a source of tuning pauses") {
        test("skip their fires while the paused list names them and fire again once it no longer does") {
            val patches = MutableStateFlow<RemotePatch?>(pausing(listOf(PAUSED_JOB)))
            val tuning = createPlugin<Unit>(name = "tuning") {
                contribute(TuningSources, TuningSource { _ -> patches })
                start { }
            }
            val events = ConcurrentLinkedQueue<SchedulingEvent>()
            val runs = ConcurrentLinkedQueue<String>()
            withTestService(configure = {
                install(tuning)
                install(recording(events))
                install(Scheduling) {
                    coordination = CoordinationMode.LOCAL
                    job(JobId(PAUSED_JOB), every(tick)) { runs += PAUSED_JOB }
                    job(JobId(RUNNING_JOB), every(tick)) { runs += RUNNING_JOB }
                }
            }) { _ ->
                awaitThat {
                    val skips = events.filterIsInstance<SchedulingEvent.Skipped>()
                    skips.any { skipped -> skipped.id.value == PAUSED_JOB && skipped.reason == SkipReason.PAUSED }
                }
                runs.clear()
                awaitThat { runs.count { name -> name == RUNNING_JOB } >= 2 }
                runs.contains(PAUSED_JOB) shouldBe false
                patches.value = pausing(emptyList())
                awaitThat { runs.contains(PAUSED_JOB) }
            }
        }
    }

    context("two instances of a service on etcd") {
        test("run a coordinated fire once, on the leader only, and hand the lead on when the leader stops") {
            withMemoryEtcd { etcd ->
                val ticks = ConcurrentLinkedQueue<String>()
                val onces = ConcurrentLinkedQueue<String>()
                val at = Clock.System.now() + 10.seconds

                fun instanceOf(label: String): ServiceBuilder.() -> Unit = {
                    install(Etcd) { memory(etcd) }
                    install(ControlPlane) { trustDomain = "kortex.test" }
                    install(Scheduling) {
                        leadership = 2.seconds
                        job(JobId("tick"), every(tick)) { ticks += label }
                        job(JobId("once"), once(at = at)) { onces += label }
                    }
                }
                withTestService(name = SERVICE, instance = UuidV7.random(), configure = instanceOf(FIRST)) { first ->
                    awaitThat { FIRST in ticks }
                    withTestService(name = SERVICE, instance = UuidV7.random(), configure = instanceOf(SECOND)) { _ ->
                        awaitThat { onces.isNotEmpty() }
                        delay(1.seconds)
                        onces.toList() shouldBe listOf(FIRST)
                        ticks.toSet() shouldBe setOf(FIRST)
                        first.stop()
                        awaitThat { SECOND in ticks }
                    }
                }
            }
        }
    }
})
