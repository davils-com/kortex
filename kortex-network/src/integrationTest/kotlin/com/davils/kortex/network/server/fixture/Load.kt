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

package com.davils.kortex.network.server.fixture

import com.davils.kortex.core.criticality.CallCriticality
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeSource

private val backoff: Duration = 5.milliseconds

internal data class Load(val url: String, val workers: Int, val criticality: String? = null)

internal suspend fun offer(
    client: HttpClient,
    load: Load,
    window: Duration,
    tally: Tally,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    val end = TimeSource.Monotonic.markNow() + window
    coroutineScope {
        val workers = List(load.workers) { _ ->
            async(dispatcher) { callUntil(client = client, load = load, end = end, tally = tally) }
        }
        workers.awaitAll()
    }
}

internal suspend fun probe(
    client: HttpClient,
    url: String,
    times: Int,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
): List<Pair<HttpStatusCode, Long>> = coroutineScope {
    async(dispatcher) {
        List(times) { _ ->
            val started = TimeSource.Monotonic.markNow()
            val answer = client.get(url)
            answer.status to started.elapsedNow().inWholeMilliseconds
        }
    }.await()
}

private suspend fun callUntil(client: HttpClient, load: Load, end: TimeSource.Monotonic.ValueTimeMark, tally: Tally) {
    while (end.hasNotPassedNow()) {
        val answer = client.get(load.url) {
            load.criticality?.let { level -> header(key = CallCriticality.HEADER, value = level) }
        }
        val isServed = tally.record(answer)
        if (!isServed) delay(backoff)
    }
}
