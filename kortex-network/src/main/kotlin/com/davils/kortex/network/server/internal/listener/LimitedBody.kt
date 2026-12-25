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

package com.davils.kortex.network.server.internal.listener

import com.davils.kortex.network.server.internal.admission.BodyWaiting
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.availableForRead
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.TimeSource

internal class LimitedBody(
    private val body: ByteReadChannel,
    private val timeout: Duration,
    private val timeSource: TimeSource,
    private val waiting: BodyWaiting,
    private val exceed: () -> Nothing,
) : ByteReadChannel by body {
    private var waited: Duration = Duration.ZERO
    private var arrived: Int = 0

    override suspend fun awaitContent(min: Int): Boolean {
        if (body.availableForRead >= min) return body.awaitContent(min)
        val started = timeSource.markNow()
        val isMore = withTimeoutOrNull(timeout - waited) { body.awaitContent(min) } ?: exceed()
        count(started.elapsedNow())
        return isMore
    }

    private fun count(pause: Duration) {
        waiting.add(pause)
        waited += pause
        arrived += body.availableForRead
        if (arrived < PROGRESS) return
        waited = Duration.ZERO
        arrived = 0
    }

    private companion object {
        private const val PROGRESS: Int = 1_024
    }
}
