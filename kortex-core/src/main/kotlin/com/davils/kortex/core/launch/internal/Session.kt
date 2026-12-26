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

package com.davils.kortex.core.launch.internal

import com.davils.katalog.core.FileSystem
import com.davils.katalog.core.path.Path
import com.davils.konfig.core.secret.environmentSecrets
import com.davils.konfig.store.ConfigStore
import com.davils.konfig.store.configStore
import com.davils.konfig.store.storage.ConfigStorage
import com.davils.konfig.store.storage.fileStorage
import com.davils.konfig.store.storage.memoryStorage
import com.davils.kore.core.annotation.DavilsInternal
import com.davils.kore.core.outcome.Outcome
import com.davils.kortex.core.configuration.Configured
import com.davils.kortex.core.configuration.Materials
import com.davils.kortex.core.configuration.Section
import com.davils.kortex.core.launch.LaunchExit
import com.davils.kortex.core.launch.ProfileNames
import com.davils.kortex.core.launch.Settings
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

internal class Session(
    private val launch: Launched,
    private val parameters: LaunchParameters,
    private val layout: Layout,
    private val fileSystem: FileSystem,
) {
    private val configuration = launch.configuration
    private val profiles: List<String> = parameters.profiles
    private val isProduction: Boolean = ProfileNames.PRODUCTION in profiles
    private val findings: Findings = Findings()
    private val reports: Reports = Reports(configuration = configuration, layout = layout, profiles = profiles)

    suspend fun ended(): LaunchExit {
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
            if (layout.secrets != null) {
                val root = Layout.SECRETS_ROOT
                resolver(OwnerOnlySecrets(fileSystem = fileSystem, root = root, findings = findings))
            }
            configuration.resolvers.forEach(::resolver)
        }
    }

    private fun storageOf(): ConfigStorage {
        val first = layout.configs.indices.firstOrNull() ?: return memoryStorage()
        val root = Path.parse("${Layout.CONFIG}$first://")
        return fileStorage(fileSystem = fileSystem, root = root, state = Layout.STATE_ROOT)
    }

    private suspend fun loaded(store: ConfigStore): LaunchExit {
        written()?.let { exit -> return exit }
        val ids = configuration.sections.map(Section<*, *>::id)
        val overrides = Overrides(texts = parameters.overrides, sections = ids.toSet(), findings = findings)
        val variables = Variables(sections = configuration.sections, environment = launch.ground.environment)
        val files = ConfigFiles.read(fileSystem = fileSystem, layout = layout, profiles = profiles)
        val origins = Origins(files = files, variables = variables, overrides = overrides)
        val loader = SectionLoader(
            store = store,
            layout = layout,
            profiles = profiles,
            overrides = overrides,
            origins = origins,
            findings = findings,
            fileSystem = fileSystem,
        )
        checkDirectories(fileSystem = fileSystem, layout = layout, findings = findings)
        val opened = configuration.sections.mapNotNull { section -> loader.open(section) }
        guard(profiles = profiles, opened = opened, findings = findings)
        warned(files = files, variables = variables)
        val fingerprint = fingerprintOf(configuration.crypto, opened)
        return printed(opened, fingerprint) ?: explained(opened) ?: prepared(opened, fingerprint, origins)
    }

    private suspend fun warned(files: ConfigFiles, variables: Variables) {
        files.warnOfUnknown(configuration.sections.map(Section<*, *>::id), findings)
        warnOfProfiles(fileSystem = fileSystem, layout = layout, profiles = profiles, findings = findings)
        variables.warnOfUnused(findings)
        val isUnchecked = layout.secrets != null && !launch.ground.hasPermissions
        if (isUnchecked) findings.warning(UNCHECKED)
    }

    private fun printed(opened: List<Opened<*, *>>, fingerprint: String): LaunchExit? {
        if (!parameters.isPrinting) return null
        return concluded(output = reports.effective(opened, fingerprint))
    }

    private fun explained(opened: List<Opened<*, *>>): LaunchExit? {
        val text = parameters.explained ?: return null
        val pointer = Pointer.parseOrNull(text)
        val section = opened.firstOrNull { found -> found.id == pointer?.section }
        val output = explanationOf(pointer, section)
        if (output == null) findings.error("--explain names no value of a section, such as etcd/timeouts/call")
        return concluded(output = output.orEmpty())
    }

    private fun explanationOf(pointer: Pointer?, section: Opened<*, *>?): String? {
        if (pointer == null || section == null) return null
        return reports.explained(pointer, section)
    }

    private suspend fun written(): LaunchExit? {
        if (parameters.schema == null) return null
        return concluded(output = writeSchemas(configuration, fileSystem, findings))
    }

    private suspend fun prepared(opened: List<Opened<*, *>>, fingerprint: String, origins: Origins): LaunchExit {
        val secrets = Layout.SECRETS_ROOT.takeIf { layout.secrets != null }
        val source = ConfinedMaterials(fileSystem = fileSystem, root = secrets, findings = findings)
        val materials = Materials(
            crypto = configuration.crypto,
            source = source,
            secrets = source.secrets,
            directory = layout.secrets,
        )
        val configured = linkedMapOf<Section<*, *>, Configured<*>>()
        opened.forEach { section ->
            preparedOf(
                section,
                materials,
            )?.let { found -> configured[section.section] = found }
        }
        val isChecked = parameters.isChecking || !findings.isClean
        val report = reports.checked(opened = opened, fingerprint = fingerprint, findings = findings, origins = origins)
        if (isChecked) return concluded(output = report)
        val settings = Settings(
            profiles = profiles,
            fingerprint = fingerprint,
            materials = materials,
            configured = configured,
            reloads = opened.map { section -> Reloading(section, isProduction).section() },
        )
        return Run(launch = launch, warnings = findings.warnings).started(settings)
    }

    private suspend fun <M, B> preparedOf(section: Opened<M, B>, materials: Materials): Configured<B>? =
        when (val outcome = section.prepared(materials)) {
            is Outcome.Success -> outcome.value
            is Outcome.Failure -> null.also { findings.failure(outcome.failure) }
        }

    private fun concluded(output: String): LaunchExit {
        val code = LaunchExit.SUCCESS.takeIf { findings.isClean } ?: LaunchExit.CONFIGURATION
        return exit(code = code, output = output, errors = reports.problems(findings))
    }

    private companion object {
        const val UNCHECKED: String = "--secrets: this system does not tell who may read a file, so launch cannot " +
            "refuse a secret or a private key that others may read"
    }
}
