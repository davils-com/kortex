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

package com.davils.kortex.core.logging.internal

import com.davils.kheck.core.Logging
import com.davils.kheck.core.logging
import com.davils.kore.kheck.LogLevel
import com.davils.kortex.core.logging.LoggingConfiguration
import com.davils.kortex.core.logging.LoggingContext
import com.davils.kortex.core.logging.LoggingProvider
import com.davils.kortex.core.logging.ServiceLogging
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

internal class KheckLoggingProvider(private val configuration: LoggingConfiguration) : LoggingProvider {
    private val opening: CompletableDeferred<Logging> = CompletableDeferred()
    private val level: MutableStateFlow<LogLevel> = MutableStateFlow(configuration.level)

    override fun open(context: LoggingContext): ServiceLogging {
        val opened = runCatching { engineOf(context) }
        val _ = opened.fold(onSuccess = opening::complete, onFailure = opening::completeExceptionally)
        return OpenedLogging(
            logging = opened.getOrThrow(),
            registry = context.meters,
            closeTimeout = configuration.closeTimeout,
            minimum = { level.value },
        )
    }

    suspend fun opened(): Logging = opening.await()

    fun limitTo(minimum: LogLevel) {
        level.value = minimum
    }

    private fun engineOf(context: LoggingContext): Logging =
        logging(scope = context.scope, dispatcher = context.dispatcher) {
            clock = context.clock
            timeSource = context.timeSource
            configuration.configure(this)
        }
}
