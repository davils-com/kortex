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

import com.davils.kortex.core.Rejection
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

private const val LEAST_SECONDS: Long = 1L
private const val MOST_SECONDS: Long = 60L

internal fun isRefused(headers: Headers): Boolean {
    val rejection = headers[Rejection.HEADER]
    return rejection == Rejection.Overload.token || rejection == Rejection.Drain.token
}

internal fun penaltyOf(headers: Headers): Duration? {
    if (!isRefused(headers)) return null
    val asked = headers[HttpHeaders.RetryAfter]?.toLongOrNull() ?: LEAST_SECONDS
    return asked.coerceIn(minimumValue = LEAST_SECONDS, maximumValue = MOST_SECONDS).seconds
}
