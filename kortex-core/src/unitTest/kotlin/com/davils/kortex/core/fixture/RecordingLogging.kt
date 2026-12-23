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

package com.davils.kortex.core.fixture

import com.davils.kaddon.testing.RecordingLogger
import com.davils.kortex.core.logging.LoggingContext
import com.davils.kortex.core.logging.LoggingProvider
import com.davils.kortex.core.logging.ServiceLogging
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal class RecordingLogging(
    override val closeTimeout: Duration = 3.seconds,
    private val openFailure: Throwable? = null,
) : LoggingProvider, ServiceLogging {
    val contexts: MutableStateFlow<List<LoggingContext>> = MutableStateFlow(emptyList())

    val messagesAtClose: MutableStateFlow<List<String>?> = MutableStateFlow(null)

    val budgets: MutableStateFlow<List<Duration>> = MutableStateFlow(emptyList())

    override val logger: RecordingLogger = RecordingLogger()

    val messages: List<String> get() = logger.records.map { record -> record.message }

    override fun open(context: LoggingContext): ServiceLogging {
        openFailure?.let { cause -> throw cause }
        contexts.update { found -> found + context }
        return this
    }

    override suspend fun close(timeout: Duration) {
        budgets.update { found -> found + timeout }
        messagesAtClose.value = messages
    }
}
