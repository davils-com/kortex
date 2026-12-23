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

package com.davils.kortex.core.flags

import com.davils.kaddon.core.addon.Addon
import com.davils.kaddon.core.addon.createAddon
import com.davils.kore.core.failure.isolated
import com.davils.kortex.core.extension.serviceExtensions
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

/**
 * The feature flags of a service. The instance is the [FlagEvaluator], which evaluates in the instance and version
 * of the service and the place its configuration names, against the union of the definitions every [FlagSource]
 * contributed under [FlagSources] delivered last; a source that fails keeps what it delivered. The meters
 * `kortex.flags.evaluations` and `kortex.flags.errors` count the evaluations and those that took the default because
 * the chosen value could not be read.
 *
 * @since 1.0.0
 */
public val Flags: Addon<FlagsBuilder, FlagsConfiguration, FlagEvaluator> =
    createAddon(id = "com.davils.kortex.flags", configuration = ::FlagsBuilder) {
        val settings = configuration
        val extensions = serviceExtensions()
        start {
            val context = FlagContext(
                instance = host.instance.toString(),
                version = host.version.toString(),
                cell = settings.cell,
                region = settings.region,
                zone = settings.zone,
            )
            val evaluator = FlagEvaluator(context)
            val delivered = extensions.get().flagSources.map(::definitionsOf)
            scope.launch {
                combine(delivered) { sets -> sets.flatMap { set -> set } }.collect(evaluator::update)
            }
            meters.observe(evaluator)
            evaluator
        }
    }

private fun definitionsOf(source: FlagSource): Flow<Collection<FlagDefinition>> {
    val flow = isolated { source.definitions() }.getOrNull() ?: emptyFlow()
    val started = flow.onStart { emit(emptyList()) }
    return started.catch { _ -> }
}
