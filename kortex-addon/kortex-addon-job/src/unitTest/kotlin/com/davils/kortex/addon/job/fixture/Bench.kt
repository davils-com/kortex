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

package com.davils.kortex.addon.job.fixture

import com.davils.kaddon.core.HostBuilder
import com.davils.kaddon.core.addon.createAddon
import com.davils.konfetti.core.EventBus
import com.davils.kortex.addon.job.JobDefinition
import com.davils.kortex.addon.job.JobDefinitions
import com.davils.kortex.addon.job.Jobs
import com.davils.kortex.addon.job.JobsBuilder
import com.davils.kortex.addon.job.JobsEvent
import com.davils.kortex.core.coordination.Coordinations
import com.davils.kortex.core.tuning.TuningSources
import com.davils.kortex.fixture.ServiceWitness
import com.davils.kortex.testing.withTestService
import com.davils.kron.testing.VirtualClock
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlin.time.Instant
import kotlin.time.TimeSource

internal class Bench(scope: TestScope) {
    private val source: TimeSource.WithComparableMarks = scope.testScheduler.timeSource
    private val dispatcher: CoroutineDispatcher = StandardTestDispatcher(scope.testScheduler)
    val clock: VirtualClock = VirtualClock(timeSource = source, start = START)
    val coordination: MemoryCoordination = MemoryCoordination(source, clock)
    val tuned: Tuned = Tuned()
    val events: MutableList<JobsEvent> = mutableListOf()

    suspend fun <R> serve(
        isCoordinated: Boolean = true,
        definitions: List<JobDefinition> = emptyList(),
        extra: HostBuilder.() -> Unit = {},
        configure: JobsBuilder.() -> Unit,
        block: suspend (Served) -> R,
    ): R {
        val witness = ServiceWitness()
        val providing = createAddon(id = "com.davils.kortex.fixture.providing") {
            if (isCoordinated) extend(Coordinations, coordination)
            extend(TuningSources, tuned)
            definitions.forEach { definition -> extend(JobDefinitions, definition) }
            start { }
        }
        val hosted: HostBuilder.() -> Unit = {
            witness.installIn(this)
            install(providing)
            install(Jobs) { configure() }
            extra()
        }
        return withTestService(
            dispatcher = dispatcher,
            configure = {
                telemetry {
                    clock = this@Bench.clock
                    timeSource = source
                }
                kaddon(hosted)
            },
        ) { service ->
            listen(service.host.events)
            block(Served(service, witness))
        }
    }

    inline fun <reified E : JobsEvent> heard(): List<E> = events.filterIsInstance<E>()

    private fun listen(bus: EventBus) {
        val topic = bus[JobsEvent.TOPIC]
        val _ = topic.consume(name = "bench") { handle { envelope -> events += envelope.payload } }
    }

    companion object {
        val START: Instant = Instant.parse("2026-01-01T00:00:00Z")
    }
}
