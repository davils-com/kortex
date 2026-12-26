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

import com.davils.kortex.addon.job.fixture.Bench
import com.davils.kortex.addon.job.fixture.refusal
import com.davils.kron.core.JobId
import com.davils.kron.core.trigger.every
import com.davils.kron.core.trigger.once
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val CHANGES: Int = 4
private val ledger: JobId = JobId("ledger")
private val single: JobId = JobId("single")
private val period: Duration = 1.minutes
private val settled: Duration = 1.seconds

class JobTuningTest : FunSpec({
    context("the configuration of a job") {
        test("changes while the service runs, and only valid values count") {
            runTest {
                val bench = Bench(this)
                val seen = mutableListOf<JobId>()
                val configured: JobsBuilder.() -> Unit = {
                    zone = "Europe/Berlin"
                    job(ledger, every(interval = period, initialDelay = period)) { action { seen += id } }
                }
                bench.serve(configure = configured) { served ->
                    val job = served.job(ledger)
                    delay(settled)
                    bench.tuned.say("""{"jobs":{"ledger":{"paused":true}}}""")
                    delay(period)
                    job.status.value shouldBe JobStatus.Paused
                    job.resume().refusal() shouldBe null
                    job.status.value shouldBe JobStatus.Paused
                    bench.tuned.say("""{"jobs":{"ledger":{"cron":"0 3 * * *","timeout":"5m"}}}""")
                    delay(settled)
                    job.status.value shouldBe JobStatus.Waiting(Bench.START + 2.hours)
                    bench.tuned.say("""{"jobs":{"ledger":{"cron":"never"}}}""")
                    delay(settled)
                    job.status.value shouldBe JobStatus.Waiting(Bench.START + 2.hours)
                    bench.tuned.say("""{"parallelism":2}""")
                    delay(settled)
                    bench.tuned.answers shouldBe listOf(true, true, false, false)
                    bench.tuned.say("""{"jobs":{"ledger":{"enabled":false}}}""")
                    delay(settled)
                    job.status.value shouldBe JobStatus.Disabled
                    job.runNow().refusal() shouldBe JobRefusal.Disabled
                    bench.coordination.records.keys shouldBe emptySet()
                    bench.tuned.say("{}")
                    delay(period + settled)
                    seen shouldHaveSize 1
                    bench.heard<JobsEvent.Tuned>() shouldHaveSize CHANGES
                }
            }
        }

        test("keeps what a single run already did, and names jobs that do not exist once") {
            runTest {
                val bench = Bench(this)
                val seen = mutableListOf<JobId>()
                val configured: JobsBuilder.() -> Unit = {
                    tune(JobId("absent"), JobTuningModel(isPaused = true))
                    tune(ledger, JobTuningModel(isPaused = true))
                    job(ledger, every(period)) { action { seen += id } }
                    job(single, once(period)) { action { seen += id } }
                }
                bench.serve(configure = configured) {
                    delay(period + settled)
                    bench.tuned.say("""{"jobs":{"single":{"enabled":false}}}""")
                    delay(settled)
                    bench.tuned.say("""{"jobs":{"single":{"enabled":true}}}""")
                    delay(period * 2)
                    seen shouldHaveSize 1
                    bench.heard<JobsEvent.Unmatched>().map { event -> event.name } shouldBe listOf("absent")
                }
            }
        }

        test("reaches a job that another addon contributes from the start") {
            runTest {
                val bench = Bench(this)
                val contributed = jobDefinition(ledger, every(period)) { action { } }
                val configured: JobsBuilder.() -> Unit = { tune(ledger, JobTuningModel(isPaused = true)) }
                bench.serve(definitions = listOf(contributed), configure = configured) { served ->
                    delay(settled)
                    served.job(ledger).status.value shouldBe JobStatus.Paused
                    bench.heard<JobsEvent.Unmatched>() shouldHaveSize 0
                }
            }
        }
    }
})
