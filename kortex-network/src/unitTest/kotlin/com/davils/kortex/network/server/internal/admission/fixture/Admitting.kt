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

package com.davils.kortex.network.server.internal.admission.fixture

import com.davils.kapi.runtime.core.response.Headers
import com.davils.kapi.runtime.core.response.headersOf
import com.davils.kapi.runtime.server.admission.AdmissionDecision
import com.davils.kapi.runtime.server.operation.Operation
import com.davils.kapi.runtime.server.reply.reply
import com.davils.kapi.runtime.server.request.Peer
import com.davils.kollect.core.MeterRegistry
import com.davils.kollect.core.meterRegistry
import com.davils.kollect.core.snapshot.SumPoint
import com.davils.konfetti.core.EventBus
import com.davils.konfetti.core.eventBus
import com.davils.konfetti.core.publish.Emitter
import com.davils.kontinuity.adaptive.ConcurrencyLimiter
import com.davils.kontinuity.adaptive.concurrencyLimiter
import com.davils.kontinuity.core.environment
import com.davils.kore.core.concurrency.Criticality
import com.davils.kore.core.random.Entropy
import com.davils.kortex.core.criticality.CallCriticality
import com.davils.kortex.network.server.Admission
import com.davils.kortex.network.server.AdmissionAlgorithm
import com.davils.kortex.network.server.AdmissionMode
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.OperationGuard
import com.davils.kortex.network.server.ServerEvent
import com.davils.kortex.network.server.internal.admission.AdmissionSignals
import com.davils.kortex.network.server.internal.admission.Estimates
import com.davils.kortex.network.server.internal.admission.ListenerAdmission
import com.davils.kortex.network.server.internal.admission.algorithmOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

const val OK: Int = 200
const val UNAVAILABLE: Int = 503
const val GATEWAY_TIMEOUT: Int = 504
const val REJECTED: String = "kortex.server.admission.rejected"
const val REFUSED: String = "kortex.server.admission.refused"

val zero: Entropy = Entropy { 0L }

val failing: Entropy = Entropy { error("no randomness") }

fun limitOf(limit: Int, mode: AdmissionMode = AdmissionMode.Enforce, probes: Int = 1, streams: Int = 1): Admission =
    Admission(
        mode = mode,
        algorithm = AdmissionAlgorithm.Fixed,
        initialLimit = limit,
        minLimit = limit,
        maxLimit = limit,
        probes = probes,
        streams = streams,
    )

fun operationOf(name: String = "work", criticality: Criticality? = null, isStreaming: Boolean = false): Operation =
    Operation(name = name, method = "GET", path = "/$name", criticality = criticality, isStreaming = isStreaming) {
        reply(OK)
    }

fun headersAsking(level: String): Headers = headersOf(mapOf(CallCriticality.HEADER to listOf(level)))

internal class Admitting(val meters: MeterRegistry, val events: EventBus, val time: TestTimeSource) {
    val seen: MutableList<ServerEvent> = mutableListOf()

    fun limiterOf(settings: Admission): ConcurrencyLimiter {
        val environment = environment { timeSource = time }
        return concurrencyLimiter(name = "test", environment = environment) { algorithm = algorithmOf(settings) }
    }

    fun admissionOf(
        settings: Admission,
        exposure: Exposure = Exposure.Mesh,
        estimates: Estimates = Estimates(time),
        entropy: Entropy = zero,
        limiter: ConcurrencyLimiter = limiterOf(settings),
        guards: List<OperationGuard> = emptyList(),
    ): ListenerAdmission = ListenerAdmission(
        exposure = exposure,
        settings = settings,
        limiter = limiter,
        signals = AdmissionSignals(exposure = exposure, events = events, meters = meters, timeSource = time),
        entropy = entropy,
        estimates = estimates,
        guards = guards,
    )

    fun rejected(): Double = totalOf(REJECTED)

    fun refused(): Double = totalOf(REFUSED)

    private fun totalOf(name: String): Double {
        val family = meters.snapshot().families.firstOrNull { found -> found.descriptor.name.value == name }
        return family?.points.orEmpty().sumOf { point -> (point as SumPoint).value }
    }

    suspend fun awaitEvents(count: Int) {
        withTimeout(20.seconds) {
            while (seen.size < count) delay(10.milliseconds)
        }
    }
}

internal suspend fun ListenerAdmission.ask(operation: Operation, headers: Headers = Headers.Empty): AdmissionDecision =
    admit(operation = operation, headers = headers, peer = Peer())

internal suspend fun admitting(
    dispatcher: CoroutineDispatcher = Dispatchers.Default,
    block: suspend Admitting.() -> Unit,
) {
    val scope = CoroutineScope(SupervisorJob() + dispatcher)
    try {
        val admitting = Admitting(meters = meterRegistry(), events = eventBus(scope), time = TestTimeSource())
        Emitter(admitting.events, ServerEvent.TOPIC)
        admitting.events[ServerEvent.TOPIC].consume(name = "probe") {
            handle { envelope -> admitting.seen += envelope.payload }
        }
        block(admitting)
    } finally {
        scope.cancel()
    }
}
