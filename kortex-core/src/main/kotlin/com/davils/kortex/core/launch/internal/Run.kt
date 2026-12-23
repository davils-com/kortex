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

package com.davils.kortex.core.launch.internal

import com.davils.kore.core.failure.isolated
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.Service
import com.davils.kortex.core.kortex
import com.davils.kortex.core.launch.LaunchExit
import com.davils.kortex.core.launch.Settings

internal class Run(private val launch: Launched) {
    private val configuration = launch.configuration

    suspend fun started(settings: Settings): LaunchExit {
        val described = isolated { described(settings) }
        val failure = described.exceptionOrNull()
        if (failure != null) return exit(LaunchExit.CONFIGURATION, errors = refusalOf(failure) + LINE)
        return ran(described.getOrThrow())
    }

    private fun described(settings: Settings): Service = kortex(scope = launch.scope, dispatcher = launch.dispatcher) {
        identity {
            name = configuration.name
            version = configuration.version
        }
        configuration.service(this, settings)
    }

    private suspend fun ran(service: Service): LaunchExit = when (val run = service.run()) {
        is Outcome.Success -> exit(run.value.exitCode.value)
        is Outcome.Failure -> exit(LaunchExit.SOFTWARE, errors = "the service failed to start: ${run.failure}$LINE")
    }
}
