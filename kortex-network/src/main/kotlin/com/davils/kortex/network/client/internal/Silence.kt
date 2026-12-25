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

import io.ktor.client.plugins.HttpRequestTimeoutException
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

private const val MAX_CAUSES: Int = 16
private val FAIR_WAIT: Duration = 250.milliseconds

internal suspend fun <T> withinStandstill(
    transfer: Transfer,
    limit: Duration,
    failure: () -> IOException,
    block: suspend () -> T,
): T = coroutineScope {
    val standstill = launch {
        transfer.awaitStandstill(limit)
        throw failure()
    }
    val result = block()
    standstill.cancel()
    result
}

internal fun isSilenced(call: Job, transfer: Transfer): Boolean {
    val cancellation = cancellationOf(call)?.takeUnless { transfer.isSourceDue } ?: return false
    return isTimedOut(cancellation) && transfer.movedAt.elapsedNow() >= FAIR_WAIT
}

private fun cancellationOf(call: Job): CancellationException? = try {
    call.ensureActive()
    null
} catch (cancellation: CancellationException) {
    cancellation
}

private fun isTimedOut(cancellation: CancellationException): Boolean {
    val causes = generateSequence<Throwable>(cancellation, Throwable::cause).take(MAX_CAUSES)
    return causes.any { cause -> cause is TimeoutCancellationException || cause is HttpRequestTimeoutException }
}
