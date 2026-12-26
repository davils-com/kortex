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

package com.davils.kortex.network.server.internal.admission

import com.davils.kapi.runtime.core.response.Headers
import com.davils.kapi.runtime.server.admission.AdmissionDecision
import com.davils.kapi.runtime.server.admission.AdmissionPermit
import com.davils.kapi.runtime.server.admission.OperationAdmission
import com.davils.kapi.runtime.server.operation.Operation
import com.davils.kapi.runtime.server.request.Peer
import com.davils.kontinuity.adaptive.ConcurrencyLimiter
import com.davils.kore.core.concurrency.Criticality
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.principal.currentPrincipal
import com.davils.kore.core.random.Entropy
import com.davils.kortex.core.Rejection
import com.davils.kortex.core.criticality.CallCriticality
import com.davils.kortex.core.deadline.CallDeadline
import com.davils.kortex.network.server.Admission
import com.davils.kortex.network.server.AdmissionMode
import com.davils.kortex.network.server.Exposure
import com.davils.kortex.network.server.OperationGuard
import kotlinx.coroutines.currentCoroutineContext
import kotlin.coroutines.CoroutineContext
import kotlin.time.Duration

private const val FORBIDDEN: Int = 403
private const val UNAVAILABLE: Int = 503
private const val GATEWAY_TIMEOUT: Int = 504
private const val RETRY_AFTER: String = "Retry-After"
private const val MIN_RETRY_SECONDS: Int = 1
private const val RETRY_SPREAD: Int = 3

internal class ListenerAdmission(
    private val exposure: Exposure,
    private val settings: Admission,
    private val limiter: ConcurrencyLimiter,
    private val signals: AdmissionSignals,
    private val entropy: Entropy,
    private val estimates: Estimates,
    private val guards: List<OperationGuard> = emptyList(),
) : OperationAdmission {
    private val probes: Slots = Slots(settings.probes)
    private val streams: Slots = Slots(settings.streams)

    val isDegraded: Boolean get() = signals.shedding.isDegraded

    override suspend fun admit(operation: Operation, headers: Headers, peer: Peer): AdmissionDecision {
        val isPermitted = isPermitted(operation.name)
        if (!isPermitted) return AdmissionDecision.Rejected(status = FORBIDDEN)
        return governed(operation, headers)
    }

    private suspend fun isPermitted(operation: String): Boolean {
        val caller = currentPrincipal()
        return guards.all { guard -> attempted { guard.allows(operation, caller) }.getOrNull() == true }
    }

    private suspend fun governed(operation: Operation, headers: Headers): AdmissionDecision {
        if (settings.mode == AdmissionMode.Off) return AdmissionDecision.Admitted(Unlimited)
        val requested = headers[CallCriticality.HEADER]?.let(Criticality::parseOrNull)
        val criticality = effectiveCriticality(
            route = operation.criticality,
            requested = requested,
            exposure = exposure,
        )
        return decided(attempt(operation, criticality, currentCoroutineContext()), criticality)
    }

    private suspend fun decided(attempt: Attempt, criticality: Criticality): AdmissionDecision = when (attempt) {
        is Attempt.Permitted -> {
            signals.admitted()
            AdmissionDecision.Admitted(attempt.permit)
        }

        is Attempt.Refused -> {
            signals.rejected(criticality, attempt.rejection)
            refusal(attempt.rejection)
        }
    }

    private suspend fun refusal(rejection: Rejection): AdmissionDecision {
        if (settings.mode == AdmissionMode.Observe) return AdmissionDecision.Admitted(Unlimited)
        signals.refused(rejection)
        val reason = Rejection.HEADER to rejection.token
        val late = AdmissionDecision.Rejected(status = GATEWAY_TIMEOUT, headers = listOf(reason))
        return late.takeIf { rejection == Rejection.Deadline } ?: AdmissionDecision.Rejected(
            status = UNAVAILABLE,
            headers = listOf(RETRY_AFTER to retryAfter(), reason),
        )
    }

    private fun attempt(operation: Operation, criticality: Criticality, context: CoroutineContext): Attempt {
        if (operation.isStreaming) return takenFrom(streams)
        val limited = limited(operation.name, criticality, context)
        val isOverloaded = limited is Attempt.Refused && limited.rejection == Rejection.Overload
        val isReserved = isOverloaded && criticality == Criticality.CriticalPlus
        return limited.takeUnless { isReserved } ?: takenFrom(probes)
    }

    private fun takenFrom(slots: Slots): Attempt {
        val permit = slots.tryTake()
        return permit?.let(Attempt::Permitted) ?: Attempt.Refused(Rejection.Overload)
    }

    private fun limited(operation: String, criticality: Criticality, context: CoroutineContext): Attempt {
        val remaining = context[CallDeadline]?.remaining
        val isLate = remaining != null && estimates.isLate(operation, remaining)
        if (isLate) return Attempt.Refused(Rejection.Deadline)
        val permit = limiter.tryAcquire(criticality)?.let { acquired ->
            LimitedPermit(
                permit = acquired,
                operation = operation,
                estimates = estimates,
                waiting = context[BodyWaiting],
            )
        }
        return permit?.let(Attempt::Permitted) ?: Attempt.Refused(Rejection.Overload)
    }

    private suspend fun retryAfter(): String {
        val drawn = attempted { entropy.nextInt(RETRY_SPREAD) }.getOrNull() ?: 0
        return (MIN_RETRY_SECONDS + drawn.coerceIn(minimumValue = 0, maximumValue = RETRY_SPREAD - 1)).toString()
    }

    private sealed interface Attempt {
        class Permitted(val permit: AdmissionPermit) : Attempt

        class Refused(val rejection: Rejection) : Attempt
    }

    private object Unlimited : AdmissionPermit {
        override fun complete(handlerDuration: Duration, status: Int) = Unit

        override fun release() = Unit
    }
}
