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

package com.davils.kortex.application.fixture

import com.davils.knot.configuration.core.configuration
import com.davils.knot.shutdown.Shutdown
import com.davils.kortex.configuration.Section
import com.davils.kortex.configuration.section
import com.davils.kortex.core.plugin.Plugin
import com.davils.kortex.core.plugin.Unconfigured
import com.davils.kortex.core.plugin.UnconfiguredBuilder
import com.davils.kortex.core.plugin.createPlugin
import kotlinx.coroutines.CompletableDeferred

internal val EchoSection: Section<EchoModel, UnconfiguredBuilder> =
    section(configuration<EchoModel>("echo")) { model ->
        val token = model.token?.let(::secretText)
        token?.destroy()
    }

internal fun stopping(running: CompletableDeferred<Shutdown>): Plugin<UnconfiguredBuilder, Unconfigured, Unit> =
    createPlugin(name = "stopping") {
        start { running.complete(shutdown) }
    }
