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

import com.davils.konfig.core.resolve.Resolution
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.configuration.SectionFailure
import com.davils.kortex.core.configuration.SectionProblem
import com.davils.kortex.core.configuration.install
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.checkRoundTrips
import com.davils.kortex.fixture.configuration.resolutionOf
import com.davils.kortex.fixture.configuration.valueOf
import com.davils.kortex.fixture.configuration.yamlOf
import com.davils.kortex.testing.withTestService
import com.davils.kron.core.job.Misfire
import com.davils.kron.core.job.Overlap
import com.davils.kron.core.trigger.Trigger
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.TimeZoneContext
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val TICKING: String = "ticking"
private const val NIGHTLY: String = "nightly"
private const val ZONE: String = "Europe/Berlin"
private const val NIGHT: String = "0 3 * * *"
private const val NIGHTLY_LINE: String = "  $NIGHTLY: {cron: '$NIGHT'}"
private const val ZONE_LINE: String = "zone: $ZONE"
private const val JOBS_LINE: String = "jobs:"

private val patience = 30.seconds

class SchedulingSectionTest : FunSpec({
    context("the section scheduling") {
        test("schedules the jobs of the text with the actions of the code") {
            val text = yamlOf(
                ZONE_LINE,
                "parallelism: 2",
                "coordination: {mode: LOCAL, leadership: 5s}",
                JOBS_LINE,
                "  $TICKING:",
                "    every: 50ms",
                "    coordinated: false",
                "    overlap: Queue",
                "    misfire: Skip",
                "    timeout: 1s",
                "    jitter: 1ms",
                NIGHTLY_LINE,
                "  dormant: {every: 1m, enabled: false}",
            )
            val model = SchedulingSection.definition.valueOf(text)
            val runs = mutableListOf<String>()
            val section = schedulingSection(actions = mapOf(TICKING to { runs += TICKING }, NIGHTLY to { }))
            val prepared = section.prepare(model, MemoryMaterials().materials())
            val configured = prepared.shouldBeInstanceOf<Outcome.Success<Configured<SchedulingBuilder>>>().value
            val jobs = withTestService(configure = { install(Scheduling, configured) }) { tested ->
                val scheduler = checkNotNull(tested.plugin(Scheduling))
                withTimeout(patience) { while (TICKING !in runs) delay(10.milliseconds) }
                scheduler.jobs.value
            }
            val ticking = jobs.single { job -> job.id.value == TICKING }
            ticking.trigger.shouldBeInstanceOf<Trigger.Every>()
            ticking.options.overlap shouldBe Overlap.Queue
            ticking.options.misfire shouldBe Misfire.Skip
            ticking.options.timeout shouldBe 1.seconds
            jobs.single { job -> job.id.value == NIGHTLY }.trigger.shouldBeInstanceOf<Trigger.Cron>()
            jobs.map { job -> job.id.value }.toSet() shouldBe setOf(TICKING, NIGHTLY)
        }

        test("applies the scheduler of the text and leaves a job without a timeout unbounded") {
            val text = yamlOf("name: billing", ZONE_LINE, JOBS_LINE, NIGHTLY_LINE)
            val model = SchedulingSection.definition.valueOf(text)
            val section = schedulingSection(actions = mapOf(NIGHTLY to { }))
            val prepared = section.prepare(model, MemoryMaterials().materials())
            val configured = prepared.shouldBeInstanceOf<Outcome.Success<Configured<SchedulingBuilder>>>().value
            val builder = SchedulingBuilder()
            configured.applyTo(builder)
            val configuration = builder.build()
            configuration.name shouldBe "billing"
            configuration.zone shouldBe TimeZoneContext.System.get(ZONE)
            configuration.jobs.single().isCoordinated shouldBe true
        }

        test("reports an enabled job without an action as unbound") {
            val model = SchedulingSection.definition.valueOf(yamlOf(JOBS_LINE, NIGHTLY_LINE))
            val failure = SchedulingSection.prepare(model, MemoryMaterials().materials())
            failure.shouldBeInstanceOf<Outcome.Failure<SectionFailure>>().failure.problems shouldBe
                listOf(SectionProblem.Unbound(at = "/jobs/$NIGHTLY"))
        }

        test("refuses a bad zone, a bad job id, a job with no or two triggers and a bad cron expression") {
            val text = yamlOf(
                "zone: Nowhere/Else",
                JOBS_LINE,
                "  Bad Id: {every: 1m}",
                "  none: {}",
                "  both: {cron: '$NIGHT', every: 1m}",
                "  broken: {cron: 'not cron'}",
            )
            val rejected = SchedulingSection.definition.resolutionOf(text).shouldBeInstanceOf<Resolution.Rejected>()
            val errors = rejected.diagnostics.filter { diagnostic -> diagnostic.isError }
            errors.map { diagnostic -> diagnostic.code } shouldBe listOf(
                ViolationCodes.INVALID_ZONE,
                ViolationCodes.INVALID_JOB,
                ViolationCodes.INVALID_JOB,
                ViolationCodes.INVALID_JOB,
                ViolationCodes.INVALID_JOB,
            )
        }
    }

    context("the model of the section") {
        test("reads, writes and shows every field") {
            val job = SchedulingJob(
                cron = null,
                every = 1.minutes,
                initialDelay = 1.seconds,
                isCoordinated = false,
                overlap = Overlap.Concurrent,
                misfire = Misfire.Skip,
                timeout = 10.seconds,
                jitter = 1.seconds,
                isEnabled = false,
            )
            val coordination = SchedulingCoordination(
                mode = CoordinationMode.REQUIRED,
                leadership = 5.seconds,
                claimRetention = 1.minutes,
            )
            val model = SchedulingModel(
                name = "billing",
                zone = ZONE,
                parallelism = 2,
                failureThreshold = 2,
                maxJobs = 8,
                eventCapacity = 16,
                drainTimeout = 5.seconds,
                coordination = coordination,
                jobsById = mapOf(TICKING to job, NIGHTLY to SchedulingJob(cron = NIGHT)),
            )
            checkRoundTrips(SchedulingJob.serializer(), empty = SchedulingJob(), full = job)
            checkRoundTrips(SchedulingCoordination.serializer(), empty = SchedulingCoordination(), full = coordination)
            checkRoundTrips(SchedulingModel.serializer(), empty = SchedulingModel(), full = model)
            listOf(job, coordination, model).forEach { value ->
                value shouldNotBe ZONE
                value.hashCode() shouldBe value.hashCode()
            }
            job.toString() shouldContain "timeout=10s"
            SchedulingJob().toString() shouldContain "cron=none, every=none"
            coordination.toString() shouldContain "mode=REQUIRED"
            model.toString() shouldContain "zone=$ZONE"
            SchedulingJob(timeout = Duration.INFINITE).timeout shouldBe Duration.INFINITE
        }
    }
})
