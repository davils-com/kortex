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

package com.davils.kortex.controlplane.authority.internal.state

import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.controlplane.authority.AuthorityFailure
import com.davils.kvant.concurrency.CoordinationException
import com.davils.kvant.concurrency.CoordinationFailure
import com.davils.kvant.core.failure.EtcdException
import com.davils.kvant.core.failure.EtcdFailure

internal suspend fun <T> coordinated(block: suspend () -> T): Outcome<T, AuthorityFailure> = try {
    Outcome.Success(block())
} catch (failed: EtcdException) {
    Outcome.Failure(failureOf(failed.failure))
} catch (lost: CoordinationException) {
    Outcome.Failure(failureOf(lost.failure))
}

private fun failureOf(failure: EtcdFailure): AuthorityFailure = when (failure) {
    is EtcdFailure.Server, is EtcdFailure.Compacted, is EtcdFailure.OutcomeUnknown, is EtcdFailure.Transport,
    is EtcdFailure.Refused, EtcdFailure.Unreachable, EtcdFailure.DeadlineExceeded, EtcdFailure.Malformed,
    EtcdFailure.Closed,
    -> AuthorityFailure.Unavailable
}

private fun failureOf(failure: CoordinationFailure): AuthorityFailure = when (failure) {
    CoordinationFailure.SessionExpired, CoordinationFailure.NotHeld, CoordinationFailure.NotLeader,
    CoordinationFailure.AttemptsExhausted,
    -> AuthorityFailure.Unavailable
}
