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

package com.davils.kortex.addon.postgres

import com.davils.kaddon.core.HostBuilder
import com.davils.kollect.core.health.HealthStatus
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.postgres.fixture.TestDatabase
import com.davils.kortex.fixture.ServiceWitness
import com.davils.kortex.fixture.pki.TestPki
import com.davils.kortex.fixture.server.PostgresServer
import com.davils.kortex.testing.withTestService
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val END: String = "select pg_terminate_backend(pid) from pg_stat_activity where usename like 'service_%'"
private val patience: Duration = 30.seconds

private suspend fun PostgresSession.answers(): Boolean {
    val answer = database.transaction {
        single(statement("select 1 as one")) { row -> row["one", SqlType.Int4] }.bind()
    }
    return answer.getOrNull() == 1
}

private suspend fun ServiceWitness.status(): HealthStatus = health("postgres").status

class RotationTest : FunSpec({
    context("a running service") {
        test("takes over a new password and a new authority and survives broken material") {
            PostgresServer.start(TestPki.create()).use { server ->
                val tested = TestDatabase(server)
                val model = PostgresModel(
                    applicationName = "kortex",
                    endpoint = tested.endpoint,
                    credentials = tested.service,
                    tls = tested.tls,
                    rotationInterval = 1.seconds,
                    notifications = PostgresNotificationModel(isEnabled = true),
                )
                val prepared = tested.prepared(model)
                val witness = ServiceWitness()
                val hosted: HostBuilder.() -> Unit = {
                    witness.installIn(this)
                    tested.install(this, prepared)
                }
                withTestService(configure = { kaddon(hosted) }) { service ->
                    val session = checkNotNull(service.addon(Postgres))
                    val fresh = "fresh-${tested.account.phrase}"
                    server.execute("alter role ${tested.account.user} password '$fresh'")
                    tested.materials.secret(name = TestDatabase.SERVICE, text = fresh)
                    val other = TestPki.create()
                    server.identify(other.server())
                    server.execute(END)
                    tested.materials.remove(TestDatabase.ANCHOR)
                    eventually(patience) { witness.status() shouldBe HealthStatus.Down }
                    tested.materials.anchor(TestDatabase.ANCHOR, other.anchor)
                    eventually(patience) { session.answers() shouldBe true }
                    eventually(patience) { witness.status() shouldBe HealthStatus.Up }
                    tested.materials.remove(TestDatabase.ANCHOR)
                    eventually(patience) { witness.status() shouldBe HealthStatus.Degraded }
                    session.answers() shouldBe true
                    tested.materials.anchor(TestDatabase.ANCHOR, other.anchor)
                    eventually(patience) { witness.status() shouldBe HealthStatus.Up }
                }
            }
        }
    }
})
