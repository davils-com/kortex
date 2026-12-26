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

package com.davils.kortex.controlplane.etcd.internal

import com.davils.kore.kheck.LogLevel
import com.davils.kortex.controlplane.etcd.EtcdEvent
import com.davils.kortex.controlplane.fixture.Logs
import com.davils.kortex.fixture.etcd.withClient
import com.davils.kortex.fixture.etcd.withMemoryEtcd
import com.davils.kvant.core.EtcdClient
import com.davils.kvant.core.endpoint.Endpoint
import com.davils.kvant.core.failure.EtcdException
import com.davils.kvant.core.failure.EtcdFailure
import com.davils.kvant.core.maintenance.Maintenance
import com.davils.kvant.core.maintenance.ServerStatus
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private val pause = 10.milliseconds

private fun failingOnce(client: EtcdClient): EtcdClient = object : EtcdClient by client {
    private var isFailing: Boolean = true

    override val maintenance: Maintenance = object : Maintenance by client.maintenance {
        override suspend fun status(endpoint: Endpoint?): ServerStatus {
            if (!isFailing) return client.maintenance.status(endpoint)
            isFailing = false
            throw EtcdException(EtcdFailure.Unreachable)
        }
    }
}

class AlarmWatchTest : FunSpec({
    context("an alarm of etcd") {
        test("is reported with its reason for as long as it lasts, and logged as an error") {
            withMemoryEtcd { etcd ->
                etcd.withClient { client ->
                    coroutineScope {
                        val events = Channel<EtcdEvent>(Channel.UNLIMITED)
                        val watch = AlarmWatch(client = client, pause = pause) { event -> events.trySend(event) }
                        val watching = launch { watch.run() }
                        events.tryReceive().isSuccess shouldBe false
                        etcd.faults.raiseNoSpace()
                        val raised = withTimeout(20.seconds) { List(2) { events.receive() } }
                        val alarm = raised.first().shouldBeInstanceOf<EtcdEvent.AlarmRaised>()
                        alarm.reasons.size shouldBe 1
                        alarm.toString() shouldBe "AlarmRaised(${alarm.reasons.single()})"
                        val logs = Logs()
                        logs.log(alarm)
                        logs.entries.map { (level, _) -> level } shouldContain LogLevel.Error
                        watching.cancel()
                    }
                }
            }
        }

        test("is still found after etcd did not answer once") {
            withMemoryEtcd { etcd ->
                etcd.withClient { client ->
                    coroutineScope {
                        etcd.faults.raiseNoSpace()
                        val events = Channel<EtcdEvent>(Channel.UNLIMITED)
                        val watch = AlarmWatch(client = failingOnce(client), pause = pause, report = events::trySend)
                        val watching = launch { watch.run() }
                        withTimeout(20.seconds) { events.receive() }.shouldBeInstanceOf<EtcdEvent.AlarmRaised>()
                        watching.cancel()
                    }
                }
            }
        }
    }
})
