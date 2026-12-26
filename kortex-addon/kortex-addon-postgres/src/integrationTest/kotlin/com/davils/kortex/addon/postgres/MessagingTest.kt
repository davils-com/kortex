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
import com.davils.kaddon.core.addon.createAddon
import com.davils.kollect.core.health.HealthStatus
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.postgres.fixture.Servers
import com.davils.kortex.addon.postgres.fixture.TestDatabase
import com.davils.kortex.addon.postgres.fixture.enqueued
import com.davils.kortex.fixture.ServiceWitness
import com.davils.kortex.testing.withTestService
import com.davils.kostgres.core.name.Identifier
import com.davils.kostgres.notification.Notification
import com.davils.kostgres.outbox.Delivery
import com.davils.kostgres.outbox.Publisher
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.first
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val SEVEN: Int = 7
private val patience: Duration = 20.seconds

private fun PostgresBuilder.relaying() {
    migrations { mode = MigrationMode.Migrate }
    outbox {
        settings {
            pollInterval = 50.milliseconds
            retry = 50.milliseconds
        }
    }
}

class MessagingTest : FunSpec({
    context("the outbox") {
        test("keeps a message until the publisher another addon contributes took it") {
            val tested = TestDatabase(Servers.shared())
            val prepared = tested.prepared(tested.model())
            withTestService(configure = { kaddon { tested.install(this, prepared) { relaying() } } }) { service ->
                service.addon(Postgres)?.enqueued("left")
            }
            val deliveries = Channel<Delivery>(Channel.UNLIMITED)
            val broker = createAddon(id = "com.acme.broker") {
                extend(
                    OutboxPublishers,
                    Publisher { delivery ->
                        check(delivery.attempt > 1) { "the broker is away" }
                        deliveries.send(delivery)
                    },
                )
                start { }
            }
            val witness = ServiceWitness()
            val hosted: HostBuilder.() -> Unit = {
                witness.installIn(this)
                install(broker)
                tested.install(this, prepared) { relaying() }
            }
            withTestService(configure = { kaddon(hosted) }) { service ->
                val session = checkNotNull(service.addon(Postgres))
                val delivery = deliveries.receive()
                delivery.message.key shouldBe "left"
                val inbox = checkNotNull(session.outbox).inbox("ledger")
                val seen = List(2) { session.database.transaction { inbox.once(this, delivery.id).bind() }.getOrNull() }
                seen shouldBe listOf(true, false)
                eventually(patience) { witness.health("postgres").status shouldBe HealthStatus.Up }
            }
        }
    }

    context("the outbox with a publisher of the code") {
        test("is degraded while its tables cannot be read, and shows itself") {
            val tested = TestDatabase(Servers.shared())
            val prepared = tested.prepared(tested.model())
            val witness = ServiceWitness()
            val refusing = Publisher { delivery -> error("the broker refuses ${delivery.message.topic}") }
            val hosted: HostBuilder.() -> Unit = {
                witness.installIn(this)
                tested.install(this, prepared) {
                    migrations { mode = MigrationMode.Migrate }
                    outbox { publisher = refusing }
                }
            }
            withTestService(configure = { kaddon(hosted) }) { service ->
                val session = checkNotNull(service.addon(Postgres))
                session.toString() shouldContain "hasNotifier=false, hasOutbox=true, hasExposed=false"
                session.enqueued("refused")
                tested.server.execute(
                    statement = "revoke all on all tables in schema kostgres_outbox from ${tested.account.user}",
                    database = tested.account.database,
                )
                eventually(patience) { witness.health("postgres").status shouldBe HealthStatus.Degraded }
            }
        }
    }

    context("the notifications and Exposed") {
        test("work on the same database") {
            val tested = TestDatabase(Servers.shared())
            val prepared = tested.prepared(tested.model())
            val opened: PostgresBuilder.() -> Unit = {
                notifications { pollInterval = 50.milliseconds }
                exposed()
            }
            withTestService(configure = { kaddon { tested.install(this, prepared, opened) } }) { service ->
                val session = checkNotNull(service.addon(Postgres))
                session.toString() shouldContain "hasNotifier=true, hasOutbox=false, hasExposed=true"
                val notifier = checkNotNull(session.notifier)
                val channel = Identifier("payments")
                val listening = checkNotNull(notifier.listen(setOf(channel)).getOrNull())
                coroutineScope {
                    val heard = async { listening.filterIsInstance<Notification.Message>().first() }
                    eventually(patience) {
                        val _ = notifier.notify(channel, "paid")
                        heard.isCompleted shouldBe true
                    }
                    heard.await().payload shouldBe "paid"
                }
                val answer = session.exposed?.read {
                    exec("select 7") { found -> found.next() && found.getInt(1) == SEVEN }
                }
                answer?.getOrNull() shouldBe true
            }
        }
    }
})
