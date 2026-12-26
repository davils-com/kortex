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

package com.davils.kortex.network.client.internal

import com.davils.kapi.runtime.client.call.CallFailure
import com.davils.kapi.runtime.client.call.Exchange
import com.davils.kapi.runtime.client.retry.Attempt
import com.davils.kapi.runtime.client.retry.CallProtection
import com.davils.kapi.runtime.client.retry.CallRetry
import com.davils.kontinuity.core.filter.ResultFilter
import com.davils.kontinuity.core.filter.results
import com.davils.kortex.core.Rejection

internal fun rejectionOf(exchange: Exchange): Rejection? {
    val answered = exchange as? Exchange.Answered ?: return null
    return answered.headers[Rejection.HEADER]?.let(Rejection::parseOrNull)
}

internal fun isRetryable(attempt: Attempt): Boolean {
    val isLate = rejectionOf(attempt.exchange) == Rejection.Deadline
    return !isLate && CallRetry.isTransient(attempt)
}

internal fun isUnserved(answered: Exchange.Answered): Boolean {
    val rejection = rejectionOf(answered)
    return rejection == Rejection.Overload || rejection == Rejection.Drain
}

internal fun isRefusal(answered: Exchange.Answered): Boolean =
    CallProtection.isOverloaded(answered) || rejectionOf(answered) != null

internal fun isUnhandled(attempt: Attempt): Boolean {
    val failure = (attempt.exchange as? Exchange.Failed)?.failure
    val isUnconnected = failure is CallFailure.Unreachable && failure.cause in unconnected
    return isUnconnected || attempt.isUnserved
}

internal val retryable: ResultFilter = results { failIf<Attempt> { attempt -> isRetryable(attempt) } }

internal val unhandled: ResultFilter = results { failIf<Attempt> { attempt -> isUnhandled(attempt) } }

private val unconnected: Set<String> = setOf(
    "ConnectException",
    "ConnectTimeoutException",
    "HttpConnectTimeoutException",
    "UnreachableServiceException",
)
