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

package com.davils.kortex.controlplane.internal.coordination

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.coordination.CoordinationFailure
import com.davils.kvant.core.failure.EtcdFailure
import com.davils.kvant.core.failure.ServerError

private val invalidErrors: Set<ServerError> = setOf(
    ServerError.REQUEST_TOO_LARGE,
    ServerError.NO_SPACE,
    ServerError.TOO_MANY_OPERATIONS,
    ServerError.LEASE_TTL_TOO_LARGE,
)

internal inline fun <T, R> Outcome<T, EtcdFailure>.coordinated(
    next: (T) -> Outcome<R, CoordinationFailure>,
): Outcome<R, CoordinationFailure> = when (this) {
    is Outcome.Success -> next(value)
    is Outcome.Failure -> Outcome.Failure(coordinationFailureOf(failure))
}

internal fun coordinationFailureOf(failure: EtcdFailure): CoordinationFailure = when (failure) {
    is EtcdFailure.Server -> {
        CoordinationFailure.Invalid.takeIf { failure.error in invalidErrors }
            ?: CoordinationFailure.Unavailable
    }

    is EtcdFailure.Refused -> {
        CoordinationFailure.Invalid
    }

    is EtcdFailure.OutcomeUnknown, EtcdFailure.Malformed -> {
        CoordinationFailure.Indeterminate
    }

    is EtcdFailure.Compacted, is EtcdFailure.Transport, EtcdFailure.Unreachable, EtcdFailure.DeadlineExceeded,
    EtcdFailure.Closed,
    -> {
        CoordinationFailure.Unavailable
    }
}
