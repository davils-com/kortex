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

@file:OptIn(ExperimentalAtomicApi::class)

package com.davils.kortex.core.process.internal

import com.davils.kaddon.core.StartFailure
import com.davils.knot.failure.FailureHandler
import com.davils.knot.failure.installUncaughtHandler
import com.davils.knot.shutdown.ShutdownReason
import com.davils.knot.shutdown.process.ProcessInstallation
import com.davils.knot.shutdown.process.ShutdownRuntime
import com.davils.knot.shutdown.report.ShutdownReport
import com.davils.kortex.core.process.ServiceProcess
import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

internal class InstalledProcess(val installation: ProcessInstallation, private val runtime: ShutdownRuntime) :
    ServiceProcess {
    private var reporting: AutoCloseable? = null
    private val failed: AtomicBoolean = AtomicBoolean(false)

    override fun report(failures: FailureHandler) {
        reporting = failures.installUncaughtHandler(runtime)
    }

    override fun unstarted(failure: StartFailure) {
        failed.store(true)
    }

    override suspend fun ended(report: ShutdownReport) {
        val isFailed = report.reason is ShutdownReason.FatalError || failed.load()
        if (isFailed) installation.exit()
    }

    override fun release() {
        reporting?.close()
        reporting = null
        val _ = installation.uninstall()
    }
}
