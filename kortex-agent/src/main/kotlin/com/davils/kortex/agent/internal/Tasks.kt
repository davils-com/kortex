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

@file:OptIn(DavilsInternal::class, ExperimentalAtomicApi::class)

package com.davils.kortex.agent.internal

import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kortex.network.enrollment.renewal.Renewal
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.atomics.AtomicReference
import kotlin.concurrent.atomics.ExperimentalAtomicApi
import kotlin.time.Duration

internal class Tasks(
    val registration: Registration,
    private val informers: List<Informer<*>>,
    private val renewal: Renewal<*>,
    private val refresh: BundleRefresh,
) {
    private val loops: AtomicReference<List<Job>> = AtomicReference(emptyList())
    private val registering: AtomicReference<Job?> = AtomicReference(null)

    val isSynced: Boolean get() = informers.all { informer -> informer.isSynced }

    fun begin(scope: CoroutineScope, dispatcher: CoroutineDispatcher) {
        val watching = informers.map { informer -> scope.launch(dispatcher) { informer.run() } }
        val renewing = scope.launch(dispatcher) { renewal.run() }
        val refreshing = scope.launch(dispatcher) { refresh.run() }
        loops.store(watching + renewing + refreshing)
        registering.store(scope.launch(dispatcher) { registration.run() })
    }

    suspend fun withdraw(limit: Duration, settle: Duration) {
        val running = registering.load()
        running?.cancelAndJoin()
        withTimeoutOrNull(limit) { registration.deregister() }
        if (running != null) delay(settle)
    }

    fun stop() {
        loops.load().forEach(Job::cancel)
    }
}
