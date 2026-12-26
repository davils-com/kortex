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

import com.davils.kaddon.core.addon.createAddon
import com.davils.kollect.core.health.HealthStatus
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.addon.job.fixture.Bench
import com.davils.kron.core.JobId
import com.davils.kron.core.trigger.every
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private val sweep: JobId = JobId("sweep")
private val period: Duration = 1.minutes
private val settled: Duration = 1.seconds

class ContributedJobsTest : FunSpec({
    context("a job of another addon") {
        test("runs next to the jobs of the application") {
            runTest {
                val bench = Bench(this)
                val seen = mutableListOf<JobId>()
                val offered = jobDefinition(sweep, every(interval = period, initialDelay = period)) {
                    action { seen += id }
                }
                bench.serve(definitions = listOf(offered), configure = { }) { served ->
                    delay(period + settled)
                    seen shouldBe listOf(sweep)
                    "${served.job(sweep).origin}" shouldBe "com.davils.kortex.fixture.providing"
                }
            }
        }

        test("comes and goes with its addon, and its refusal degrades the health") {
            runTest {
                val bench = Bench(this)
                val offered = jobDefinition(sweep, every(period)) { action { } }
                val late = createAddon(id = "com.acme.late") {
                    extend(JobDefinitions, offered)
                    start { }
                }
                bench.serve(configure = { maxJobs = 1 }) { served ->
                    val host = served.service.host
                    host.load(late).failureOrNull() shouldBe null
                    delay(settled)
                    served.job(sweep).definition shouldBe offered
                    host.unload(late.id).failureOrNull() shouldBe null
                    delay(settled)
                    served.board[sweep] shouldBe null
                    val own = jobDefinition(JobId("own"), every(period)) { action { } }
                    val _ = served.board.schedule(own)
                    host.load(late).failureOrNull() shouldBe null
                    delay(settled)
                    served.health() shouldBe HealthStatus.Degraded
                    val refused = bench.heard<JobsEvent.Refused>().single()
                    refused.refusal shouldBe JobRefusal.Full
                    refused.id shouldBe sweep
                    host.unload(late.id).failureOrNull() shouldBe null
                    delay(settled)
                    served.health() shouldBe HealthStatus.Up
                }
            }
        }
    }
})
