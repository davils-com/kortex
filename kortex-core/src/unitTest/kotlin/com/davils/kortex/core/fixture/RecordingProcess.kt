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

import com.davils.kaddon.core.StartFailure
import com.davils.knot.failure.FailureHandler
import com.davils.knot.shutdown.report.ShutdownReport
import com.davils.kortex.core.process.ProcessContext
import com.davils.kortex.core.process.ProcessProvider
import com.davils.kortex.core.process.ServiceProcess
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

internal class RecordingProcess(
    private val bindFailure: Throwable? = null,
    private val releaseFailure: Throwable? = null,
    private val unstartedFailure: Throwable? = null,
) : ProcessProvider, ServiceProcess {
    private val recorded: MutableStateFlow<List<String>> = MutableStateFlow(emptyList())

    val steps: StateFlow<List<String>> = recorded.asStateFlow()

    var context: ProcessContext? = null
        private set

    var failures: FailureHandler? = null
        private set

    var report: ShutdownReport? = null
        private set

    override fun bind(context: ProcessContext): ServiceProcess {
        bindFailure?.let { cause -> throw cause }
        this.context = context
        record("bind")
        return this
    }

    override fun report(failures: FailureHandler) {
        this.failures = failures
        record("report")
    }

    override fun unstarted(failure: StartFailure) {
        record("unstarted")
        unstartedFailure?.let { cause -> throw cause }
    }

    override suspend fun ended(report: ShutdownReport) {
        this.report = report
        record("ended")
    }

    override fun release() {
        record("release")
        releaseFailure?.let { cause -> throw cause }
    }

    fun record(step: String) {
        recorded.update { found -> found + step }
    }
}
