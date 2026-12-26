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

package com.davils.kortex.controlplane.internal.registry

import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kvant.core.failure.EtcdFailure
import com.davils.kvant.core.failure.ServerError

private val invalidErrors: Set<ServerError> = setOf(
    ServerError.REQUEST_TOO_LARGE,
    ServerError.TOO_MANY_OPERATIONS,
    ServerError.LEASE_TTL_TOO_LARGE,
)

private val goneErrors: Set<ServerError> = setOf(ServerError.COMPACTED, ServerError.FUTURE_REVISION)

internal inline fun <T, R> Outcome<T, EtcdFailure>.then(
    next: (T) -> Outcome<R, ControlPlaneFailure>,
): Outcome<R, ControlPlaneFailure> = when (this) {
    is Outcome.Success -> next(value)
    is Outcome.Failure -> Outcome.Failure(failureOf(failure))
}

internal fun failureOf(failure: EtcdFailure): ControlPlaneFailure = when (failure) {
    is EtcdFailure.Server -> serverFailureOf(failure.error)

    is EtcdFailure.Refused -> ControlPlaneFailure.Invalid

    is EtcdFailure.OutcomeUnknown, EtcdFailure.Malformed -> ControlPlaneFailure.Indeterminate

    is EtcdFailure.Compacted, is EtcdFailure.Transport, EtcdFailure.Unreachable, EtcdFailure.DeadlineExceeded,
    EtcdFailure.Closed,
    -> ControlPlaneFailure.Unavailable
}

internal fun isGone(failure: EtcdFailure): Boolean {
    val refused = failure as? EtcdFailure.Server
    return failure is EtcdFailure.Compacted || refused?.error in goneErrors
}

private fun serverFailureOf(error: ServerError): ControlPlaneFailure {
    if (error in invalidErrors) return ControlPlaneFailure.Invalid
    return ControlPlaneFailure.Missing.takeIf { error == ServerError.LEASE_NOT_FOUND }
        ?: ControlPlaneFailure.Unavailable
}

internal fun unreadOf(held: Outcome<*, ControlPlaneFailure>): ControlPlaneFailure? =
    held.failureOrNull()?.takeUnless { failure -> failure == ControlPlaneFailure.Missing }
