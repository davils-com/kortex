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

package com.davils.kortex.application.internal

import com.davils.knot.shutdown.process.install
import com.davils.kore.core.failure.contained
import com.davils.kore.core.outcome.failureOrNull
import com.davils.kortex.application.ApplicationExit
import com.davils.kortex.application.Settings
import com.davils.kortex.core.Service
import com.davils.kortex.core.service

internal class Run(private val launch: Launched) {
    private val configuration = launch.configuration

    suspend fun started(settings: Settings): ApplicationExit {
        val assembled = contained { assembled(settings) }
        val failure = assembled.exceptionOrNull()
        if (failure != null) return exit(ApplicationExit.CONFIGURATION, errors = refusalOf(failure) + LINE)
        return ran(assembled.getOrThrow())
    }

    private fun assembled(settings: Settings): Service = service(scope = launch.scope, dispatcher = launch.dispatcher) {
        configuration.service(this, settings)
    }

    private suspend fun ran(service: Service): ApplicationExit {
        val shutdown = service.shutdown
        val installation = shutdown.takeIf { configuration.isProcessHooked }?.install(launch.ground.runtime)
        val failure = service.start().failureOrNull()
        if (failure != null) service.stop()
        val report = shutdown.awaitTermination()
        installation?.uninstall()
        val errors = failure?.let { found -> "the service failed to start: $found$LINE" }.orEmpty()
        val code = ApplicationExit.SOFTWARE.takeIf { failure != null } ?: report.exitCode.value
        return exit(code = code, errors = errors)
    }
}
