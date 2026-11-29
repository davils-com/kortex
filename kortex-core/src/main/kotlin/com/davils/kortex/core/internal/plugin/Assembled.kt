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

package com.davils.kortex.core.internal.plugin

import com.davils.knot.shutdown.Shutdown
import com.davils.knot.shutdown.ShutdownRegistration
import com.davils.kore.core.failure.attempted
import com.davils.kore.core.validation.Validatable
import com.davils.kortex.core.plugin.Pipeline
import com.davils.kortex.core.plugin.Plugin

internal class Assembled<C : Validatable, I : Any>(
    val plugin: Plugin<*, C, I>,
    private val recording: Recording<C, I>,
    val failure: Throwable?,
) {
    val name: String get() = plugin.name

    val needs: List<Need> get() = recording.needs

    val startCount: Int get() = recording.starts.size

    fun bind(instances: Instances) {
        recording.needs.forEach { need -> need.bind(instances) }
    }

    suspend fun start(pipeline: Pipeline, instances: Instances): Result<Unit> {
        val start = recording.starts.single()
        return attempted {
            val instance = start(pipeline)
            instances.put(plugin, instance)
        }
    }

    suspend fun started(pipeline: Pipeline): Result<Unit> {
        val hooks = recording.afterStarts
        return attempted { hooks.forEach { hook -> hook(pipeline) } }
    }

    fun register(shutdown: Shutdown, instances: Instances): ShutdownRegistration? {
        val blocks = recording.shutdowns.takeIf { found -> found.isNotEmpty() } ?: return null
        val instance = instances.require(plugin)
        return shutdown.register { blocks.forEach { block -> block(this, instance) } }
    }
}
