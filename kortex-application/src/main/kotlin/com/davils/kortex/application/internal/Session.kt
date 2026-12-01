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

@file:OptIn(DavilsInternal::class)

package com.davils.kortex.application.internal

import com.davils.knot.configuration.core.secret.environmentSecrets
import com.davils.knot.configuration.store.ConfigStore
import com.davils.knot.configuration.store.configStore
import com.davils.knot.configuration.store.storage.ConfigStorage
import com.davils.knot.configuration.store.storage.fileStorage
import com.davils.knot.configuration.store.storage.memoryStorage
import com.davils.knot.filesystem.core.FileSystem
import com.davils.knot.filesystem.core.path.Path
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kore.core.text.SafeText
import com.davils.kortex.application.ApplicationExit
import com.davils.kortex.application.Settings
import com.davils.kortex.configuration.Configured
import com.davils.kortex.configuration.Materials
import com.davils.kortex.configuration.Section
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal class Session(
    private val launch: Launched,
    private val parameters: ApplicationParameters,
    private val layout: Layout,
    private val fileSystem: FileSystem,
) {
    private val configuration = launch.configuration
    private val profiles: List<String> = parameters.profiles
    private val findings: Findings = Findings()
    private val reports: Reports = Reports(configuration = configuration, layout = layout, profiles = profiles)

    suspend fun ended(): ApplicationExit {
        val store = storeOf()
        return try {
            loaded(store)
        } finally {
            withContext(NonCancellable) { store.close() }
        }
    }

    private fun storeOf(): ConfigStore = configStore(launch.scope) {
        storage = storageOf()
        environment = launch.ground.environment
        isWatching = false
        secrets {
            resolver(environmentSecrets(launch.ground.environment))
            if (layout.secrets != null) resolver(OwnerOnlySecrets(fileSystem = fileSystem, root = Layout.SECRETS_ROOT))
            configuration.resolvers.forEach(::resolver)
        }
    }

    private fun storageOf(): ConfigStorage {
        val first = layout.configs.indices.firstOrNull() ?: return memoryStorage()
        val root = Path.parse("${Layout.CONFIG}$first://")
        return fileStorage(fileSystem = fileSystem, root = root, state = Layout.STATE_ROOT)
    }

    private suspend fun loaded(store: ConfigStore): ApplicationExit {
        val ids = configuration.sections.map(Section<*, *>::id)
        val overrides = Overrides(texts = parameters.overrides, sections = ids.toSet(), findings = findings)
        val loader = SectionLoader(
            store = store,
            layout = layout,
            profiles = profiles,
            overrides = overrides,
            findings = findings,
        )
        val opened = configuration.sections.mapNotNull { section -> loader.open(section) }
        guard(profiles = profiles, opened = opened, findings = findings)
        val fingerprint = fingerprintOf(configuration.crypto, opened)
        return printed(opened, fingerprint) ?: explained(opened) ?: written() ?: prepared(opened, fingerprint)
    }

    private fun printed(opened: List<Opened<*, *>>, fingerprint: String): ApplicationExit? {
        if (!parameters.isPrinting) return null
        return concluded(output = reports.effective(opened, fingerprint))
    }

    private fun explained(opened: List<Opened<*, *>>): ApplicationExit? {
        val text = parameters.explained ?: return null
        val pointer = Pointer.parseOrNull(text)
        val section = opened.firstOrNull { found -> found.id == pointer?.section }
        val output = explanationOf(pointer, section)
        if (output == null) findings.error("--explain ${SafeText.quoted(text)} names no section")
        return concluded(output = output.orEmpty())
    }

    private fun explanationOf(pointer: Pointer?, section: Opened<*, *>?): String? {
        if (pointer == null || section == null) return null
        return reports.explained(pointer, section)
    }

    private suspend fun written(): ApplicationExit? {
        if (parameters.schema == null) return null
        return concluded(output = writeSchemas(configuration, fileSystem, findings))
    }

    private suspend fun prepared(opened: List<Opened<*, *>>, fingerprint: String): ApplicationExit {
        val secrets = Layout.SECRETS_ROOT.takeIf { layout.secrets != null }
        val source = ConfinedMaterials(fileSystem = fileSystem, root = secrets)
        val materials = Materials(crypto = configuration.crypto, source = source)
        val configured = linkedMapOf<Section<*, *>, Configured<*>>()
        opened.forEach { section ->
            preparedOf(
                section,
                materials,
            )?.let { found -> configured[section.section] = found }
        }
        val isChecked = parameters.isChecking || !findings.isClean
        if (isChecked) return concluded(output = reports.checked(opened, fingerprint, findings))
        val settings = Settings(
            profiles = profiles,
            fingerprint = fingerprint,
            materials = materials,
            configured = configured,
        )
        return Run(launch).started(settings)
    }

    private suspend fun <M, B> preparedOf(section: Opened<M, B>, materials: Materials): Configured<B>? =
        when (val outcome = section.prepared(materials)) {
            is Outcome.Success -> outcome.value
            is Outcome.Failure -> null.also { findings.failure(outcome.failure) }
        }

    private fun concluded(output: String): ApplicationExit {
        val code = ApplicationExit.SUCCESS.takeIf { findings.isClean } ?: ApplicationExit.CONFIGURATION
        return exit(code = code, output = output, errors = reports.problems(findings))
    }
}
