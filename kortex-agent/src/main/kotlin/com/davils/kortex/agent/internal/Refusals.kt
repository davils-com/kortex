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

package com.davils.kortex.agent.internal

import com.davils.kapi.runtime.client.call.Exchange
import com.davils.kapi.runtime.core.response.Headers
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val RETRY_AFTER: String = "Retry-After"

private val longestRefusal: Duration = 5.minutes

internal fun retryAfterOf(headers: Headers): Duration {
    val asked = headers[RETRY_AFTER]?.run { trim().toLongOrNull() }
    return (asked ?: 0L).seconds.coerceIn(minimumValue = Duration.ZERO, maximumValue = longestRefusal)
}

internal fun retryAfterOf(exchange: Exchange): Duration = when (exchange) {
    is Exchange.Answered -> retryAfterOf(exchange.headers)
    is Exchange.Failed -> Duration.ZERO
}
