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

internal const val RETRY_SECONDS: Long = 5L

internal fun <T, R> listed(
    outcome: Outcome<T, ControlPlaneFailure>,
    ok: (T) -> R,
    forbidden: Refusal<R>,
    gone: Refusal<R>,
    unavailable: Refusal<R>,
): R = answer(
    outcome = outcome,
    ok = ok,
    refusals = mapOf(ControlPlaneFailure.Denied to forbidden, ControlPlaneFailure.Expired to gone),
    fallback = unavailable,
)

internal fun <T, R> watched(
    outcome: Outcome<T, ControlPlaneFailure>,
    ok: (T) -> R,
    forbidden: Refusal<R>,
    tooMany: Refusal<R>,
    unavailable: Refusal<R>,
): R = answer(
    outcome = outcome,
    ok = ok,
    refusals = mapOf(ControlPlaneFailure.Exhausted to tooMany, ControlPlaneFailure.Unavailable to unavailable),
    fallback = forbidden,
)

internal fun <T, R> got(
    outcome: Outcome<T, ControlPlaneFailure>,
    ok: (T) -> R,
    forbidden: Refusal<R>,
    notFound: Refusal<R>,
    unavailable: Refusal<R>,
): R = answer(
    outcome = outcome,
    ok = ok,
    refusals = mapOf(ControlPlaneFailure.Denied to forbidden, ControlPlaneFailure.Missing to notFound),
    fallback = unavailable,
)

internal fun <T, R> written(outcome: Outcome<T, ControlPlaneFailure>, ok: (T) -> R, writes: Writes<R>): R = answer(
    outcome = outcome,
    ok = ok,
    refusals = mapOf(
        ControlPlaneFailure.Invalid to writes.badRequest,
        ControlPlaneFailure.Denied to writes.forbidden,
        ControlPlaneFailure.Conflict to writes.conflict,
        ControlPlaneFailure.Missing to writes.conflict,
    ),
    fallback = writes.unavailable,
)

internal fun <R> deleted(outcome: Outcome<Unit, ControlPlaneFailure>, done: R, deletes: Deletes<R>): R = answer(
    outcome = outcome,
    ok = { _ -> done },
    refusals = mapOf(
        ControlPlaneFailure.Denied to deletes.forbidden,
        ControlPlaneFailure.Missing to deletes.notFound,
        ControlPlaneFailure.Conflict to deletes.conflict,
    ),
    fallback = deletes.unavailable,
)
