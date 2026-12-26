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

import com.davils.kaddon.core.StartFailure
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.kheck.warn
import com.davils.kortex.core.Service
import com.davils.kortex.core.ServiceBuilder
import com.davils.kortex.core.launch.LaunchExit
import com.davils.kortex.core.launch.Settings
import com.davils.kortex.core.serviceOf

internal class Run(private val launch: Launched, private val warnings: List<String>) {
    private val configuration = launch.configuration

    suspend fun started(settings: Settings): LaunchExit {
        val described = attempted { described(settings) }
        val failure = described.exceptionOrNull()
        if (failure != null) return exit(LaunchExit.CONFIGURATION, errors = refusalOf(failure) + LINE)
        return ran(described.getOrThrow())
    }

    private suspend fun described(settings: Settings): Service {
        val builder = ServiceBuilder()
        builder.identity {
            name = configuration.name
            version = configuration.version
        }
        configuration.service(builder, settings)
        return serviceOf(builder = builder, scope = launch.scope, dispatcher = launch.dispatcher)
    }

    private suspend fun ran(service: Service): LaunchExit {
        val logger = service.logger.child(LOGGER)
        warnings.forEach { warning -> logger.warn { "The configuration has a problem: $warning" } }
        return when (val run = service.ran()) {
            is Outcome.Success -> exit(run.value.exitCode.value)
            is Outcome.Failure -> exit(LaunchExit.SOFTWARE, errors = unstarted(run.failure, service.startReason))
        }
    }

    private fun unstarted(failure: StartFailure, reason: String?): String {
        val told = listOfNotNull("the service failed to start", "$failure", reason)
        return told.joinToString(separator = ": ", postfix = LINE)
    }

    private companion object {
        const val LOGGER: String = "kortex.launch"
    }
}
