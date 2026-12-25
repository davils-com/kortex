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

import com.davils.kaddon.core.extension.Extension
import com.davils.knot.failure.FailureOrigin
import com.davils.knot.failure.sink.CrashReport
import com.davils.knot.failure.sink.FailureSink
import com.davils.kore.core.failure.attempted
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

internal class SinkRelay(private val log: ServiceLog) : FailureSink {
    private val sinks: MutableStateFlow<List<Extension<FailureSink>>> = MutableStateFlow(emptyList())
    private val refused: MutableStateFlow<String?> = MutableStateFlow(null)

    val startReason: String? get() = refused.value

    fun use(found: List<Extension<FailureSink>>) {
        sinks.value = found
    }

    override suspend fun write(report: CrashReport) {
        val isStarting = report.failure.origin is FailureOrigin.Startup
        if (isStarting) refused.value = startReasonOf(report.failure.cause)
        val results = coroutineScope {
            val writes = sinks.value.map { sink -> async { written(sink, report) } }
            writes.awaitAll()
        }
        val missed = results.count { isWritten -> !isWritten }
        if (missed > 0) throw UnwrittenReport("$missed of ${results.size} sinks of addons did not write the report")
    }

    private suspend fun written(sink: Extension<FailureSink>, report: CrashReport): Boolean {
        val result = attempted { withTimeoutOrNull(LIMIT) { sink.value.write(report) } }
        val cause = result.exceptionOrNull()?.run { javaClass.simpleName } ?: TIMED_OUT
        val isWritten = result.getOrNull() != null
        if (!isWritten) log.sinkFailed(addon = sink.addon.value, cause = cause)
        return isWritten
    }

    companion object {
        val LIMIT: Duration = 5.seconds
        private const val TIMED_OUT: String = "TimedOut"
    }
}
