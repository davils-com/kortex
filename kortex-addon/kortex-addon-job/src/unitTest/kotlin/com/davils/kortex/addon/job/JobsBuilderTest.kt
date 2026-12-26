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

import com.davils.kollect.core.health.Impact
import com.davils.kore.core.validation.report.ValidationException
import com.davils.kron.core.JobId
import com.davils.kron.core.job.Misfire
import com.davils.kron.core.trigger.every
import com.davils.kron.core.trigger.once
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val DURATION: String = "invalid-duration"
private const val TOO_LONG: Int = 115
private val ledger: JobId = JobId("ledger")

private fun codesOf(configure: JobsBuilder.() -> Unit): Set<String> {
    val builder = JobsBuilder()
    builder.configure()
    val errors = builder.validate().errors
    return errors.map { violation -> violation.code.value.removePrefix("kortex.jobs.") }.toSet()
}

private fun codesOfJob(
    id: JobId = ledger,
    interval: Duration = 1.minutes,
    configure: JobDefinitionBuilder.() -> Unit = {},
): Set<String> = codesOf {
    job(id, every(interval)) {
        action { }
        configure()
    }
}

class JobsBuilderTest : FunSpec({
    context("the description of a job") {
        test("needs an action, an id the coordination can hold and bounded durations") {
            codesOf { job(ledger, once(1.minutes)) { } } shouldBe setOf("missing-action")
            codesOfJob() shouldBe emptySet()
            codesOfJob(id = JobId("ledger-")) shouldBe setOf("invalid-id")
            codesOfJob(id = JobId("a".repeat(TOO_LONG))) shouldBe setOf("invalid-id")
            codesOfJob(id = JobId("a".repeat(TOO_LONG))) { isExclusive = false } shouldBe emptySet()
            codesOfJob(interval = 999.milliseconds) shouldBe setOf(DURATION)
            codesOfJob { timeout = 25.hours } shouldBe setOf(DURATION)
            codesOfJob { maxWait = 2.hours } shouldBe setOf(DURATION)
            codesOfJob { jitter = 2.hours } shouldBe setOf(DURATION)
            codesOfJob { misfireThreshold = (-1).seconds } shouldBe setOf(DURATION)
        }

        test("shows itself and holds what it was given") {
            val described = jobDefinition(ledger, once(1.minutes)) {
                misfire = Misfire.Skip
                misfireThreshold = 2.seconds
                jitter = 3.seconds
                maxWait = 4.seconds
                timeout = 5.seconds
                action { }
            }
            val durations = listOf(described.misfireThreshold, described.jitter, described.maxWait, described.timeout)
            durations shouldBe listOf(2.seconds, 3.seconds, 4.seconds, 5.seconds)
            described.misfire shouldBe Misfire.Skip
            described.toString() shouldContain "JobDefinition(ledger"
            shouldThrow<ValidationException> { jobDefinition(ledger, once(1.minutes)) { } }
        }
    }

    context("the description of the addon") {
        test("holds an id once and no more jobs than it allows") {
            codesOf {
                maxJobs = 1
                repeat(2) { job(ledger, once(1.minutes)) { action { } } }
            } shouldBe setOf("duplicate-job", "too-many-jobs")
        }

        test("names its indicator and is closed once it was read") {
            codesOf { indicator = "Jobs" } shouldBe setOf("invalid-name")
            val builder = JobsBuilder()
            builder.indicator = "nightly_jobs"
            builder.impact = Impact.Critical
            builder.uses(Jobs)
            builder.tune(ledger, JobTuningModel(isPaused = true))
            val built = builder.build()
            built.indicator shouldBe "nightly_jobs"
            built.impact shouldBe Impact.Critical
            built.uses shouldBe listOf(Jobs)
            built.model.jobs shouldBe mapOf("ledger" to JobTuningModel(isPaused = true))
            built.toString() shouldContain "definitions=[]"
            shouldThrow<IllegalStateException> { builder.zone = "UTC" }
        }
    }
})
