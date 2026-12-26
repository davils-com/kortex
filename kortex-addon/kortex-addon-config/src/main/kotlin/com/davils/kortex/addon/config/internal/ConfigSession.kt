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

package com.davils.kortex.addon.config.internal

import com.davils.kaddon.core.addon.AddonContext
import com.davils.kaddon.core.extension.Extension
import com.davils.kaddon.core.extension.Extensions
import com.davils.katalog.core.FileSystem
import com.davils.kollect.core.health.Health
import com.davils.kollect.core.health.HealthIndicator
import com.davils.kollect.core.health.ReasonCode
import com.davils.konfetti.core.publish.Emitter
import com.davils.konfig.core.ConfigDefinition
import com.davils.konfig.store.Config
import com.davils.kore.core.failure.attempted
import com.davils.kortex.addon.config.ConfigConfiguration
import com.davils.kortex.addon.config.ConfigDeclaration
import com.davils.kortex.addon.config.Configs
import com.davils.kortex.addon.config.ReloadEvent
import com.davils.kortex.core.extension.StartRefusedException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.launch

internal class ConfigSession(
    private val settings: ConfigConfiguration,
    private val contributed: Extensions<ConfigDeclaration<*>>,
    private val sections: SectionFiles,
) : HealthIndicator {
    private val configs: OpenConfigs = OpenConfigs()
    private val current: MutableStateFlow<Running?> = MutableStateFlow(null)

    override suspend fun check(): Health {
        val isBroken = configs.isDegraded || sections.refused.value.isNotEmpty()
        return Health.degraded(ReasonCode.StateMatched).takeIf { isBroken } ?: Health.Up
    }

    suspend fun open(context: AddonContext, files: FileSystem): Configs {
        val running = Running(context = context, texts = Texts(settings = settings, context = context, files = files))
        val started = attempted { running.begin() }
        started.onFailure { _ -> running.close() }
        started.getOrThrow()
        current.value = running
        return running
    }

    suspend fun close() {
        val running = current.getAndUpdate { null }
        listOfNotNull(running).forEach { found -> found.close() }
    }

    private inner class Running(private val context: AddonContext, private val texts: Texts) : Configs {
        private val owners: MutableMap<String, ConfigDeclaration<*>> = mutableMapOf()
        private val emitter: Emitter<ReloadEvent> = Emitter(context.events, ReloadEvent.TOPIC)

        override val profiles: List<String> get() = settings.profiles

        override val waiting: StateFlow<Set<String>> get() = sections.waiting

        override val refused: StateFlow<Set<String>> get() = sections.refused

        override suspend fun reload() {
            sections.check().forEach(emitter::send)
            configs.all.forEach { config -> val _ = config.reload() }
        }

        override fun <T> find(definition: ConfigDefinition<T>): Config<T>? = configs.find(definition)

        override suspend fun <T> await(definition: ConfigDefinition<T>): Config<T> = configs.await(definition)

        override fun toString(): String = "Configs(open=${configs.all.size}, profiles=$profiles)"

        suspend fun begin() {
            val extensions = contributed.values.value
            val declared = settings.declarations + extensions.map { extension -> extension.value }
            declared.forEach { declaration -> val _ = opened(declaration).getOrThrow() }
            val _ = context.scope.launch { follow(extensions) }
            val _ = context.scope.launch { repeat() }
        }

        suspend fun close() {
            texts.close()
        }

        private suspend fun repeat() {
            while (true) {
                delay(settings.interval)
                reload()
            }
        }

        private suspend fun follow(begun: List<Extension<ConfigDeclaration<*>>>) {
            var known = begun.map { extension -> extension.value }
            contributed.values.collect { extensions ->
                val next = extensions.map { extension -> extension.value }
                (known - next.toSet()).forEach { gone -> withdrawn(gone) }
                (next - known.toSet()).forEach { added -> val _ = opened(added) }
                known = next
            }
        }

        private suspend fun withdrawn(declaration: ConfigDeclaration<*>) {
            val id = declaration.definition.id
            if (owners[id] !== declaration) return
            val _ = owners.remove(id)
            configs.remove(id)?.close()
        }

        private suspend fun opened(declaration: ConfigDeclaration<*>): Result<Config<*>> {
            val id = declaration.definition.id
            if (id in owners) return Result.failure(StartRefusedException("The configuration $id is declared twice"))
            val result = attempted { texts.open(declaration) }
            owners[id] = declaration
            configs.put(id, result)
            return result
        }
    }
}
