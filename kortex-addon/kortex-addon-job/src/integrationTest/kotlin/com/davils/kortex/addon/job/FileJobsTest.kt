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
import com.davils.katalog.files.DiskDirectory
import com.davils.kortex.addon.filesystem.FileSystem
import com.davils.kortex.addon.filesystem.MountAccess
import com.davils.kortex.addon.filesystem.MountModel
import com.davils.kortex.addon.job.fixture.onDisk
import com.davils.kortex.fixture.refusalOf
import com.davils.kortex.testing.withTestService
import com.davils.kron.core.JobId
import com.davils.kron.core.trigger.every
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.delay
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val MOUNT: String = "state"
private const val RUNS: Int = 3
private val ledger: JobId = JobId("ledger")
private val patience = 20.seconds

private fun HostBuilder.instance(directory: DiskDirectory, seen: MutableList<Instant>) {
    install(FileSystem) {
        mount(MOUNT, MountModel(directory = directory.path.toString(), access = MountAccess.ReadWrite))
    }
    install(Jobs) {
        exclusivity = Exclusivity.Files
        mount = MOUNT
        ttl = 3.seconds
        job(ledger, every(1.seconds)) { action { seen += scheduledAt } }
    }
}

class FileJobsTest : FunSpec({
    context("two instances on one directory") {
        test("run every due time once, and the second one takes over") {
            onDisk { directory ->
                val seen = CopyOnWriteArrayList<Instant>()
                val hosted: HostBuilder.() -> Unit = { instance(directory, seen) }
                withTestService(configure = { kaddon(hosted) }) { first ->
                    val leader = checkNotNull(first.addon(Jobs))
                    eventually(patience) { leader.leading.value shouldBe true }
                    withTestService(configure = { kaddon(hosted) }) { second ->
                        val follower = checkNotNull(second.addon(Jobs))
                        eventually(patience) { (seen.size >= RUNS) shouldBe true }
                        follower.leading.value shouldBe false
                        checkNotNull(follower[ledger]).status.value shouldBe JobStatus.Standby
                        first.stop()
                        val before = seen.size
                        eventually(patience) { follower.leading.value shouldBe true }
                        eventually(patience) { (seen.size >= before + RUNS) shouldBe true }
                    }
                }
                delay(1.seconds)
                seen.toSet().size shouldBe seen.size
            }
        }

        test("do not start on a mount that cannot be written") {
            onDisk { directory ->
                val refusal = refusalOf {
                    install(FileSystem) { mount(MOUNT, MountModel(directory.path.toString())) }
                    install(Jobs) {
                        exclusivity = Exclusivity.Files
                        mount = MOUNT
                    }
                }
                refusal shouldContain "cannot hold the state of the jobs"
            }
        }
    }
})
