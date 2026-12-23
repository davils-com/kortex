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

package com.davils.kortex.core.internal

import com.davils.kore.core.failure.attempted
import com.davils.kortex.core.logging.LoggingContext
import com.davils.kortex.core.logging.LoggingProvider
import com.davils.kortex.core.logging.ServiceLogging
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlin.time.Duration

internal class LoggingSlot(
    private val relay: LogRelay,
    private val log: ServiceLog,
    private val context: LoggingContext,
) {
    private val current: MutableStateFlow<Opened?> = MutableStateFlow(null)

    fun open(provider: LoggingProvider) {
        val logging = provider.open(context)
        current.value = Opened(provider = provider, logging = logging)
        val dropped = relay.attach(logging.logger)
        if (dropped > 0) log.dropped(dropped)
    }

    suspend fun follow(provider: LoggingProvider?) {
        val before = current.value
        if (before?.provider === provider) return
        current.value = null
        val opened = attempted { provider?.let(::open) }
        if (opened.getOrNull() == null) relay.detach()
        before?.let { found -> close(found.logging, budget = found.logging.closeTimeout) }
    }

    suspend fun close(budget: Duration = Duration.INFINITE) {
        val opened = current.getAndUpdate { null } ?: return
        close(opened.logging, budget)
        relay.detach()
    }

    private suspend fun close(logging: ServiceLogging, budget: Duration) {
        val timeout = minOf(a = logging.closeTimeout, b = budget)
        val _ = attempted { logging.close(timeout.coerceAtLeast(Duration.ZERO)) }
    }

    private class Opened(val provider: LoggingProvider, val logging: ServiceLogging)
}
