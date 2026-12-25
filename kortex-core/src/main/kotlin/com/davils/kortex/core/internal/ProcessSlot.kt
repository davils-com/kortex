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

import com.davils.kaddon.core.StartFailure
import com.davils.knot.failure.FailureHandler
import com.davils.knot.shutdown.report.ShutdownReport
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.failure.isolated
import com.davils.kortex.core.process.ProcessContext
import com.davils.kortex.core.process.ProcessProvider
import com.davils.kortex.core.process.ServiceProcess
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate

internal class ProcessSlot(
    private val log: ServiceLog,
    private val context: ProcessContext,
    private val failures: FailureHandler,
) {
    private val current: MutableStateFlow<Bound?> = MutableStateFlow(null)

    val process: ServiceProcess? get() = current.value?.process

    fun bind(provider: ProcessProvider) {
        val process = provider.bind(context)
        current.value = Bound(provider = provider, process = process)
        process.report(failures)
    }

    suspend fun follow(provider: ProcessProvider?) {
        if (current.value?.provider === provider) return
        release()
        val bound = attempted { provider?.let(::bind) }
        if (bound.isFailure) release()
    }

    fun unstarted(failure: StartFailure) {
        val told = isolated { process?.unstarted(failure) }
        told.onFailure(log::processFailed)
    }

    suspend fun ended(report: ShutdownReport) {
        val ended = attempted { process?.ended(report) }
        ended.onFailure(log::processFailed)
    }

    fun release() {
        val bound = current.getAndUpdate { null } ?: return
        val released = isolated { bound.process.release() }
        released.onFailure(log::processFailed)
    }

    private class Bound(val provider: ProcessProvider, val process: ServiceProcess)
}
