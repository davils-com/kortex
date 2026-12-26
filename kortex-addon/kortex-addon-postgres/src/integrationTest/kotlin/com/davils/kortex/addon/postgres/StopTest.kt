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
import com.davils.kore.core.outcome.getOrNull
import com.davils.kortex.addon.postgres.fixture.Servers
import com.davils.kortex.addon.postgres.fixture.TestDatabase
import com.davils.kortex.addon.postgres.fixture.enqueued
import com.davils.kortex.testing.withTestService
import com.davils.kostgres.core.statement.SqlType
import com.davils.kostgres.core.statement.statement
import com.davils.kostgres.outbox.Publisher
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private suspend fun outcomeOf(drain: Duration): Int? {
    val tested = TestDatabase(Servers.shared())
    val prepared = tested.prepared(tested.model())
    return coroutineScope {
        val slow = withTestService(
            configure = { kaddon { tested.install(this, prepared) { drainTimeout = drain } } },
        ) { service ->
            val database = checkNotNull(service.addon(Postgres)).database
            val begun = CompletableDeferred<Unit>()
            val running = async {
                database.transaction {
                    execute(statement("select pg_advisory_xact_lock(1)"))
                    begun.complete(Unit)
                    single(statement("select 1 as one from pg_sleep(1)")) { row -> row["one", SqlType.Int4] }.bind()
                }
            }
            begun.await()
            running
        }
        slow.await().getOrNull()
    }
}

private fun PostgresBuilder.publishing(publisher: Publisher) {
    drainTimeout = Duration.ZERO
    migrations { mode = MigrationMode.Migrate }
    outbox {
        this.publisher = publisher
        settings {
            pollInterval = 50.milliseconds
            lease = 5.seconds
            publishTimeout = 4.seconds
        }
    }
}

class StopTest : FunSpec({
    context("the stop of a service") {
        test("lets a running transaction finish in the time it gets and ends it afterwards") {
            outcomeOf(drain = 5.seconds) shouldBe 1
            outcomeOf(drain = Duration.ZERO) shouldBe null
        }

        test("leaves a message that is still being published to the next start") {
            val tested = TestDatabase(Servers.shared())
            val prepared = tested.prepared(tested.model())
            val taken = Channel<String>(Channel.UNLIMITED)
            val hanging = Publisher { delivery ->
                taken.send(delivery.message.key)
                awaitCancellation()
            }
            val slow: HostBuilder.() -> Unit = { tested.install(this, prepared) { publishing(hanging) } }
            withTestService(configure = { kaddon(slow) }) { service ->
                service.addon(Postgres)?.enqueued("slow")
                taken.receive() shouldBe "slow"
            }
            val taking = Publisher { delivery -> taken.send(delivery.message.key) }
            withTestService(configure = { kaddon { tested.install(this, prepared) { publishing(taking) } } }) {
                taken.receive() shouldBe "slow"
            }
        }
    }
})
