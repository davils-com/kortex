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

import com.davils.kaddon.core.HostBuilder
import com.davils.katalog.core.memory.memory
import com.davils.katalog.core.memory.memoryProvider
import com.davils.katalog.core.path.Scheme
import com.davils.kortex.addon.filesystem.FileSystem
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.configuration.install
import com.davils.kortex.fixture.configuration.MemoryMaterials
import com.davils.kortex.fixture.configuration.StartCheck
import com.davils.kortex.fixture.configuration.checkRoundTrips
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val NIGHTLY: String = "nightly"
private const val BERLIN: String = "Europe/Berlin"
private const val LEDGER: String = "ledger"
private const val MOUNT: String = "state"

private val tuning: JobTuningModel =
    JobTuningModel(isEnabled = false, isPaused = true, cron = "0 3 * * *", timeout = 5.minutes)

private val full: JobsModel = JobsModel(
    zone = BERLIN,
    parallelism = 2,
    maxJobs = 9,
    failureThreshold = 1,
    defaultTimeout = 1.minutes,
    drainTimeout = 3.seconds,
    exclusivity = Exclusivity.Files,
    lease = NIGHTLY,
    ttl = 10.seconds,
    claimRetention = 2.hours,
    mount = MOUNT,
    directory = NIGHTLY,
    describedJobs = mapOf(LEDGER to tuning),
)

private val changed: List<JobsModel> = listOf(
    JobsModel(zone = BERLIN),
    JobsModel(parallelism = 2),
    JobsModel(maxJobs = 9),
    JobsModel(failureThreshold = 1),
    JobsModel(defaultTimeout = 1.minutes),
    JobsModel(drainTimeout = 3.seconds),
    JobsModel(exclusivity = Exclusivity.Files),
    JobsModel(lease = NIGHTLY),
    JobsModel(ttl = 10.seconds),
    JobsModel(claimRetention = 2.hours),
    JobsModel(mount = MOUNT),
    JobsModel(directory = NIGHTLY),
    JobsModel(describedJobs = mapOf(LEDGER to tuning)),
)

private fun HostBuilder.installed(prepared: Configured<JobsBuilder>) {
    install(FileSystem) { katalog { mount(Scheme.of(MOUNT)) { memory(memoryProvider()) } } }
    install(addon = Jobs, configured = prepared)
}

private fun check(): StartCheck<JobsModel, JobsBuilder> = StartCheck(
    section = JobsSection,
    serializer = JobsModel.serializer(),
    materials = MemoryMaterials().materials(),
    install = HostBuilder::installed,
)

class JobsModelTest : FunSpec({
    context("the section jobs") {
        test("keeps its value over a round trip, and so does the part of a job") {
            checkRoundTrips(serializer = JobsModel.serializer(), empty = JobsModel(), full = full)
            checkRoundTrips(serializer = JobTuningModel.serializer(), empty = JobTuningModel(), full = tuning)
            changed.forEach { model -> model shouldNotBe JobsModel() }
            changed.toSet().size shouldBe changed.size
            (full == Any()) shouldBe false
            (tuning == Any()) shouldBe false
        }

        test("shows its values") {
            val shown =
                """JobsModel(zone="UTC", parallelism=4, maxJobs=256, failureThreshold=3, defaultTimeout=15m, """ +
                    """drainTimeout=20s, exclusivity=Coordinated, lease="jobs", ttl=30s, claimRetention=1d, """ +
                    """mount=none, directory="jobs", jobs={"ledger"=$tuning})"""
            JobsModel(describedJobs = mapOf(LEDGER to tuning)).toString() shouldBe shown
            tuning.toString() shouldBe
                """JobTuningModel(isEnabled=false, isPaused=true, cron="0 3 * * *", timeout=5m)"""
            JobTuningModel().toString() shouldBe
                "JobTuningModel(isEnabled=true, isPaused=false, cron=none, timeout=none)"
        }

        test("agrees with the start about what is valid") {
            val accepted = listOf(
                "{ }",
                "{ zone: Europe/Berlin, parallelism: 256, maxJobs: 1000, failureThreshold: 1000 }",
                "{ parallelism: 1, maxJobs: 1, failureThreshold: 1 }",
                "{ defaultTimeout: 1s, drainTimeout: 1s, ttl: 2s, claimRetention: 1s }",
                "{ defaultTimeout: 1d, drainTimeout: 5m, ttl: 5m, claimRetention: 30d }",
                "{ exclusivity: Files, mount: state, directory: nightly, lease: nightly.close }",
                "{ jobs: { ledger: { cron: '0 3 * * *', timeout: 1s, enabled: false, paused: true } } }",
            )
            val refused = listOf(
                "zone: Mars/Olympus",
                "parallelism: 0",
                "parallelism: 257",
                "maxJobs: 0",
                "maxJobs: 1001",
                "failureThreshold: 0",
                "failureThreshold: 1001",
                "defaultTimeout: 999ms",
                "defaultTimeout: 25h",
                "drainTimeout: 999ms",
                "drainTimeout: 301s",
                "ttl: 1999ms",
                "ttl: 301s",
                "claimRetention: 999ms",
                "claimRetention: 31d",
                "lease: Nightly",
                "directory: '../nightly'",
                "exclusivity: Files",
                "mount: state",
                "{ exclusivity: Files, mount: State }",
                "jobs: { Ledger: { } }",
                "jobs: { ledger: { cron: never } }",
                "jobs: { ledger: { timeout: 25h } }",
            )
            check().differences(accepted = accepted, refused = refused) shouldBe emptyList()
        }
    }
})
