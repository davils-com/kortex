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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.supervisorScope
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration
import kotlin.time.TimeSource

@OptIn(ExperimentalAtomicApi::class)
internal class BodyLimit(private val timeout: Duration, private val timeSource: TimeSource) {
    private val serving: AtomicReference<Job?> = AtomicReference(null)
    private val waiting: BodyWaiting = BodyWaiting()
    private val exceeded: AtomicBoolean = AtomicBoolean(false)

    suspend fun met(block: suspend () -> Unit): Boolean = supervisorScope {
        val call = async(context = waiting, start = CoroutineStart.UNDISPATCHED) { block() }
        serving.store(call)
        if (exceeded.load()) call.cancel()
        call.join()
        val isMet = !exceeded.load()
        if (isMet) call.await()
        isMet
    }

    fun limited(body: ByteReadChannel): ByteReadChannel = LimitedBody(
        body = body,
        timeout = timeout,
        timeSource = timeSource,
        waiting = waiting,
        exceed = ::exceed,
    )

    private fun exceed(): Nothing {
        val cause = CancellationException("The body of the call did not arrive in time")
        exceeded.store(true)
        serving.load()?.cancel(cause)
        throw cause
    }
}
