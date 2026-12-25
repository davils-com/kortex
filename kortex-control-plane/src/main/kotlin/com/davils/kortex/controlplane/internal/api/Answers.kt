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

package com.davils.kortex.controlplane.internal.api

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.controlplane.ControlPlaneFailure
import com.davils.kortex.controlplane.internal.registry.Change
import com.davils.kortex.controlplane.internal.registry.Kind
import com.davils.kortex.network.api.controlplane.model.ControlPlaneError
import com.davils.kortex.network.api.controlplane.model.ControlPlaneErrorCode
import com.davils.kortex.network.api.controlplane.model.ControlPlaneEventType

private val codes: Map<ControlPlaneFailure, ControlPlaneErrorCode> = mapOf(
    ControlPlaneFailure.Invalid to ControlPlaneErrorCode.INVALID,
    ControlPlaneFailure.Denied to ControlPlaneErrorCode.DENIED,
    ControlPlaneFailure.Missing to ControlPlaneErrorCode.MISSING,
    ControlPlaneFailure.Unreadable to ControlPlaneErrorCode.UNAVAILABLE,
    ControlPlaneFailure.Conflict to ControlPlaneErrorCode.CONFLICT,
    ControlPlaneFailure.Indeterminate to ControlPlaneErrorCode.INDETERMINATE,
    ControlPlaneFailure.Unavailable to ControlPlaneErrorCode.UNAVAILABLE,
    ControlPlaneFailure.Expired to ControlPlaneErrorCode.EXPIRED,
    ControlPlaneFailure.Exhausted to ControlPlaneErrorCode.EXHAUSTED,
)

internal fun errorOf(failure: ControlPlaneFailure): ControlPlaneError = ControlPlaneError(
    code = codes.getValue(failure),
)

internal fun <T, R> answer(
    outcome: Outcome<T, ControlPlaneFailure>,
    ok: (T) -> R,
    refusals: Map<ControlPlaneFailure, Refusal<R>>,
    fallback: Refusal<R>,
): R = when (outcome) {
    is Outcome.Success -> ok(outcome.value)
    is Outcome.Failure -> (refusals[outcome.failure] ?: fallback)(errorOf(outcome.failure))
}

internal fun <T, E> eventOf(
    kind: Kind<T>,
    change: Change<T>,
    make: (ControlPlaneEventType, Long, String?, T?) -> E,
): E = when (change) {
    is Change.Put -> make(ControlPlaneEventType.PUT, change.revision, kind.nameOf(change.resource), change.resource)
    is Change.Deleted -> make(ControlPlaneEventType.DELETED, change.revision, change.name, null)
    is Change.Cancelled -> make(ControlPlaneEventType.CANCELLED, change.revision, null, null)
    is Change.Bookmark -> make(ControlPlaneEventType.BOOKMARK, change.revision, null, null)
}
