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
import com.davils.kortex.addon.job.fixture.JobDatabase
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.server.PostgresServer
import com.davils.kortex.testing.withTestService
import com.davils.kron.core.JobId
import com.davils.kron.core.trigger.every
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.delay
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val RUNS: Int = 3
private val ledger: JobId = JobId("ledger")
private val patience = 30.seconds

private fun HostBuilder.jobs(seen: MutableList<Instant>) {
    install(Jobs) {
        ttl = 3.seconds
        job(ledger, every(1.seconds)) { action { seen += scheduledAt } }
    }
}

class PostgresJobsTest : FunSpec({
    context("two instances on one database") {
        test("run every due time once, also when the leader loses the database and comes back") {
            PostgresServer.start(TestPki.create()).use { server ->
                val database = JobDatabase(server)
                val seen = CopyOnWriteArrayList<Instant>()
                val asService = database.asService()
                val asOwner = database.asOwner()
                val leading: HostBuilder.() -> Unit = {
                    asService()
                    jobs(seen)
                }
                val following: HostBuilder.() -> Unit = {
                    asOwner()
                    jobs(seen)
                }
                withTestService(configure = { kaddon(leading) }) { first ->
                    val leader = checkNotNull(first.addon(Jobs))
                    eventually(patience) { leader.leading.value shouldBe true }
                    withTestService(configure = { kaddon(following) }) { second ->
                        val follower = checkNotNull(second.addon(Jobs))
                        eventually(patience) { (seen.size >= RUNS) shouldBe true }
                        follower.leading.value shouldBe false
                        database.lockOut()
                        eventually(patience) { follower.leading.value shouldBe true }
                        leader.leading.value shouldBe false
                        checkNotNull(leader[ledger]).status.value shouldBe JobStatus.Standby
                        val before = seen.size
                        eventually(patience) { (seen.size >= before + RUNS) shouldBe true }
                        database.letIn()
                        second.stop()
                        eventually(patience) { leader.leading.value shouldBe true }
                        val after = seen.size
                        eventually(patience) { (seen.size >= after + RUNS) shouldBe true }
                    }
                }
                delay(1.seconds)
                seen.toSet().size shouldBe seen.size
            }
        }
    }
})
