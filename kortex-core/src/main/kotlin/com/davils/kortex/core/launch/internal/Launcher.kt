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

import com.davils.katalog.core.FileSystem
import com.davils.kore.core.arguments.report.ParameterException
import com.davils.kortex.core.launch.LaunchConfiguration
import com.davils.kortex.core.launch.LaunchExit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal class Launcher(
    private val configuration: LaunchConfiguration,
    private val ground: Ground,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
) {
    suspend fun run(arguments: List<String>): LaunchExit {
        val parameters = LaunchParameters()
        val refusal = refusalOf(parameters, arguments)
        if (refusal != null) return refusal
        return informed(parameters) ?: misused(parameters, arguments) ?: mounted(parameters)
    }

    private fun refusalOf(parameters: LaunchParameters, arguments: List<String>): LaunchExit? = try {
        parameters.load(arguments, ground.variables)
        null
    } catch (refused: ParameterException) {
        exit(LaunchExit.USAGE, errors = "${refused.message}$LINE${refused.usage}")
    }

    private fun informed(parameters: LaunchParameters): LaunchExit? {
        val version = "${configuration.name} ${configuration.version}$LINE"
        if (parameters.isHelp) return exit(LaunchExit.SUCCESS, output = parameters.usage())
        return exit(LaunchExit.SUCCESS, output = version).takeIf { parameters.isVersion }
    }

    private fun misused(parameters: LaunchParameters, arguments: List<String>): LaunchExit? =
        misuseOf(parameters, arguments)?.let { found -> exit(LaunchExit.USAGE, errors = found + LINE) }

    private suspend fun mounted(parameters: LaunchParameters): LaunchExit {
        val layout = Layout(configs = parameters.configs, secrets = parameters.secrets, schema = parameters.schema)
        val fileSystem = try {
            ground.fileSystem(scope = scope, dispatcher = dispatcher, layout = layout)
        } catch (refused: IllegalArgumentException) {
            return unmounted(refused)
        }
        return try {
            sessionOf(parameters, layout, fileSystem).ended()
        } finally {
            withContext(NonCancellable) { fileSystem.close() }
        }
    }

    private fun sessionOf(parameters: LaunchParameters, layout: Layout, fileSystem: FileSystem): Session = Session(
        launch = Launched(configuration = configuration, ground = ground, scope = scope, dispatcher = dispatcher),
        parameters = parameters,
        layout = layout,
        fileSystem = fileSystem,
    )

    private fun unmounted(refused: IllegalArgumentException): LaunchExit {
        val named = (refused as? UnmountableDirectory)?.message
        val shown = named ?: "a directory cannot be mounted (${refused.javaClass.simpleName})"
        return exit(LaunchExit.USAGE, errors = shown + LINE)
    }
}
