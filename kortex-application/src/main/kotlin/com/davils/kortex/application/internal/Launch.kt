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

import com.davils.knot.filesystem.core.FileSystem
import com.davils.kore.core.arguments.report.ParameterException
import com.davils.kortex.application.ApplicationConfiguration
import com.davils.kortex.application.ApplicationExit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal class Launch(
    private val configuration: ApplicationConfiguration,
    private val ground: Ground,
    private val scope: CoroutineScope,
    private val dispatcher: CoroutineDispatcher,
) {
    suspend fun run(arguments: List<String>): ApplicationExit {
        val parameters = ApplicationParameters()
        val refusal = refusalOf(parameters, arguments)
        if (refusal != null) return refusal
        return informed(parameters) ?: mounted(parameters)
    }

    private fun refusalOf(parameters: ApplicationParameters, arguments: List<String>): ApplicationExit? = try {
        parameters.load(arguments, ground.variables)
        null
    } catch (refused: ParameterException) {
        exit(ApplicationExit.USAGE, errors = "${refused.message}$LINE${refused.usage}")
    }

    private fun informed(parameters: ApplicationParameters): ApplicationExit? {
        val version = "${configuration.name} ${configuration.version}$LINE"
        if (parameters.isHelp) return exit(ApplicationExit.SUCCESS, output = parameters.usage())
        return exit(ApplicationExit.SUCCESS, output = version).takeIf { parameters.isVersion }
    }

    private suspend fun mounted(parameters: ApplicationParameters): ApplicationExit {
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

    private fun sessionOf(parameters: ApplicationParameters, layout: Layout, fileSystem: FileSystem): Session = Session(
        launch = Launched(configuration = configuration, ground = ground, scope = scope, dispatcher = dispatcher),
        parameters = parameters,
        layout = layout,
        fileSystem = fileSystem,
    )

    private fun unmounted(refused: IllegalArgumentException): ApplicationExit {
        val kind = refused.javaClass.simpleName
        return exit(ApplicationExit.USAGE, errors = "a directory cannot be mounted ($kind)$LINE")
    }
}
